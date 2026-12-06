package com.aimdi.xtanative.ui.post

import kotlin.test.Test
import kotlin.test.assertEquals

class ViewsPluralTest {
    @Test
    fun aViewCountTakesItsOwnPluralUntilItIsAbbreviated() {
        assertEquals(0, viewsPluralCount(0))
        assertEquals(1, viewsPluralCount(1))
        assertEquals(21, viewsPluralCount(21), "Slavic plurals read the count's last digits")
        assertEquals(999, viewsPluralCount(999))
        assertEquals(1000, viewsPluralCount(1000), "1K reads as thousands")
        assertEquals(1000, viewsPluralCount(1_001))
        assertEquals(1000, viewsPluralCount(5_000_000_000), "past what an Int holds")
    }
}
