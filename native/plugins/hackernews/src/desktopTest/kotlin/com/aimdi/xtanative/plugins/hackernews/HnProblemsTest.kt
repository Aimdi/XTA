package com.aimdi.xtanative.plugins.hackernews

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.hackernews.HackerNewsClient
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** A rate limit that says when it ends reaches the shared problem view with its end; every other failure as before. */
class HnProblemsTest {
    private val ends = Instant.parse("2026-12-06T12:04:00Z")

    @Test
    fun aRateLimitWithItsEndIsLimitedUntilThatEnd() {
        val error = NetworkRequestException(HackerNewsClient.NETWORK, 429, "Hacker News answered 429", retryAt = ends)
        assertEquals(Problem.RateLimitedUntil(ends.toEpochMilli()), HnProblems.of(error))
    }

    @Test
    fun aRateLimitWithoutAnEndAndOtherFailuresReadAsBefore() {
        assertEquals(Problem.RateLimited, HnProblems.of(NetworkRequestException(HackerNewsClient.NETWORK, 429, "limited")))
        assertEquals(Problem.Refused(503), HnProblems.of(NetworkRequestException(HackerNewsClient.NETWORK, 503, "down", retryAt = ends)))
        assertEquals(Problem.Other, HnProblems.of(NetworkRequestException(HackerNewsClient.NETWORK, 200, "unreadable")))
        assertEquals(Problem.Offline, HnProblems.of(IOException("offline")))
    }
}
