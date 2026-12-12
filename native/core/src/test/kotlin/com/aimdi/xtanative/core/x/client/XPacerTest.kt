package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.x.XPacer
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class XPacerTest {
    private fun millis(block: suspend () -> Unit): Long {
        val start = System.nanoTime()
        runBlocking { block() }
        return (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun oneAccountsRequestsAreSpacedOthersAreNot() {
        val pacer = XPacer(100L..100L)
        assertTrue(millis { repeat(3) { pacer.await("a") } } >= 190, "three requests of one account: two gaps")
        assertTrue(millis { pacer.await("b"); pacer.await("c") } < 90, "other accounts go at once")
    }

    @Test
    fun noGapByDefault() {
        val pacer = XPacer()
        assertTrue(millis { repeat(50) { pacer.await("a") } } < 50)
    }

    @Test
    fun globalGapStaggersDifferentAccountsToo() {
        val pacer = XPacer(gapMillis = 200L..200L, globalGapMillis = 80L..80L)
        // Three distinct accounts still stagger by globalGapMillis (2 gaps >= 150ms),
        // without waiting the full per-account gap (2 * 200ms = 400ms).
        val elapsed = millis {
            pacer.await("a")
            pacer.await("b")
            pacer.await("c")
        }
        assertTrue(elapsed >= 150, "expected >= 150ms global stagger, got ${elapsed}ms")
        assertTrue(elapsed < 350, "expected < 350ms (global stagger, not per-account), got ${elapsed}ms")
    }
}
