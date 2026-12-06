package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.session.DeckColumnOptions
import com.aimdi.xtanative.store.settings.DeckWidth
import kotlin.test.Test
import kotlin.test.assertEquals

class DeckWidthAndPrefixTest {
    @Test
    fun aColumnsOwnWidthWinsOverTheDecks() {
        assertEquals(DeckWidth.WIDE, DeckLook.widthOf(DeckColumnOptions(width = "wide"), DeckWidth.NARROW))
        assertEquals(DeckWidth.NARROW, DeckLook.widthOf(DeckColumnOptions(), DeckWidth.NARROW), "none of its own")
        assertEquals(DeckWidth.MEDIUM, DeckLook.widthOf(null, DeckWidth.MEDIUM))
        assertEquals(DeckWidth.MEDIUM, DeckLook.widthOf(DeckColumnOptions(width = "huge"), DeckWidth.MEDIUM), "one this build does not know")
        assertEquals(DeckWidth.MEDIUM, DeckLook.widthOf(DeckColumnOptions(width = "WIDE"), DeckWidth.MEDIUM), "as stored, not as typed")
    }

    @Test
    fun theSwitchersModeSignGoesWithTheSpacesAroundIt() {
        assertEquals("cats", QuickSwitch.stripPrefix("  >  cats"))
        assertEquals("cats ", QuickSwitch.stripPrefix("@cats "), "the end is left as typed")
        assertEquals("cats", QuickSwitch.stripPrefix(" cats"))
        assertEquals("@cats", QuickSwitch.stripPrefix("@@cats"), "one sign only")
        assertEquals("a > b", QuickSwitch.stripPrefix("a > b"), "a sign later on is a word's")
        assertEquals("", QuickSwitch.stripPrefix(">"))
        assertEquals("", QuickSwitch.stripPrefix(""))
    }
}
