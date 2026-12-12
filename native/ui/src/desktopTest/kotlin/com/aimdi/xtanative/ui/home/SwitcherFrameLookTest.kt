package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.store.settings.DesignCorners
import com.aimdi.xtanative.ui.theme.DesignStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwitcherFrameLookTest {
    @Test
    fun buttonCornersFollowDesignSettingAndNeverExceedHalfTheFrame() {
        assertEquals(4f, SwitcherFrameLook.cornerRadius(DesignCorners.SHARP))
        assertEquals(8f, SwitcherFrameLook.cornerRadius(DesignCorners.ROUNDED))
        assertEquals(14f, SwitcherFrameLook.cornerRadius(DesignCorners.PILL))
        DesignCorners.entries.forEach { corners ->
            val radius = SwitcherFrameLook.cornerRadius(corners)
            assertTrue(radius > 0f && radius <= SwitcherFrameLook.BUTTON_SIZE / 2f, "radius $radius fits inside ${SwitcherFrameLook.BUTTON_SIZE}dp button")
        }
    }

    @Test
    fun sheetHeadCornersMatchDesignCardCorners() {
        DesignCorners.entries.forEach { corners ->
            assertEquals(
                DesignStyle(corners = corners).cardCorner.value,
                SwitcherFrameLook.sheetHeadCornerRadius(corners),
                "sheet head corners match cardCorner for $corners",
            )
        }
    }

    @Test
    fun marksLeaveCleanBreathingRoomInsideFrames() {
        assertTrue(SwitcherFrameLook.MARK_SIZE < SwitcherFrameLook.BUTTON_SIZE)
        assertTrue(SwitcherFrameLook.BUTTON_SIZE < SwitcherFrameLook.BADGE_BOX_SIZE)
        assertTrue(SwitcherFrameLook.SHEET_HEAD_MARK < SwitcherFrameLook.SHEET_HEAD_SIZE)
    }
}
