package com.aimdi.xtanative.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class TextRoomTest {
    @Test
    fun atTheNormalSizeAPlaceKeepsItsHeight() {
        // The bottom bar's 64 dp, a label's 20 dp line under a 26 dp icon.
        assertEquals(64f, TextRoom.height(64f, 20f, 36f, 1f))
        assertEquals(48f, TextRoom.height(48f, 20f, 16f, 1f))
    }

    @Test
    fun aSmallerTextSizeNeverShrinksIt() {
        assertEquals(64f, TextRoom.height(64f, 20f, 36f, 0.8f))
    }

    @Test
    fun itGrowsOnlyOnceTheTextNoLongerFits() {
        assertEquals(64f, TextRoom.height(64f, 20f, 36f, 1.25f))
        assertEquals(76f, TextRoom.height(64f, 20f, 36f, 2f))
        assertEquals(96f, TextRoom.height(64f, 20f, 36f, 3f))
    }

    @Test
    fun theTextGrowsButWhatIsBesideItDoesNot() {
        assertEquals(52f * 3f + 20f, TextRoom.height(72f, 52f, 20f, 3f))
    }
}
