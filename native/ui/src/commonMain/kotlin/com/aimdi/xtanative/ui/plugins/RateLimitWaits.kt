package com.aimdi.xtanative.ui.plugins

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.ui.common.RetryCountdown
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.common.fullTimeText
import com.aimdi.xtanative.ui.common.timeOfDayText
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_limiting
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_rate_limited
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_retry_after
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_retry_minutes
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * How a network's rate limit stands as a plugin screen words it: with no
 * known end, or one that has passed, "try again in a few minutes" as ever;
 * else the whole minutes left, or, for an hour or more, the clock time it
 * ends at (with its date when that is not today).
 */
internal sealed interface RateLimitWait {
    /** The network did not say when the limit ends. */
    data object Unknown : RateLimitWait

    /** The end it gave has passed: a retry may be answered now. */
    data object Passed : RateLimitWait

    /** Ends within the hour, in [minutes] (rounded up, at least one). */
    data class Minutes(val minutes: Int) : RateLimitWait

    /** Ends at [at] (epoch milliseconds), an hour or more away; [today] when that is still the reader's day. */
    data class Until(val at: Long, val today: Boolean) : RateLimitWait

    companion object {
        /** Waits this long or longer are said as the clock time they end at. */
        const val CLOCK_FROM_MINUTES = 60

        private const val MINUTE = 60_000L

        fun of(resetsAt: Long?, now: Long, zone: ZoneId): RateLimitWait = when {
            resetsAt == null -> Unknown
            resetsAt <= now -> Passed
            else -> ((resetsAt - now + MINUTE - 1) / MINUTE).toInt().let { minutes ->
                if (minutes < CLOCK_FROM_MINUTES) Minutes(minutes) else Until(resetsAt, sameDay(resetsAt, now, zone))
            }
        }

        /** Milliseconds until [of] may say something else: the next whole minute of the wait, or its end. */
        fun nextChangeIn(resetsAt: Long, now: Long): Long = ((resetsAt - now) % MINUTE).takeIf { it > 0 } ?: MINUTE

        private fun sameDay(a: Long, b: Long, zone: ZoneId): Boolean =
            Instant.ofEpochMilli(a).atZone(zone).toLocalDate() == Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
    }
}

/**
 * When a rate-limited read says the limit ends, in epoch milliseconds: a
 * network's [NetworkFailure.retryAt], or X's reset or pause end for a list of
 * X posts; null for any other failure.
 */
internal fun rateLimitResetOf(error: Throwable): Long? =
    (error as? NetworkFailure)?.takeIf { it.code == 429 }?.retryAt?.toEpochMilli() ?: RetryCountdown.resetOf(Problem.of(error))

/** [RateLimitWait] for [resetsAt] now, moving on as the minutes pass while it is shown. */
@Composable
internal fun rememberRateLimitWait(resetsAt: Long?): RateLimitWait {
    val zone = ZoneId.systemDefault()
    val wait by produceState(RateLimitWait.of(resetsAt, System.currentTimeMillis(), zone), resetsAt, zone) {
        followRateLimit(resetsAt, zone, System::currentTimeMillis) { value = it }
    }
    return wait
}

/**
 * Tells [say] the wait for [resetsAt] at once, then again at each whole
 * minute of it until it has passed. At once, because a view shown for one
 * end and then given another (a source's row in Discover failing again)
 * keeps what it was told for the first until it is told otherwise.
 */
internal suspend fun followRateLimit(resetsAt: Long?, zone: ZoneId, clock: () -> Long, say: (RateLimitWait) -> Unit) {
    var wait = RateLimitWait.of(resetsAt, clock(), zone)
    say(wait)
    if (resetsAt == null) return
    while (wait !is RateLimitWait.Passed) {
        delay(RateLimitWait.nextChangeIn(resetsAt, clock()))
        wait = RateLimitWait.of(resetsAt, clock(), zone)
        say(wait)
    }
}

/** "Try again in 4 minutes." / "Try again after 14:30.", or null when the wait is not known or is over. */
@Composable
internal fun rateLimitHint(wait: RateLimitWait): String? = when (wait) {
    RateLimitWait.Unknown, RateLimitWait.Passed -> null
    is RateLimitWait.Minutes -> pluralStringResource(Res.plurals.plugin_problem_retry_minutes, wait.minutes, wait.minutes)
    is RateLimitWait.Until -> {
        val at = Instant.ofEpochMilli(wait.at)
        stringResource(Res.string.plugin_problem_retry_after, if (wait.today) timeOfDayText(at, currentLocale()) else fullTimeText(at))
    }
}

/**
 * The words a rate limit is headed by for [wait]: "limiting reads" where a
 * hint under them says when to try again, else "try again in a few
 * minutes". The same as the minutes pass, so a failed page's title, which a
 * screen reader reads out each time it changes, is not read out every minute.
 */
internal fun rateLimitTitle(wait: RateLimitWait): StringResource = when (wait) {
    RateLimitWait.Unknown, RateLimitWait.Passed -> Res.string.plugin_problem_rate_limited
    is RateLimitWait.Minutes, is RateLimitWait.Until -> Res.string.plugin_problem_limiting
}

/** A failure's words as a failed page shows them: its [title], and when to try again under it ([hint]), which moves on as the minutes pass. */
internal data class ProblemLines(val title: String, val hint: String? = null) {
    /** Both, a line each, as a row or a sheet says them. */
    val text: String get() = hint?.let { "$title\n$it" } ?: title
}

/** [network]'s rate limit in the shared words, with when to try again where [resetsAt] is still to come. */
@Composable
internal fun networkRateLimitLines(network: String, resetsAt: Long?): ProblemLines {
    val wait = rememberRateLimitWait(resetsAt)
    return ProblemLines(stringResource(rateLimitTitle(wait), network), rateLimitHint(wait))
}

/** [network]'s rate limit in the shared words, saying when to try again where [resetsAt] is still to come. */
@Composable
internal fun networkRateLimitText(network: String, resetsAt: Long?): String = networkRateLimitLines(network, resetsAt).text

/** A plugin's own words for a rate limit ([message]), with when to try again under them where [resetsAt] is still to come. */
@Composable
internal fun withRateLimitHint(message: String, resetsAt: Long?): String =
    rateLimitHint(rememberRateLimitWait(resetsAt))?.let { "$message\n$it" } ?: message
