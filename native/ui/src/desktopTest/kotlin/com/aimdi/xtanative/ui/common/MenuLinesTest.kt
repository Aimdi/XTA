package com.aimdi.xtanative.ui.common

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The room a wrapped menu label keeps above and below it. */
class MenuLinesTest {
    @Test
    fun aWrappedLabelKeepsWhatOneLineHasInItsRow() {
        assertEquals(14.dp, MenuLines.padding(20.dp), "the default label: 20 dp of text centred in 48")
        assertEquals(9.dp, MenuLines.padding(30.dp), "text at 150%")
    }

    @Test
    fun largeTextKeepsTheLeast() {
        assertEquals(8.dp, MenuLines.padding(40.dp))
        assertEquals(8.dp, MenuLines.padding(60.dp))
    }
}
