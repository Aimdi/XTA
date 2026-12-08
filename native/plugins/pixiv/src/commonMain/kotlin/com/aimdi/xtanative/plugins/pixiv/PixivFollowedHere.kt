package com.aimdi.xtanative.plugins.pixiv

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.pixiv.PixivIllust
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Shared per-creator works cache with in-flight single-flight deduplication
 * and round-robin rotation across large follow lists, shared between
 * [PixivRuntime.feed] (Home/Groups/Deck) and [PixivFollowedHere].
 *
 * Keeps up to [maxCreators] creators for [ttlMillis] (10 minutes by default),
 * caps uncached fetches per load at [maxUncached] ([PixivFollowedHere.PER_READ])
 * with at most [concurrency] ([ACCOUNTS_AT_ONCE]) requests in flight, and
 * advances a round-robin cursor across loads so users following more than
 * [PixivFollowedHere.PER_READ] artists see works from all of them over
 * refreshes without bursting into Pixiv 429s.
 */
internal class PixivCreatorWorksCache(
    private val ttlMillis: Long = TTL_MILLIS,
    private val maxCreators: Int = MAX_CREATORS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class CachedCreator(val items: List<PixivIllust>, val cachedAt: Long)

    /** Access-ordered LRU map of creator id to their latest works page. */
    private val entries = LinkedHashMap<Long, CachedCreator>(16, 0.75f, true)
    private val inFlight = HashMap<Long, CompletableDeferred<List<PixivIllust>>>()
    private var rotationCursor = 0
    private var lastScopeKey: String? = null

    val size: Int get() = synchronized(this) { entries.size }

    fun clear() {
        synchronized(this) {
            entries.clear()
            inFlight.clear()
            rotationCursor = 0
        }
    }

    /**
     * Returns merged works (newest first, deduplicated by id) for [creators].
     *
     * When [force] is false, fresh cached creators are reused with zero network
     * requests and up to [maxUncached] uncached creators are fetched (starting
     * from the round-robin cursor). When [force] is true, the cache is bypassed
     * for up to [maxUncached] creators starting from the round-robin cursor,
     * while any remaining creators still contribute their cached works if held.
     */
    suspend fun read(
        creators: List<Long>,
        force: Boolean = false,
        maxUncached: Int = PixivFollowedHere.PER_READ,
        concurrency: Int = ACCOUNTS_AT_ONCE,
        scopeKey: String? = null,
        fetch: suspend (Long) -> List<PixivIllust>,
    ): List<PixivIllust> {
        val unique = creators.distinct()
        if (unique.isEmpty()) return emptyList()
        val cap = maxUncached.coerceAtLeast(1)

        val plan = synchronized(this) {
            if (scopeKey != null && lastScopeKey != null && lastScopeKey != scopeKey) {
                entries.clear()
                inFlight.clear()
                rotationCursor = 0
            }
            if (scopeKey != null) lastScopeKey = scopeKey
            planLocked(unique, force, cap)
        }

        if (plan.toFetch.isEmpty()) {
            return PixivFollowedHere.merged(plan.freshWorks + plan.fallbackWorks)
        }

        val gate = Semaphore(concurrency.coerceIn(1, plan.toFetch.size))
        val firstFailure = AtomicReference<Throwable?>(null)
        val fetched = coroutineScope {
            plan.toFetch.map { id ->
                async {
                    gate.withPermit {
                        try {
                            Result.success(fetchOne(id, force, fetch))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            firstFailure.compareAndSet(null, e)
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }

        val succeeded = fetched.mapNotNull { it.getOrNull() }
        if (succeeded.isEmpty() && plan.freshWorks.isEmpty()) {
            firstFailure.get()?.let { throw it }
        }
        return PixivFollowedHere.merged(plan.freshWorks + succeeded + plan.fallbackWorks)
    }

    private data class ReadPlan(
        val toFetch: List<Long>,
        val freshWorks: List<List<PixivIllust>>,
        val fallbackWorks: List<List<PixivIllust>>,
    )

    private fun planLocked(unique: List<Long>, force: Boolean, cap: Int): ReadPlan {
        val rotates = unique.size > cap
        val start = if (rotates) rotationCursor % unique.size else 0
        val rotated = if (start == 0) unique else unique.drop(start) + unique.take(start)

        val toFetch = ArrayList<Long>()
        val freshWorks = ArrayList<List<PixivIllust>>()
        val fallbackWorks = ArrayList<List<PixivIllust>>()
        var lastFetchedIdx = -1

        for ((idx, id) in rotated.withIndex()) {
            val fresh = if (force) null else freshLocked(id)
            if (fresh != null) {
                freshWorks += fresh
                continue
            }
            if (toFetch.size < cap) {
                toFetch += id
                lastFetchedIdx = idx
            } else {
                // Beyond the per-read cap, include previously cached works so the feed stays populated across rotations.
                entries[id]?.let { fallbackWorks += it.items }
            }
        }

        if (rotates && lastFetchedIdx >= 0) {
            rotationCursor = (start + lastFetchedIdx + 1) % unique.size
        }
        return ReadPlan(toFetch, freshWorks, fallbackWorks)
    }

    private suspend fun fetchOne(
        creatorId: Long,
        force: Boolean,
        fetch: suspend (Long) -> List<PixivIllust>,
    ): List<PixivIllust> {
        while (true) {
            val (existing, mine) = synchronized(this) {
                if (!force) {
                    freshLocked(creatorId)?.let { return it }
                }
                val running = inFlight[creatorId]
                if (running != null) {
                    running to null
                } else {
                    val created = CompletableDeferred<List<PixivIllust>>()
                    inFlight[creatorId] = created
                    null to created
                }
            }
            if (existing != null) {
                return try {
                    existing.await()
                } catch (e: CancellationException) {
                    // If only the peer coroutine was cancelled, retry; if this caller was cancelled, rethrow.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            val deferred = mine!!
            return try {
                val items = fetch(creatorId)
                synchronized(this) {
                    entries[creatorId] = CachedCreator(items, clock())
                    while (entries.size > maxCreators) entries.remove(entries.keys.first())
                    if (inFlight[creatorId] === deferred) inFlight.remove(creatorId)
                }
                deferred.complete(items)
                items
            } catch (e: Throwable) {
                synchronized(this) { if (inFlight[creatorId] === deferred) inFlight.remove(creatorId) }
                deferred.completeExceptionally(e)
                throw e
            }
        }
    }

    private fun freshLocked(creatorId: Long): List<PixivIllust>? {
        val cached = entries[creatorId] ?: return null
        return if (clock() - cached.cachedAt < ttlMillis) cached.items else null
    }

    companion object {
        const val TTL_MILLIS = 10 * 60_000L
        const val MAX_CREATORS = 128
        const val ACCOUNTS_AT_ONCE = 3
    }
}

/**
 * The newest works of the creators followed on this device, merged newest
 * first: each creator's own first page, a few read at a time, sharing the
 * runtime's per-creator cache and rotating through large follow lists across
 * loads. One creator who cannot be read leaves the others; only when none can
 * is it a failure.
 */
internal object PixivFollowedHere {
    /** How many uncached creators one read asks for at most. */
    const val PER_READ = 30

    /** One read of [PER_READ] creators, three requests at a time: more than a single list's budget, still bounded. */
    const val BUDGET_MILLIS = 45_000L

    suspend fun read(runtime: PixivRuntime, force: Boolean = false): Page<PixivIllust> {
        val current = runtime.settings.now
        val follows = PixivFollows.of(current).asReversed().map { it.id }
        if (follows.isEmpty()) return Page(emptyList(), null)
        val works = runtime.creatorWorks.read(
            creators = follows,
            force = force,
            scopeKey = PixivSessionKey.of(current).toString(),
        ) { id -> runtime.client.userIllusts(id).items }
        return Page(works, null)
    }

    /** Every creator's works in one list, newest first, each work once. */
    fun merged(works: List<List<PixivIllust>>): List<PixivIllust> =
        works.flatten().distinctBy { it.id }.sortedByDescending { it.createdAt?.toEpochMilli() ?: 0 }
}
