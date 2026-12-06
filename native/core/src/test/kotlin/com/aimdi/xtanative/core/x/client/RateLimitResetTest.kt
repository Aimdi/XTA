package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.core.x.XRateLimits
import com.aimdi.xtanative.core.x.parse.XText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RateLimitResetTest {
    @Test
    fun aResetIsAPositiveNumberOfSecondsAnInstantCanHold() {
        assertEquals(1_767_323_045L, XRateLimits.resetSeconds("1767323045"))
        assertEquals(1L, XRateLimits.resetSeconds("1"))
        assertEquals(XAccountPolicy.LATEST_RESET_SECONDS, XRateLimits.resetSeconds("${XAccountPolicy.LATEST_RESET_SECONDS}"))
        assertNull(XRateLimits.resetSeconds("${XAccountPolicy.LATEST_RESET_SECONDS + 1}"), "past what milliseconds can say")
        assertNull(XRateLimits.resetSeconds("0"))
        assertNull(XRateLimits.resetSeconds("-60"))
        assertNull(XRateLimits.resetSeconds("1767323045.5"))
        assertNull(XRateLimits.resetSeconds("soon"))
        assertNull(XRateLimits.resetSeconds(null))
    }

    @Test
    fun xsEscapesComeBackOnceAndNoFurther() {
        assertEquals("<b> & \"q\" 'a'", XText.unescape("&lt;b&gt; &amp; &quot;q&quot; &#39;a&#39;"))
        assertEquals("&lt; is how it is written", XText.unescape("&amp;lt; is how it is written"), "an escaped escape stays one")
        assertEquals("AT&T", XText.unescape("AT&T"))
    }
}
