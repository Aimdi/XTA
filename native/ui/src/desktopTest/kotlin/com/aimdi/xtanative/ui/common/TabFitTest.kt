package com.aimdi.xtanative.ui.common

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TabFitTest {
    @Test
    fun shortLabelsShareANarrowWindow() {
        // A profile's four tabs in a 388 dp column: 97 dp each, a 50 dp label and its 32 dp of padding.
        assertTrue(TabFit.fills(388f, 50f, 4))
    }

    @Test
    fun aLabelWiderThanItsShareMakesTheRowScroll() {
        // "Replies" at a large text size, or a longer German word.
        assertFalse(TabFit.fills(388f, 75f, 4))
    }

    @Test
    fun aLabelThatJustFitsStillShares() {
        assertTrue(TabFit.fills(4 * (60f + 2 * TabFit.LABEL_PADDING), 60f, 4))
    }

    @Test
    fun aWiderColumnTakesLongerLabels() {
        assertFalse(TabFit.fills(560f, 90f, 5))
        assertTrue(TabFit.fills(720f, 90f, 5))
    }

    @Test
    fun noTabsNeverShare() {
        assertFalse(TabFit.fills(400f, 0f, 0))
    }
}
