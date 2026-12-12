package com.aimdi.xtanative.core.x

import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Random gaps between outgoing X requests so bursts look like human browsing:
 * [gapMillis] spaces two requests of the same account, and [globalGapMillis]
 * staggers requests across all accounts sharing the same IP so several accounts
 * never fire simultaneously at the exact same millisecond. Times are the
 * monotonic clock's, not the wall clock's. Both default to no gap.
 */
class XPacer(
    private val gapMillis: LongRange = 0L..0L,
    private val globalGapMillis: LongRange = 0L..0L,
    private val random: Random = Random.Default,
) {
    private val lock = Any()
    private val next = HashMap<String, Long>()
    private var globalNext: Long? = null

    /** Waits for both [account]'s turn and the cross-account stagger, then reserves the next slots. */
    suspend fun await(account: String) {
        if (gapMillis.last <= 0L && globalGapMillis.last <= 0L) return
        val wait = synchronized(lock) {
            val now = System.nanoTime() / 1_000_000
            var start = now
            if (gapMillis.last > 0L) {
                next[account]?.let { due -> if (due > start) start = due }
            }
            if (globalGapMillis.last > 0L) {
                globalNext?.let { due -> if (due > start) start = due }
                globalNext = start + nextGap(globalGapMillis)
            }
            if (gapMillis.last > 0L) {
                next[account] = start + nextGap(gapMillis)
            }
            start - now
        }
        if (wait > 0L) delay(wait)
    }

    private fun nextGap(range: LongRange): Long =
        if (range.last <= range.first) range.first else range.first + random.nextLong(range.last - range.first + 1)

    companion object {
        /** What the app spaces each account's own requests by. */
        val PEOPLE_PACE = 1_200L..2_800L

        /** Cross-account stagger so requests from one IP never burst simultaneously. */
        val GLOBAL_PACE = 350L..850L
    }
}
