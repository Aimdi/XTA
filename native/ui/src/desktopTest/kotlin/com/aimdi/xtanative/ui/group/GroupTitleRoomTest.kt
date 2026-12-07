package com.aimdi.xtanative.ui.group

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GroupTitleRoomTest {
    @Test
    fun aWideBarShowsTheMarkAtAnyTextSize() {
        assertTrue(GroupTitleRoom.showsMark(400f, 1f))
        assertTrue(GroupTitleRoom.showsMark(400f, 1.5f))
    }

    @Test
    fun aNarrowWindowsBarGivesTheRoomToTheName() {
        // 420 px wide, the feed's five buttons leave the title about 108 dp.
        assertFalse(GroupTitleRoom.showsMark(108f, 1f))
        assertFalse(GroupTitleRoom.showsMark(108f, 1.5f))
    }

    @Test
    fun aLargerTextSizeNeedsMoreRoomForTheMark() {
        assertTrue(GroupTitleRoom.showsMark(160f, 1f))
        assertFalse(GroupTitleRoom.showsMark(160f, 1.5f))
    }

    @Test
    fun aTitleWithNoBoundShowsTheMark() {
        assertTrue(GroupTitleRoom.showsMark(Float.POSITIVE_INFINITY, 1.5f))
    }
}
