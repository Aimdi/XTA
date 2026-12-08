package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.feed.Rotation
import com.aimdi.xtanative.core.x.http.withRequestBudget
import java.time.Instant
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * The Following timeline, as XTA's MastodonFeedStore reads it. Without an
 * account no instance has a feed of followed accounts to give, so each
 * account's first page is read where it lives (its own instance, then the
 * reader's [configured] ones, then one built-in default) and the pages are
 * merged, newest first. An account's page is reused for ten minutes; a load
 * asks at most twelve accounts, two at a time, those never asked first and
 * then those asked longest ago, so every follow is reached over a few loads;
 * the rest show what they said last. Each account's read has its share of
 * one load's time ([Rotation.memberBudgetMillis]). One account failing
 * leaves the others' posts standing, and is counted. Following itself stays
 * in XTA Native.
 */
class MastodonFollowing(
    private val client: MastodonClient,
    /** The reader's own instances, home first. */
    private val configured: () -> List<String> = { emptyList() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** A read's timeline, how many accounts it could not read, and the first of their failures. */
    data class Result(val posts: List<MastodonPost>, val failed: Int = 0, val error: Throwable? = null)

    private val lock = Any()
    private var cache = newCache()
    private var cachedFor: List<String>? = null

    @Volatile
    private var epoch = 0

    /**
     * The merged timeline of [accts]: one post per address, an original
     * preferred to a boost of it, newest first by [MastodonPost.timelineDate].
     * [onPartial] hears it grow as accounts answer, beginning with what they
     * said last time. Only when no account gave anything is a failure thrown.
     * A read overtaken by [forget], or by a change of the [configured]
     * instances, delivers nothing.
     */
    suspend fun read(accts: List<String>, forceRefresh: Boolean = false, onPartial: ((List<MastodonPost>) -> Unit)? = null): Result {
        val instances = configured()
        val (cache, started) = begin(instances)
        val current = { epoch == started }
        val partial = onPartial?.let { emit -> { posts: List<MastodonPost> -> if (current()) emit(timeline(posts)) } }
        val budget = Rotation.memberBudgetMillis(MAX_FETCHES, CONCURRENCY)
        val read = cache.merge(cache.prioritize(accts), forceRefresh, MAX_FETCHES, partial) { acct ->
            withRequestBudget(budget, "Mastodon $acct") {
                client.accountPostsAnywhere(MastodonInstances.feedCandidates(acct, instances), acct, PER_ACCOUNT)
            }
        }
        return if (current()) Result(timeline(read.posts), read.failed.size, read.failed.values.firstOrNull()) else Result(emptyList())
    }

    /** As [read], for the shared feeds: the timeline only. */
    suspend fun posts(accts: List<String>, forceRefresh: Boolean = false, onPartial: ((List<MastodonPost>) -> Unit)? = null): List<MastodonPost> =
        read(accts, forceRefresh, onPartial).posts

    /** Forgets every account's posts; reads still under way deliver nothing. */
    fun forget() {
        synchronized(lock) {
            epoch++
            cache = newCache()
        }
    }

    /**
     * The cache a read fills, and the era it belongs to: a new one only when
     * the instances changed. Reads that overlap share it; an older read's
     * late answer does not replace a newer one's ([AccountPostCache]).
     */
    private fun begin(instances: List<String>): Pair<AccountPostCache<MastodonPost>, Int> = synchronized(lock) {
        if (cachedFor != instances) {
            cachedFor = instances
            epoch++
            cache = newCache()
        }
        cache to epoch
    }

    private fun newCache() = AccountPostCache<MastodonPost>({ it.timelineDate }, PER_ACCOUNT, CONCURRENCY, TTL_MILLIS, clock)

    private fun timeline(posts: List<MastodonPost>): List<MastodonPost> =
        MastodonFeeds.unique(emptyList(), posts).sortedByDescending { it.timelineDate ?: Instant.MIN }

    companion object {
        /** [result] as the Following tab states it: a count of the accounts that failed beside the posts the rest gave. */
        fun problemOf(result: Result): Throwable? = result.error?.let { MastodonPartialFailure(result.failed, it) }

        /** How many statuses each account gives the merged feed. */
        const val PER_ACCOUNT = 30

        /** How many accounts one load asks; the cache fills the rest on the next loads. */
        const val MAX_FETCHES = 20

        private const val CONCURRENCY = 2
        private const val TTL_MILLIS = 10 * 60 * 1000L
    }
}

/**
 * One page per account merged into one timeline and remembered briefly, as
 * XTA's account_posts.dart does for the networks with no feed of followed
 * accounts on the server. Posts without a date sort last rather than going.
 */
internal class AccountPostCache<T>(
    private val dateOf: (T) -> Instant?,
    private val perAccount: Int,
    private val concurrency: Int,
    private val ttlMillis: Long,
    private val clock: () -> Long,
) {
    /** One merge's timeline, and the keys it could not read with why. */
    class Read<T>(val posts: List<T>, val failed: Map<String, Throwable>)

    private class Entry<T>(val at: Long, val posts: List<T>)

    private sealed interface Outcome<out T> {
        class Loaded<T>(val posts: List<T>) : Outcome<T>
        class Failed(val error: Exception) : Outcome<Nothing>
        data object Cancelled : Outcome<Nothing>
    }

    private val entries = ConcurrentHashMap<String, Entry<T>>()
    private val attemptedAt = ConcurrentHashMap<String, Long>()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Outcome<T>>>()

    /** How many times each key was asked: an answer to an ask overtaken by a later one is not kept. */
    private val asks = ConcurrentHashMap<String, Int>()

    /** [keys], the never asked first, then the longest unasked; ties keep their order. */
    fun prioritize(keys: List<String>): List<String> = Rotation.prioritizeByAttempt(keys) { attemptedAt[it] }

    /**
     * [keys]' pages merged, newest first, at most [perAccount] posts each.
     * A key read within the time to live is not asked again unless
     * [forceRefresh]; past [maxFetches] asks, a key gives what it said last,
     * however old. A failed key gives what it said last too, and is named in
     * [Read.failed]; the failure is thrown only when nothing at all was read.
     */
    suspend fun merge(
        keys: List<String>,
        forceRefresh: Boolean,
        maxFetches: Int?,
        onPartial: ((List<T>) -> Unit)?,
        fetch: suspend (String) -> List<T>,
    ): Read<T> {
        if (keys.isEmpty()) return Read(emptyList(), emptyMap())
        val run = Run(maxFetches ?: keys.size, onPartial, if (onPartial == null) emptyMap() else heldFor(keys))
        val gate = Semaphore(concurrency.coerceAtLeast(1))
        val pages = coroutineScope { keys.map { key -> async { gate.withPermit { read(key, forceRefresh, run, fetch) } } }.awaitAll() }
        run.failed.values.firstOrNull()?.let { if (!run.readAnything) throw it }
        return Read(merged(pages), run.failed.toMap())
    }

    private suspend fun read(key: String, forceRefresh: Boolean, run: Run, fetch: suspend (String) -> List<T>): List<T> {
        while (true) {
            if (!forceRefresh) {
                fresh(key)?.let { return run.answer(key, it, counts = true) }
                val existing = inFlight[key]
                if (existing != null) {
                    run.showHeld()
                    when (val outcome = existing.await()) {
                        is Outcome.Loaded -> return run.answer(key, outcome.posts, counts = true)
                        is Outcome.Failed -> {
                            run.failed[key] = outcome.error
                            return run.answer(key, entries[key]?.posts.orEmpty(), counts = false)
                        }
                        Outcome.Cancelled -> {
                            coroutineContext.ensureActive()
                            continue
                        }
                    }
                }
            }
            val mine = CompletableDeferred<Outcome<T>>()
            if (forceRefresh) {
                if (!run.takeFetch()) return run.answer(key, entries[key]?.posts.orEmpty(), counts = true)
                inFlight[key] = mine
            } else {
                if (inFlight.putIfAbsent(key, mine) != null) continue
                if (!run.takeFetch()) {
                    inFlight.remove(key, mine)
                    mine.complete(Outcome.Cancelled)
                    return run.answer(key, entries[key]?.posts.orEmpty(), counts = true)
                }
            }
            run.showHeld()
            val ask = asks.merge(key, 1) { old, one -> old + one }
            attemptedAt[key] = clock()
            return try {
                val posts = fetch(key)
                if (asks[key] == ask) entries[key] = Entry(clock(), posts)
                inFlight.remove(key, mine)
                mine.complete(Outcome.Loaded(posts))
                run.answer(key, posts, counts = true)
            } catch (failure: Exception) {
                if (failure is CancellationException) {
                    inFlight.remove(key, mine)
                    mine.complete(Outcome.Cancelled)
                    throw failure
                }
                inFlight.remove(key, mine)
                mine.complete(Outcome.Failed(failure))
                run.failed[key] = failure
                run.answer(key, entries[key]?.posts.orEmpty(), counts = false)
            } finally {
                inFlight.remove(key, mine)
                if (!mine.isCompleted) mine.complete(Outcome.Cancelled)
            }
        }
    }

    private fun fresh(key: String): List<T>? = entries[key]?.takeIf { clock() - it.at <= ttlMillis }?.posts

    /** What each of [keys] said last, stale or not: shown in its place until it answers again. */
    private fun heldFor(keys: List<String>): Map<String, List<T>> =
        keys.mapNotNull { key -> entries[key]?.posts?.takeIf { it.isNotEmpty() }?.let { key to it } }.toMap()

    private fun merged(pages: List<List<T>>): List<T> = pages.flatMap { it.take(perAccount) }.sortedByDescending { dateOf(it) ?: Instant.MIN }

    /** One merge: its budget of asks, what it read and failed, and the timeline painted as keys answer. */
    private inner class Run(budget: Int, private val emit: ((List<T>) -> Unit)?, held: Map<String, List<T>>) {
        private val budget = AtomicInteger(budget)
        private val held = LinkedHashMap(held)
        private val done = ArrayList<List<T>>()
        private var shownHeld = false

        @Volatile
        var readAnything = false
            private set

        /** The keys whose read failed, in the order they failed. */
        val failed: MutableMap<String, Throwable> = Collections.synchronizedMap(LinkedHashMap())

        /** Takes one ask from the budget; false once it is spent. */
        fun takeFetch(): Boolean = budget.getAndDecrement() > 0

        /** Records [key]'s posts, and paints when they change what is shown. Posts kept only because a read failed do not [counts]. */
        @Synchronized
        fun answer(key: String, posts: List<T>, counts: Boolean): List<T> {
            if (counts && posts.isNotEmpty()) readAnything = true
            val dropped = held.remove(key)
            if (emit != null) {
                done += posts
                if (posts.isNotEmpty() || !dropped.isNullOrEmpty()) paint()
            }
            return posts
        }

        /** Before the first wait on the network, paints what is held, so a refresh never blanks the timeline. */
        @Synchronized
        fun showHeld() {
            if (shownHeld || held.isEmpty()) return
            shownHeld = true
            paint()
        }

        private fun paint() {
            emit?.invoke(merged(done + held.values))
        }
    }
}

/** Some followed accounts could not be read; the others' posts are shown. */
class MastodonPartialFailure(val failed: Int, cause: Throwable) : Exception("$failed Mastodon accounts could not be read", cause)
