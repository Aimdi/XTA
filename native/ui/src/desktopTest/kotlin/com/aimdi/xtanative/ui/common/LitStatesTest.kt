package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LitStatesTest {
    @Test
    fun eachStateHoldsUntilItsOwnEnd() {
        val lit = LitStates()
        val hover = HoverInteraction.Enter()
        val press = PressInteraction.Press(Offset.Zero)
        lit.track(hover)
        lit.track(press)
        assertTrue(lit.hovered)
        assertTrue(lit.pressed)
        lit.track(PressInteraction.Release(press))
        assertFalse(lit.pressed)
        assertTrue(lit.hovered)
        lit.track(HoverInteraction.Exit(hover))
        assertFalse(lit.hovered)
    }

    @Test
    fun aCancelledPressAndALostFocusEnd() {
        val lit = LitStates()
        val press = PressInteraction.Press(Offset.Zero)
        val focus = FocusInteraction.Focus()
        lit.track(press)
        lit.track(focus)
        assertTrue(lit.focused)
        lit.track(PressInteraction.Cancel(press))
        lit.track(FocusInteraction.Unfocus(focus))
        assertFalse(lit.pressed)
        assertFalse(lit.focused)
    }

    @Test
    fun anEndOfAnotherLeavesTheStateOn() {
        val lit = LitStates()
        val first = HoverInteraction.Enter()
        lit.track(first)
        lit.track(HoverInteraction.Enter())
        lit.track(HoverInteraction.Exit(first))
        assertTrue(lit.hovered)
    }

    @Test
    fun clearedItIsUnlit() {
        val lit = LitStates()
        lit.track(HoverInteraction.Enter())
        lit.track(FocusInteraction.Focus())
        lit.track(PressInteraction.Press(Offset.Zero))
        lit.clear()
        assertFalse(lit.hovered)
        assertFalse(lit.focused)
        assertFalse(lit.pressed)
    }
}
