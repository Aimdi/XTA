package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.x.http.XResponse
import java.time.Instant

/** When a refusing AppView said to ask again, from the rate-limit headers Bluesky's PDS and AppView send. */
object BlueskyRateLimit {
    /**
     * For a 429: `ratelimit-reset`, the epoch second the window resets (a
     * small number taken as seconds from [now]), else `retry-after` in
     * seconds; null for any other answer or when neither says.
     */
    fun retryAt(response: XResponse, now: Instant = Instant.now()): Instant? {
        if (response.code != 429) return null
        val reset = response.header("ratelimit-reset")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        val after = response.header("retry-after")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        return when {
            reset != null && reset > EPOCH_SECONDS_FROM -> Instant.ofEpochSecond(reset)
            reset != null -> now.plusSeconds(reset)
            after != null -> now.plusSeconds(after)
            else -> null
        }
    }

    /** Below this a reset is a count of seconds, not an epoch second (2001-09-09). */
    private const val EPOCH_SECONDS_FROM = 1_000_000_000L
}
