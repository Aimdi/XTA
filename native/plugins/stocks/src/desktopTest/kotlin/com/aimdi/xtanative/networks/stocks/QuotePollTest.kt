package com.aimdi.xtanative.networks.stocks

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** The live quotes' poll: every minute while the hosts answer, longer while they refuse, never before their Retry-After. */
class QuotePollTest {
    private val now = Instant.parse("2026-11-28T15:00:00Z")

    @Test
    fun aCleanRoundAsksAgainInAMinuteAndTroubleDoublesTheWaitUpToAQuarterHour() {
        val poll = QuotePoll()
        val trouble = QuoteRound(unavailable = 1)
        assertEquals(Duration.ofMinutes(1), poll.next(QuoteRound.CLEAN, now))
        assertEquals(listOf(2L, 4L, 8L, 15L, 15L), (1..5).map { poll.next(trouble, now).toMinutes() })
        assertEquals(Duration.ofMinutes(1), poll.next(QuoteRound.CLEAN, now), "one clean round goes back to a minute")
        assertEquals(Duration.ofMinutes(2), poll.next(trouble, now))
    }

    @Test
    fun aHostsRetryAfterIsWaitedOutEvenPastTheBackoff() {
        val poll = QuotePoll()
        assertEquals(Duration.ofMinutes(20), poll.next(QuoteRound(1, now.plus(Duration.ofMinutes(20))), now))
        assertEquals(QuotePoll.LONGEST_ASKED, QuotePoll().next(QuoteRound(1, now.plus(Duration.ofDays(2))), now), "a day's wait is read as a mistake")
        assertEquals(Duration.ofMinutes(2), QuotePoll().next(QuoteRound(1, now.minusSeconds(5)), now), "a time gone by asks nothing more")
    }

    @Test
    fun onlyAHostNotAnsweringIsTroubleNotASymbolItDoesNotKnow() {
        assertTrue(QuoteRound.of(IOException("offline")).troubled)
        assertTrue(QuoteRound.of(NetworkRequestException(PriceHosts.YAHOO, 429, "429")).troubled)
        assertFalse(QuoteRound.of(NetworkRequestException(PriceHosts.YAHOO, 404, "404")).troubled)
        assertFalse(QuoteRound.of(TickerException(TickerErrorKind.NOT_FOUND, "none")).troubled)
        val later = now.plusSeconds(90)
        assertEquals(later, (QuoteRound(1, now) + QuoteRound(2, later)).retryAt)
        assertEquals(3, (QuoteRound(1, now) + QuoteRound(2, later)).unavailable)
    }

    @Test
    fun retryAfterIsReadInSecondsOrAsADate() {
        assertEquals(now.plusSeconds(120), PriceHttp.retryAt("120", now))
        assertEquals(Instant.parse("2026-11-28T15:10:00Z"), PriceHttp.retryAt("Sat, 28 Nov 2026 15:10:00 GMT", now))
        assertNull(PriceHttp.retryAt(null, now))
        assertNull(PriceHttp.retryAt("soon", now))
    }

    @Test
    fun theReadersRetryAsksThroughAWaitYahooNamedNoTimeFor() = runBlocking<Unit> {
        var clock = Instant.now()
        val http = FakeHttp { XResponse(429, "") }
        val cache = TickerQuoteCache(TickerClient(http, coinSources = emptyList(), health = PriceSourceHealth()), now = { clock })

        cache.ensure(listOf("AAPL"))
        val first = http.asked.size
        assertNotNull(cache.parked())
        cache.ensure(listOf("AAPL"))
        assertEquals(first, http.asked.size, "a poll waits the rest out")

        cache.refresh(listOf("AAPL"))
        val second = http.asked.size
        assertTrue(second > first, "the reader's Retry asks")
        assertNotNull(cache.parked(), "refused again, Yahoo is parked again")
        cache.refresh(listOf("AAPL"))
        assertEquals(second, http.asked.size, "a second Retry at once does not ask")

        clock = clock.plus(TickerQuoteCache.ASK_AGAIN).plusSeconds(1)
        cache.refresh(listOf("AAPL"))
        assertTrue(http.asked.size > second, "a Retry a while later asks again")
    }

    @Test
    fun aRefusalStopsTheRoundAndParksYahooUntilItsRetryAfter() = runBlocking<Unit> {
        var clock = Instant.now()
        var refusing = true
        val http = FakeHttp { if (refusing) XResponse(429, "", mapOf("Retry-After" to listOf("300"))) else answer("no", 404) }
        val cache = TickerQuoteCache(TickerClient(http, coinSources = emptyList(), health = PriceSourceHealth { clock }), now = { clock })
        val symbols = listOf("AAPL", "MSFT", "NVDA", "TSLA", "AMZN", "META", "GOOG", "NFLX", "AMD", "INTC")

        val round = cache.ensure(symbols)
        assertTrue(http.asked.size in 1..TickerQuoteCache.MAX_CONCURRENT, "the round stops on refusal")
        val askedBeforePark = http.asked.size
        assertEquals(symbols.size, round.unavailable)
        assertNotNull(round.retryAt)
        assertEquals(symbols.toSet(), cache.quotes.value.failed, "every row due says its price did not come")
        assertNotNull(cache.parked())

        cache.refresh(listOf("AAPL"))
        assertEquals(askedBeforePark, http.asked.size, "nothing is asked while Yahoo is parked")

        refusing = false
        clock = clock.plusSeconds(301)
        assertNull(cache.parked())
        cache.refresh(listOf("AAPL"))
        assertTrue(http.asked.size > askedBeforePark, "asked again once the wait is over")
    }

    @Test
    fun aLookupThatBreaksOnAPageItCannotReadStillShowsOnItsRow() = runBlocking<Unit> {
        val http = FakeHttp { throw IllegalStateException("a page that read wrong") }
        val cache = TickerQuoteCache(TickerClient(http, coinSources = emptyList(), health = PriceSourceHealth()), now = { now })
        cache.ensure(listOf("AAPL"))
        assertEquals(setOf("AAPL"), cache.quotes.value.failed)
    }

    @Test
    fun aPriceThatCouldNotBeBroughtUpToDateIsStale() {
        val quote = YahooFinance.quote(yahooChart(mapOf("symbol" to "AAPL", "regularMarketPrice" to 200.0, "chartPreviousClose" to 190.0), listOf(1L, 2L), listOf(1, 2)), "AAPL")
        assertTrue(QuoteRows.stale(quote, failed = true))
        assertFalse(QuoteRows.stale(quote, failed = false))
        assertFalse(QuoteRows.stale(null, failed = true), "no price at all is no data, not stale")
    }

    @Test
    fun thePriceHostsAreAskedAsACurrentDesktopChrome() {
        val agent = TickerClient.DEFAULT_USER_AGENT
        val major = Regex("""Chrome/(\d+)\.""").find(agent)?.groupValues?.get(1)?.toInt() ?: 0
        assertTrue(major >= 157, "an agent that is no browser draws Yahoo's 429s: $agent")
        assertTrue("Mobile" !in agent && "Windows NT 10.0; Win64; x64" in agent, agent)
    }
}
