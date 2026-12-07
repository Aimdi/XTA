package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.threads.ThreadsFailure.THROTTLED
import java.time.Instant
import okhttp3.HttpUrl

/**
 * The rest every guest read takes after Meta limited one, kept in [memory]
 * (under [lock], as everything kept there is) so restarts do not walk back
 * into the limit.
 */
internal class ThreadsGuestRest(private val memory: ThreadsMemory, private val lock: Any, private val clock: () -> Long) {
    /** Until when guest reads rest; null while they do not. */
    val until: Long? get() = synchronized(lock) { memory.kept.guestRestUntil?.takeIf { it > clock() } }

    /** Why a guest read may not leave now; null while guest reads do not rest. */
    fun refusal(): ThreadsException? = until?.let { until ->
        Instant.ofEpochMilli(until).let { ThreadsException(THROTTLED, "guest reads rest until $it", 429, retryAt = it) }
    }

    /**
     * A guest read Meta refused for now: every guest read rests until Meta's
     * Retry-After, else as long as any limit without a stated reset, so the
     * next one does not leave into the same limit.
     */
    fun throttled(url: HttpUrl, response: XResponse): ThreadsException {
        val rest = ThreadsAccountSignals.retryAfter(response.header("Retry-After"), clock())?.coerceAtMost(LONGEST_REST_MILLIS) ?: THROTTLE_MILLIS
        val until = synchronized(lock) {
            val current = memory.kept
            val next = maxOf(clock() + rest, current.guestRestUntil ?: 0L)
            memory.kept = current.copy(guestRestUntil = next)
            next
        }
        return ThreadsException(THROTTLED, "$url: 429", 429, retryAt = Instant.ofEpochMilli(until))
    }

    private companion object {
        /** XTA's rateLimitFallback: how long a limit without a stated reset is waited out. */
        const val THROTTLE_MILLIS = 15 * 60 * 1000L

        /** The longest a guest rest is taken at, whatever Retry-After says. */
        const val LONGEST_REST_MILLIS = 24 * 60 * 60 * 1000L
    }
}
