package com.aimdi.xtanative.store.saved

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StoredTimesTest {
    private val instant = Instant.parse("2026-01-02T03:04:05Z").toEpochMilli()

    @Test
    fun everyFormXtaWroteATimeInReadsAsTheSameMoment() {
        assertEquals(instant, parseTime("2026-01-02T03:04:05Z"))
        assertEquals(instant + 123, parseTime("2026-01-02T03:04:05.123Z"))
        assertEquals(instant, parseTime("2026-01-02T05:04:05+02:00"), "with its zone")
        assertEquals(instant, parseTime("2026-01-02T03:04:05"), "without a zone it is UTC")
        assertEquals(instant, parseTime("2026-01-02 03:04:05"), "SQLite's form, also UTC")
    }

    @Test
    fun whatIsNoTimeReadsAsNone() {
        assertNull(parseTime(null))
        assertNull(parseTime(" "))
        assertNull(parseTime("2026-01-02"), "a day alone is not when a post was kept")
        assertNull(parseTime("yesterday"))
        assertNull(parseTime("1735787045000"))
    }
}
