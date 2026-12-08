package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.feed.Rotation
import com.aimdi.xtanative.core.x.http.withRequestBudget
import com.aimdi.xtanative.networks.NetworkFailure
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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
 * The Following timeline, read as XTA reads it. A public AppView has no
 * "my following feed" to ask for, so each locally followed account's author
 * feed is read, [Bluesky.POSTS_PER_ACCOUNT] posts each, two accounts at a
 * time, and the pages merged ([BlueskyTimeline.stabilize]).
 *
 * At most [maxFetches] accounts are asked per read: those never asked first,
 * then those asked longest ago, so hundreds of imported follows fill in over
 * a few reads instead of hundreds of requests at once. A page read within
 * [ttlMillis] is reused unless the read is forced. An account that fails
 * keeps its last page in the timeline and is asked again on a later read;
 * the accounts that answered keep their pages for their ten minutes. A read
 * shares one budget of time ([Rotation.SOURCE_MILLIS]), each account its
 * part of it. A 429 stops the read's remaining requests, and every read
 * until the AppView's `ratelimit-reset` (else [REST_MILLIS]) asks nothing.
 * Everything is forgotten when the client's AppView changes.
 */
class BlueskyFollowing(
    private val client: BlueskyClient,
    /**
     * The author-feed filter of every page: null for the AppView's default,
     * [Bluesky.AUTHOR_FEED_NO_REPLIES] for a feed that hides replies.
     */
    private val filter: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxFetches: Int = Bluesky.MAX_ACCOUNTS_PER_LOAD,
    private val ttlMillis: Long = TTL_MILLIS,
) {
    /**
     * A read's timeline, and the first failure among its accounts, which is
     * set even when the others filled the timeline; [failed] counts the
     * accounts whose last read failed.
     */
    data class Result(val posts: List<BlueskyPost>, val error: Throwable?, val failed: Int = 0)

    private class Held(val posts: List<BlueskyPost>, val at: Long)

    private sealed interface Outcome {
        class Loaded(val posts: List<BlueskyPost>) : Outcome
        class Failed(val error: Exception) : Outcome
        data object Cancelled : Outcome
    }

    private class InFlight(val era: Int, val deferred: CompletableDeferred<Outcome>)

    /** One read: the AppView it reads, whether fresh pages are read again, how many requests it may still make and until when, what failed. */
    private class Run(val server: String, val era: Int, val refresh: Boolean, val budget: AtomicInteger, val until: Long, val errors: ConcurrentLinkedQueue<Throwable>)

    private data class Priority(val actor: String, val attempted: Boolean, val failed: Boolean, val at: Long, val order: Long)

    private val held = ConcurrentHashMap<String, Held>()
    private val attemptedAt = ConcurrentHashMap<String, Long>()
    private val attemptedOrder = ConcurrentHashMap<String, Long>()
    private val failures = ConcurrentHashMap<String, Throwable>()
    private val requests = ConcurrentHashMap<String, Int>()
    private val inFlight = ConcurrentHashMap<String, InFlight>()
    private val fetchOrder = AtomicLong(0)

    @Volatile
    private var appView: String? = null

    /** Until when the AppView asked to be left alone (epoch milliseconds), and the refusal that said so. */
    @Volatile
    private var rest: Pair<Long, Throwable>? = null

    /** Grows each time the AppView changes, so an answer from before is never kept. */
    @Volatile
    private var era = 0

    /** The merged timeline of [actors] (handles or DIDs); [force] asks again even what was just read. */
    suspend fun read(actors: List<String>, force: Boolean = false): Result {
        val server = enter()
        val ordered = prioritized(actors)
        val run = Run(server, era, force, AtomicInteger(maxFetches), clock() + Rotation.SOURCE_MILLIS, ConcurrentLinkedQueue())
        val gate = Semaphore(CONCURRENCY)
        val pages = coroutineScope {
            ordered.map { actor -> async { gate.withPermit { page(actor, run) } } }.awaitAll()
        }
        val failed = ordered.filter(failures::containsKey)
        val posts = pages.flatMap { it.take(Bluesky.POSTS_PER_ACCOUNT) }
        val error = run.errors.peek() ?: resting()?.second ?: failed.firstNotNullOfOrNull { failures[it] }
        return Result(BlueskyTimeline.stabilize(posts), error, failed.size)
    }

    /** As [read], for a group's feed: an error only when nothing at all could be read. */
    suspend fun posts(actors: List<String>, force: Boolean = false): List<BlueskyPost> {
        val result = read(actors, force)
        val error = result.error
        if (result.posts.isEmpty() && error != null) throw error
        return result.posts
    }

    /** How many of [actors] a read would still ask for: failed, or not read within [ttlMillis]. */
    fun pending(actors: List<String>): Int {
        if (appView != client.baseUrl) return actors.distinct().size
        val now = clock()
        return actors.distinct().count { actor ->
            failures.containsKey(actor) || held[actor].let { it == null || now - it.at > ttlMillis }
        }
    }

    /** The AppView this read goes to; what another one answered is forgotten. */
    private fun enter(): String {
        val current = client.baseUrl
        if (appView != current) {
            held.clear()
            attemptedAt.clear()
            attemptedOrder.clear()
            failures.clear()
            requests.clear()
            inFlight.clear()
            fetchOrder.set(0)
            rest = null
            era++
            appView = current
        }
        return current
    }

    /** Never asked first, then failed ones, then by how long ago each was read (failed: asked), with monotonic tie-breaking. */
    private fun prioritized(actors: List<String>): List<String> = actors.distinct()
        .map { actor ->
            val failed = failures.containsKey(actor)
            Priority(
                actor = actor,
                attempted = attemptedAt.containsKey(actor),
                failed = failed,
                at = (if (failed) attemptedAt[actor] else held[actor]?.at) ?: 0L,
                order = attemptedOrder[actor] ?: 0L,
            )
        }
        .sortedWith(
            compareBy<Priority> { it.attempted }
                .thenBy { !it.failed }
                .thenBy { it.at }
                .thenBy { it.order },
        )
        .map { it.actor }

    /**
     * What [actor] adds to the timeline: its fresh page (one that failed since
     * is not), else a new one while the budget, the read's time and the
     * AppView's patience last, else its last one (or none).
     */
    private suspend fun page(actor: String, run: Run): List<BlueskyPost> {
        val kept = held[actor]
        return when {
            !run.refresh && kept != null && !failures.containsKey(actor) && clock() - kept.at <= ttlMillis -> kept.posts
            resting() != null || clock() >= run.until -> kept?.posts.orEmpty()
            !run.refresh && inFlight[actor]?.era == run.era -> fetch(actor, run) ?: kept?.posts.orEmpty()
            run.budget.getAndDecrement() <= 0 -> kept?.posts.orEmpty()
            else -> fetch(actor, run) ?: kept?.posts.orEmpty()
        }
    }

    /** The AppView's rest while it lasts. */
    private fun resting(): Pair<Long, Throwable>? = rest?.takeIf { clock() < it.first }

    /** After a 429: no request until the AppView's reset, within [MIN_REST_MILLIS]..[MAX_REST_MILLIS], else [REST_MILLIS]. */
    private fun restAfter(error: Throwable) {
        val now = clock()
        val asked = (error as? NetworkFailure)?.retryAt?.toEpochMilli()?.minus(now)?.coerceIn(MIN_REST_MILLIS, MAX_REST_MILLIS)
        val until = now + (asked ?: REST_MILLIS)
        rest = rest?.takeIf { it.first > until } ?: (until to error)
    }

    /** The account's page, coalescing concurrent reads for the same actor, or null when it failed (recorded, so the next read asks again). */
    private suspend fun fetch(actor: String, run: Run): List<BlueskyPost>? {
        while (true) {
            val existing = inFlight[actor]
            if (!run.refresh && existing != null && existing.era == run.era) {
                return when (val outcome = existing.deferred.await()) {
                    is Outcome.Loaded -> outcome.posts
                    is Outcome.Failed -> {
                        run.errors += outcome.error
                        null
                    }
                    Outcome.Cancelled -> {
                        coroutineContext.ensureActive()
                        continue
                    }
                }
            }
            val mine = InFlight(run.era, CompletableDeferred())
            if (run.refresh) {
                inFlight[actor] = mine
            } else {
                val claimed = if (existing != null) inFlight.replace(actor, existing, mine) else inFlight.putIfAbsent(actor, mine) == null
                if (!claimed) continue
            }

            val request = requests.merge(actor, 1) { old, one -> old + one }
            attemptedAt[actor] = clock()
            attemptedOrder[actor] = fetchOrder.incrementAndGet()
            try {
                check(client.baseUrl == run.server) { "Bluesky AppView changed" }
                val posts = withRequestBudget(memberMillis, "Bluesky $actor") {
                    client.authorFeed(actor, limit = Bluesky.POSTS_PER_ACCOUNT, filter = filter).items
                }
                val result = when {
                    era != run.era -> posts
                    requests[actor] != request -> held[actor]?.posts ?: posts
                    else -> {
                        held[actor] = Held(posts, clock())
                        failures.remove(actor)
                        posts
                    }
                }
                inFlight.remove(actor, mine)
                mine.deferred.complete(Outcome.Loaded(result))
                return result
            } catch (cancelled: CancellationException) {
                inFlight.remove(actor, mine)
                mine.deferred.complete(Outcome.Cancelled)
                throw cancelled
            } catch (error: Exception) {
                if (era == run.era && requests[actor] == request) failures[actor] = error
                if (era == run.era && BlueskyErrorKind.of(error) == BlueskyErrorKind.RATE_LIMITED) restAfter(error)
                run.errors += error
                inFlight.remove(actor, mine)
                mine.deferred.complete(Outcome.Failed(error))
                return null
            } finally {
                inFlight.remove(actor, mine)
                if (!mine.deferred.isCompleted) mine.deferred.complete(Outcome.Cancelled)
            }
        }
    }

    /** One account's part of a read's time. */
    private val memberMillis = Rotation.memberBudgetMillis(maxFetches, CONCURRENCY)

    companion object {
        private const val CONCURRENCY = 2

        /** How long a 429 without a reset time keeps every read off the AppView: its rate-limit windows are five minutes. */
        const val REST_MILLIS = 5 * 60 * 1000L
        private const val MIN_REST_MILLIS = 10_000L
        private const val MAX_REST_MILLIS = 30 * 60 * 1000L

        /** How long an account's page is reused: the tab, the home timeline and every group read the same accounts. */
        private const val TTL_MILLIS = 10 * 60 * 1000L
    }
}
