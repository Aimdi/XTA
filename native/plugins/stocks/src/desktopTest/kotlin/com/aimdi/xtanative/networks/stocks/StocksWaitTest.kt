package com.aimdi.xtanative.networks.stocks

import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StocksWaitTest {
    private val until = Instant.parse("2026-11-28T15:10:00Z")

    @Test
    fun theWaitIsToldAsATimeOfDayInTheReadersZoneAndLanguage() {
        assertEquals("16:10", StocksWait.time(until, Locale.GERMANY, ZoneId.of("Europe/Berlin")))
        val english = StocksWait.time(until, Locale.US, ZoneId.of("America/New_York"))
        assertTrue(english.startsWith("10:10") && english.endsWith("AM"), english)
    }
}
