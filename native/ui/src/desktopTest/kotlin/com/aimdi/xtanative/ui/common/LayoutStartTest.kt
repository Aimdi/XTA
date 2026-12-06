package com.aimdi.xtanative.ui.common

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutStartTest {
    @Test
    fun aLabelSitsAtItsRoomsStartAsTheLayoutRuns() {
        // A label 40 wide in a room 300 wide: beside the row's icon on the right in Arabic, on the left in English.
        assertEquals(260, LayoutStart.label.align(40, 300, LayoutDirection.Rtl))
        assertEquals(0, LayoutStart.label.align(40, 300, LayoutDirection.Ltr))
    }

    @Test
    fun aLabelThatFillsItsRoomStaysPut() {
        assertEquals(0, LayoutStart.label.align(300, 300, LayoutDirection.Rtl))
    }

    @Test
    fun aBlockStartsOnTheLayoutsSideWhateverItsWords() {
        assertEquals(TextAlign.Right, LayoutStart.align(rtl = true))
        assertEquals(TextAlign.Left, LayoutStart.align(rtl = false))
    }

    @Test
    fun theAppsOwnLineTakesTheLayoutsDirection() {
        assertEquals(TextDirection.Rtl, LayoutStart.direction(rtl = true))
        assertEquals(TextDirection.Ltr, LayoutStart.direction(rtl = false))
    }
}
