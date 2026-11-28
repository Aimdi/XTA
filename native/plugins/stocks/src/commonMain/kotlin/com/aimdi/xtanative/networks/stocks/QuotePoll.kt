package com.aimdi.xtanative.networks.stocks

import com.aimdi.xtanative.networks.NetworkFailure
import java.time.Duration
import java.time.Instant

/**
 * How one round of quote lookups went: how many a host did not answer
 * (refused, or no connection), and the latest time a refusing host's
 * `Retry-After` named. A symbol a host does not know is no host's trouble.
 */
data class QuoteRound(val unavailable: Int = 0, val retryAt: Instant? = null) {
    val troubled: Boolean get() = unavailable > 0

    operator fun plus(other: QuoteRound): QuoteRound =
        QuoteRound(unavailable + other.unavailable, listOfNotNull(retryAt, other.retryAt).maxOrNull())

    companion object {
        val CLEAN = QuoteRound()

        /** The round of one lookup that failed with [error]. */
        fun of(error: Throwable): QuoteRound = when (error.tickerKind) {
            TickerErrorKind.UNAVAILABLE -> QuoteRound(1, failureIn(error)?.retryAt)
            else -> CLEAN
        }

        /** Whether [error] is a price host saying "too many" (429) or "not now" (503), the answers a round stops on. */
        fun isRefusal(error: Throwable): Boolean = failureIn(error)?.code in REFUSALS

        private val REFUSALS = setOf(429, 503)

        private fun failureIn(error: Throwable): NetworkFailure? =
            generateSequence(error) { it.cause }.take(8).filterIsInstance<NetworkFailure>().firstOrNull()
    }
}

/**
 * How long a screen that keeps its quotes live waits before asking again:
 * [every] while the hosts answer; after a round in trouble twice as long as
 * the last wait, up to [longest], and never before a host's `Retry-After`.
 * One clean round goes back to [every].
 */
class QuotePoll(private val every: Duration = EVERY, private val longest: Duration = LONGEST) {
    private var strikes = 0

    /** The wait after [round], read at [now]. */
    fun next(round: QuoteRound, now: Instant = Instant.now()): Duration {
        if (!round.troubled) {
            strikes = 0
            return every
        }
        strikes = minOf(strikes + 1, MAX_STRIKES)
        val backoff = minOf(every.multipliedBy(1L shl strikes), longest)
        val asked = round.retryAt?.let { Duration.between(now, it) }?.coerceIn(Duration.ZERO, LONGEST_ASKED) ?: Duration.ZERO
        return maxOf(backoff, asked)
    }

    companion object {
        val EVERY: Duration = Duration.ofSeconds(60)
        val LONGEST: Duration = Duration.ofMinutes(15)

        /** A `Retry-After` is waited out up to this long; one asking more is read as a mistake. */
        val LONGEST_ASKED: Duration = Duration.ofHours(1)

        private const val MAX_STRIKES = 10
    }
}
