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

    @Test
    fun aBarKeepsItsHeightWhileItsTitleFits() {
        // A bar's 64 dp: one 28 dp line, two of them, a search field of 58 dp, a title as tall as the bar.
        assertEquals(64f, TextRoom.holding(64f, 0f, 8f))
        assertEquals(64f, TextRoom.holding(64f, 28f, 8f))
        assertEquals(64f, TextRoom.holding(64f, 56f, 8f))
        assertEquals(64f, TextRoom.holding(64f, 58f, 8f))
        assertEquals(64f, TextRoom.holding(64f, 64f, 8f))
    }

    @Test
    fun aBarGrowsToATitleOfTwoLargeLines() {
        // Two 28 dp lines at one and a half times the size.
        assertEquals(92f, TextRoom.holding(64f, 84f, 8f))
    }
}
