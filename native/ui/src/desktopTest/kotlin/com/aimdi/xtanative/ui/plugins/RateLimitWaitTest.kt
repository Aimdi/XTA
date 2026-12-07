package com.aimdi.xtanative.ui.plugins

import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_limiting
import com.aimdi.xtanative.ui.generated.resources.plugin_problem_rate_limited
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** How a plugin screen says when a rate limit ends: not known, in minutes, at a clock time, or already over. */
class RateLimitWaitTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val now = Instant.parse("2026-12-06T12:00:00Z").toEpochMilli()
    private fun at(text: String) = Instant.parse(text).toEpochMilli()

    @Test
    fun noKnownEndKeepsTodaysWords() {
        assertEquals(RateLimitWait.Unknown, RateLimitWait.of(null, now, zone))
    }

    @Test
    fun anEndThatHasPassedIsRetriedAsEver() {
        assertEquals(RateLimitWait.Passed, RateLimitWait.of(now, now, zone))
        assertEquals(RateLimitWait.Passed, RateLimitWait.of(now - 5_000, now, zone))
    }

    @Test
    fun anEndWithinTheHourIsSaidInWholeMinutesRoundedUp() {
        assertEquals(RateLimitWait.Minutes(1), RateLimitWait.of(now + 1_000, now, zone))
        assertEquals(RateLimitWait.Minutes(4), RateLimitWait.of(now + 3 * 60_000 + 1, now, zone))
        assertEquals(RateLimitWait.Minutes(4), RateLimitWait.of(now + 4 * 60_000, now, zone))
        assertEquals(RateLimitWait.Minutes(59), RateLimitWait.of(now + 59 * 60_000, now, zone))
    }

    @Test
    fun anHourOrMoreIsSaidAsTheClockTimeWithItsDateWhenNotToday() {
        val later = at("2026-12-06T14:30:00Z")
        assertEquals(RateLimitWait.Until(later, today = true), RateLimitWait.of(later, now, zone))
        assertEquals(RateLimitWait.Until(now + 60 * 60_000, today = true), RateLimitWait.of(now + 60 * 60_000, now, zone))
        val tomorrow = at("2026-12-07T00:30:00Z")
        assertEquals(RateLimitWait.Until(tomorrow, today = false), RateLimitWait.of(tomorrow, now, zone))
    }

    @Test
    fun theWordsMoveOnAtEachWholeMinuteOfTheWait() {
        assertEquals(30_000, RateLimitWait.nextChangeIn(now + 4 * 60_000 + 30_000, now))
        assertEquals(60_000, RateLimitWait.nextChangeIn(now + 4 * 60_000, now))
    }

    @Test
    fun aFailedPagesTitleStaysAsTheMinutesPassAndTheWaitGoesUnderIt() {
        // The title is a polite live region: words that changed each minute were read out each minute.
        val titles = listOf(RateLimitWait.Minutes(4), RateLimitWait.Minutes(3), RateLimitWait.Until(now + 90 * 60_000, today = true)).map(::rateLimitTitle)
        assertEquals(listOf(Res.string.plugin_problem_limiting), titles.distinct())
        assertEquals(Res.string.plugin_problem_rate_limited, rateLimitTitle(RateLimitWait.Unknown))
        assertEquals(Res.string.plugin_problem_rate_limited, rateLimitTitle(RateLimitWait.Passed))
        assertEquals("Limiting.\nTry again in 4 minutes.", ProblemLines("Limiting.", "Try again in 4 minutes.").text)
        assertEquals("Limited.", ProblemLines("Limited.").text)
    }

    @Test
    fun aViewGivenANewEndSaysItAtOnceNotWhatTheOldOneCameTo() = runBlocking {
        // A Discover row whose source was limited again after its first wait had passed kept "Passed", and said no wait.
        val told = mutableListOf<RateLimitWait>()
        followRateLimit(now - 1, zone, { now }) { told += it }
        assertEquals(listOf<RateLimitWait>(RateLimitWait.Passed), told)
        told.clear()
        val following = launch { followRateLimit(now + 10 * 60_000, zone, { now }) { told += it } }
        repeat(5) { yield() }
        following.cancel()
        assertEquals(listOf<RateLimitWait>(RateLimitWait.Minutes(10)), told)
        told.clear()
        followRateLimit(null, zone, { now }) { told += it }
        assertEquals(listOf<RateLimitWait>(RateLimitWait.Unknown), told)
    }

    @Test
    fun theEndComesFromTheFailedRead() {
        val until = Instant.parse("2026-12-06T12:04:00Z")
        assertEquals(until.toEpochMilli(), rateLimitResetOf(NetworkRequestException("mastodon", 429, "HTTP 429", until)))
        assertNull(rateLimitResetOf(NetworkRequestException("mastodon", 429, "HTTP 429")))
        assertNull(rateLimitResetOf(NetworkRequestException("mastodon", 503, "HTTP 503", until)))
        assertNull(rateLimitResetOf(IOException("offline")))
    }

    @Test
    fun aPagedListKeepsThePluginsKindAndRemembersTheEndBeside() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val until = Instant.parse("2026-12-06T12:04:00Z")
        val list = PagedItems<String>(scope, key = { it }) { throw NetworkRequestException("hackernews", 429, "HTTP 429", until) }
        repeat(10) { yield() }
        assertEquals(Problem.RateLimited, list.state.value.problem, "the plugins' own words switch over the first kinds")
        assertEquals(until.toEpochMilli(), list.problemResetsAt)
        scope.cancel()
    }

    @Test
    fun aPagedListOfXPostsTakesXsReset() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        val list = PagedItems<String>(scope, key = { it }) { throw XRateLimitedException(resetsAt = now) }
        repeat(10) { yield() }
        assertEquals(Problem.RateLimited, list.state.value.problem)
        assertEquals(now, list.problemResetsAt)
        scope.cancel()
    }
}
