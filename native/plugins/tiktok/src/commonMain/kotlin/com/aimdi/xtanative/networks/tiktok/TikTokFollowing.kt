package com.aimdi.xtanative.networks.tiktok

import com.aimdi.xtanative.core.feed.Rotation
import com.aimdi.xtanative.core.x.http.XRequestBudget
import com.aimdi.xtanative.core.x.http.withRequestBudget
import com.aimdi.xtanative.networks.NetworkFailure
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** One read of Following: its videos, and how many of the accounts asked could not be read ([TikTokFollowing.read]). */
data class TikTokFollowingRead(val posts: List<TikTokPost>, val failed: Int)

/**
 * The Following timeline, read as XTA's TikTokFollowingStore reads it
 * (account_posts.dart): a guest has no "following" feed to ask TikTok for,
 * so each account followed on the device is asked for its newest videos,
 * [concurrency] at a time, [perAccount] of each joining the timeline, newest
 * first. At most [maxFetches] accounts are asked per read, those never asked
 * first, then those asked longest ago, so many follows fill in over a few
 * reads. A page read within [ttlMillis] is reused unless the read is forced;
 * an account that fails keeps its last page and is counted ([TikTokFollowingRead.failed]);
 * the failure is thrown only when nothing at all could be read.
 *
 * A read shares one budget ([Rotation.SOURCE_MILLIS] unless [budgetMillis]
 * says otherwise), each account its share of it ([Rotation.memberBudgetMillis]),
 * so one stalled account cannot keep the timeline spinning.
 */
