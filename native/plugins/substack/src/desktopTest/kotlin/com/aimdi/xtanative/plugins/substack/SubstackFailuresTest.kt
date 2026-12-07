package com.aimdi.xtanative.plugins.substack

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.substack.Substack
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A read Substack's Cloudflare turned away is told as such, with the page to open in the browser. */
class SubstackFailuresTest {
    @Test
    fun onlySubstacksOwn403IsTheBotCheck() {
        assertTrue(SubstackFailures.turnedAway(NetworkRequestException(Substack.NETWORK, 403, "Substack refused this connection")))
        assertFalse(SubstackFailures.turnedAway(NetworkRequestException(Substack.NETWORK, 404, "This is not a Substack publication")))
        assertFalse(SubstackFailures.turnedAway(NetworkRequestException("medium", 403, "no")))
        assertFalse(SubstackFailures.turnedAway(IOException("offline")))
        assertFalse(SubstackFailures.turnedAway(null))
    }

    @Test
    fun aRateLimitThatSaysWhenItEndsIsLimitedUntilThenOtherFailuresReadAsBefore() {
        val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()
        assertEquals(Problem.RateLimitedUntil(now + 240_000), SubstackFailures.problem(Substack.rateLimited("on.substack.com", 240_000, now)))
        assertEquals(Problem.RateLimited, SubstackFailures.problem(NetworkRequestException(Substack.NETWORK, 429, "limited")))
        assertEquals(Problem.Refused(404), SubstackFailures.problem(Substack.notAPublication()))
        assertEquals(Problem.Other, SubstackFailures.problem(NetworkRequestException(Substack.NETWORK, 200, "unreadable")))
        assertEquals(Problem.Offline, SubstackFailures.problem(IOException("offline")))
    }

    @Test
    fun aTypedLinkOpensItselfAHandleOrNameItsPublication() {
        assertEquals("https://on.substack.com/p/a-post", SubstackFailures.pageOf(" https://on.substack.com/p/a-post "))
        assertEquals("https://platformer.substack.com/", SubstackFailures.pageOf("@platformer"))
        assertNull(SubstackFailures.pageOf("  "))
    }
}
