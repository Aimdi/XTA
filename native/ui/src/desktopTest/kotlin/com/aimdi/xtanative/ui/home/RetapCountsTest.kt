package com.aimdi.xtanative.ui.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class RetapCountsTest {
    @Test
    fun aTapAgainCountsOneMoreForItsOwnPlaceAlone() {
        val once = RetapCounts.tapped(emptyMap(), "saved")
        assertEquals(mapOf("saved" to 1), once)
        assertEquals(mapOf("saved" to 2, "group" to 1), RetapCounts.tapped(RetapCounts.tapped(once, "group"), "saved"))
    }

    @Test
    fun placesGoneFromTheNavigationAreForgotten() {
        val counts = mapOf("saved" to 2, "history" to 1)
        assertEquals(mapOf("saved" to 2), RetapCounts.kept(counts, listOf("home", "saved")))
        // None gone: the same counts, so nothing changes to be read again.
        assertSame(counts, RetapCounts.kept(counts, listOf("home", "saved", "history")))
        // A navigation with nothing in it yet (its graph not set as the screens come back) loses none.
        assertSame(counts, RetapCounts.kept(counts, emptyList()))
    }
}
