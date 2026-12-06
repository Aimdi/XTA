package com.aimdi.xtanative.core.feed

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MutedTimesTest {
    private val zone = ZoneId.systemDefault()

    @Test
    fun aMutesEndKeepsItsZoneOrIsTheDevicesLocalTime() {
        val instant = Instant.parse("2026-01-02T03:04:05Z")
        assertEquals(instant, MutedKeywords.instantOf("2026-01-02T03:04:05Z"))
        assertEquals(instant, MutedKeywords.instantOf("2026-01-02T05:04:05+02:00"))
        assertEquals(LocalDateTime.parse("2026-01-02T03:04:05").atZone(zone).toInstant(), MutedKeywords.instantOf("2026-01-02T03:04:05"))
        assertEquals(LocalDate.parse("2026-01-02").atStartOfDay(zone).toInstant(), MutedKeywords.instantOf("2026-01-02"), "a day picked ends as it starts")
    }

    @Test
    fun aMuteWithoutAReadableEndLastsForever() {
        assertNull(MutedKeywords.instantOf(null))
        assertNull(MutedKeywords.instantOf("  "))
        assertNull(MutedKeywords.instantOf("next week"))
        assertNull(MutedKeyword("cats", MutedKeywords.instantOf("never"), KeywordAction.HIDE).until)
    }

    @Test
    fun aTypedHandleIsAnAtAndAHandlesCharactersAlone() {
        assertTrue(MuteList.isHandle("@a_b9"))
        assertTrue(MuteList.isHandle("  @Noisy  "), "around spaces are no part of it")
        assertTrue(MuteList.isHandle("@" + "a".repeat(50)))
        assertFalse(MuteList.isHandle("@" + "a".repeat(51)))
        assertFalse(MuteList.isHandle("noisy"), "a word, not an account")
        assertFalse(MuteList.isHandle("@"))
        assertFalse(MuteList.isHandle("@two words"))
        assertFalse(MuteList.isHandle("@dash-ed"))
        assertFalse(MuteList.isHandle("@@double"))
    }

    @Test
    fun aHandleIsTheSameWithOrWithoutItsAtInAnyCase() {
        assertEquals("noisy", MuteList.handleKey(" @Noisy "))
        assertEquals("noisy", MuteList.handleKey("NOISY"))
        assertEquals("Noisy", MuteList.bareHandle("@ Noisy"))
    }
}