class TikTokFollowing(
    private val read: suspend (secUid: String) -> List<TikTokPost>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val perAccount: Int = PER_ACCOUNT,
    private val concurrency: Int = CONCURRENCY,
    private val maxFetches: Int = MAX_FETCHES,
    private val ttlMillis: Long = TTL_MILLIS,
    private val budgetMillis: Long = Rotation.SOURCE_MILLIS,
) {
    private class Held(val at: Long, val posts: List<TikTokPost>)

    private sealed interface Outcome {
        class Loaded(val posts: List<TikTokPost>) : Outcome
        class Failed(val error: Exception) : Outcome
        data object Cancelled : Outcome
    }

    /** One read: the requests it may still make, whether anything was read, the first failure. */
    private class Run(budget: Int) {
        val budget = AtomicInteger(budget)
        val readAnything = AtomicBoolean(false)
        val limited = AtomicBoolean(false)
        val failure = AtomicReference<Exception?>(null)
        val failed = AtomicInteger(0)
    }

    private val held = ConcurrentHashMap<String, Held>()
    private val attempted = ConcurrentHashMap<String, Long>()
    private val failing: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Outcome>>()
    private val asks = ConcurrentHashMap<String, Int>()

    /**
     * The timeline of the accounts [secUids] names; [force] asks again even
     * what was just read. [onPartial] hears it grow as each account answers,
     * what the others last said standing in for them meanwhile.
     */
    suspend fun timeline(secUids: List<String>, force: Boolean = false, onPartial: ((List<TikTokPost>) -> Unit)? = null): List<TikTokPost> =
        read(secUids, force, onPartial).posts

    /**
     * [timeline], with how many accounts failed. [onFailed] hears that count
     * before the read ends, also when it throws; [failedFirst] (a Retry) asks
     * the accounts that failed last time before any other.
     */
    suspend fun read(
        secUids: List<String>,
        force: Boolean = false,
        onPartial: ((List<TikTokPost>) -> Unit)? = null,
        failedFirst: Boolean = false,
        onFailed: (Int) -> Unit = {},
    ): TikTokFollowingRead {
        val keys = prioritized(secUids).let { keys -> if (failedFirst) keys.sortedBy { it !in failing } else keys }
        if (keys.isEmpty()) return TikTokFollowingRead(emptyList(), 0).also { onFailed(0) }
        val run = Run(maxFetches)
        val answered = ConcurrentHashMap<String, List<TikTokPost>>()
        val gate = Semaphore(concurrency.coerceAtLeast(1))
        val each = Rotation.memberBudgetMillis(maxFetches.coerceAtMost(keys.size), concurrency)
        withContext(XRequestBudget(budgetMillis)) {
            coroutineScope {
                keys.map { key ->
                    async {
                        gate.withPermit { answered[key] = answer(key, force, run, each) }
                        onPartial?.invoke(merged(keys.map { answered[it] ?: held[it]?.posts.orEmpty() }))
                    }
                }.awaitAll()
            }
        }
        onFailed(run.failed.get())
        run.failure.get()?.let { if (!run.readAnything.get()) throw it }
        return TikTokFollowingRead(merged(keys.map { answered[it].orEmpty() }), run.failed.get())
    }

    /** Forgets every page, as when the guest session starts anew. */
    fun clear() {
        held.clear()
        attempted.clear()
        failing.clear()
        inFlight.clear()
        asks.clear()
    }

    /** [secUids] once each, those never asked first, then those asked longest ago; ties keep their order. */
    fun prioritized(secUids: List<String>): List<String> =
        secUids.filter(String::isNotBlank).distinct().withIndex()
            .sortedWith(compareBy<IndexedValue<String>> { attempted[it.value] ?: Long.MIN_VALUE }.thenBy { it.index })
            .map { it.value }

    private suspend fun answer(key: String, force: Boolean, run: Run, budget: Long): List<TikTokPost> {
        while (true) {
            val kept = held[key]
            if (!force && kept != null && clock() - kept.at <= ttlMillis) {
                return kept.posts.also { if (it.isNotEmpty()) run.readAnything.set(true) }
            }
            // Past the budget or rate-limited, what is held, stale or not, beats nothing.
            if (run.limited.get()) return kept?.posts.orEmpty()
            if (!force) {
                val existing = inFlight[key]
                if (existing != null) {
                    when (val outcome = existing.await()) {
                        is Outcome.Loaded -> return outcome.posts.also { if (it.isNotEmpty()) run.readAnything.set(true) }
                        is Outcome.Failed -> {
                            recordFailure(key, outcome.error, run)
                            return kept?.posts.orEmpty()
                        }
                        Outcome.Cancelled -> {
                            coroutineContext.ensureActive()
                            continue
                        }
                    }
                }
            }
            val mine = CompletableDeferred<Outcome>()
            if (force) {
                if (run.budget.getAndDecrement() <= 0) return kept?.posts.orEmpty()
                inFlight[key] = mine
            } else {
                if (inFlight.putIfAbsent(key, mine) != null) continue
                if (run.budget.getAndDecrement() <= 0) {
                    inFlight.remove(key, mine)
                    mine.complete(Outcome.Cancelled)
                    return kept?.posts.orEmpty()
                }
            }
            val ask = asks.merge(key, 1) { old, one -> old + one }
            attempted[key] = clock()
            return try {
                val posts = withRequestBudget(budget, "TikTok account $key") { read(key) }
                if (asks[key] == ask) {
                    held[key] = Held(clock(), posts)
                    failing.remove(key)
                }
                if (posts.isNotEmpty()) run.readAnything.set(true)
                inFlight.remove(key, mine)
                mine.complete(Outcome.Loaded(posts))
                posts
            } catch (e: CancellationException) {
                inFlight.remove(key, mine)
                mine.complete(Outcome.Cancelled)
                throw e
            } catch (e: Exception) {
                recordFailure(key, e, run)
                inFlight.remove(key, mine)
                mine.complete(Outcome.Failed(e))
                kept?.posts.orEmpty()
            } finally {
                inFlight.remove(key, mine)
                if (!mine.isCompleted) mine.complete(Outcome.Cancelled)
            }
        }
    }

    private fun recordFailure(key: String, e: Exception, run: Run) {
        if ((e as? NetworkFailure)?.code == TikTokClient.RATE_LIMITED) {
            run.limited.set(true)
            run.failure.set(e)
        } else {
            run.failure.compareAndSet(null, e)
        }
        run.failed.incrementAndGet()
        failing.add(key)
    }

    private fun merged(pages: List<List<TikTokPost>>): List<TikTokPost> =
        pages.flatMap { it.take(perAccount) }.distinctBy { it.id }.sortedByDescending { it.createdAt ?: Instant.MIN }

    companion object {
        /** Thirty videos an account, two accounts at a time, twenty asked a read, kept ten minutes. */
        const val PER_ACCOUNT = 30
        const val CONCURRENCY = 2
        const val MAX_FETCHES = 20
        const val TTL_MILLIS = 10 * 60 * 1000L
    }
}
