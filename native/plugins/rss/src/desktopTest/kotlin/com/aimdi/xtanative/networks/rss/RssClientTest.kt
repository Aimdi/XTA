package com.aimdi.xtanative.networks.rss

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.HttpUrl

class RssClientTest {
    private fun fixture(name: String) = javaClass.getResource("/rss/$name")!!.readText()

    /** Answers each address from [pages]; any other is a 404. */
    private class FakeWeb(val pages: Map<String, String>) : XHttp {
        val asked = ArrayList<String>()
        val headers = ArrayList<Map<String, String>>()
        val redirects = ArrayList<Boolean>()

        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
            asked += url.toString()
            this.headers += headers
            redirects += followRedirects
            return when (val body = pages[url.toString()]) {
                null -> XResponse(404, "")
                "offline" -> throw IOException("offline")
                else -> XResponse(200, body)
            }
        }
    }

    @Test
    fun aChannelIsReadWithXtasUserAgentAndAccept() = runBlocking {
        val web = FakeWeb(mapOf("https://www.slowboring.com/feed" to fixture("slow_boring.xml")))

        val channel = RssClient(web).channel("https://www.slowboring.com/feed")

        assertEquals("Slow Boring", channel.title)
        assertEquals(listOf("https://www.slowboring.com/feed"), web.asked)
        assertEquals("XTA RSS plugin", web.headers.single()["User-Agent"])
        assertEquals(
            "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html;q=0.8, */*;q=0.5",
            web.headers.single()["Accept"],
        )
        assertEquals(listOf(true), web.redirects, "redirects are followed, as Dart's client does")
    }

    @Test
    fun itemsAreNamedAfterTheFollowedFeedAndBorrowItsIcon() = runBlocking {
        val web = FakeWeb(mapOf("https://news.example/index.rdf" to fixture("rdf.xml")))
        val feed = RssFeed(id = "news", feedUrl = "https://news.example/index.rdf", name = "My news", iconUrl = "https://news.example/icon.png")

        val page = RssClient(web).items(feed)

        assertNull(page.next, "a feed is one page")
        assertEquals(listOf("news", "news"), page.items.map { it.feedId })
        assertEquals(listOf("My news", "My news"), page.items.map { it.feedTitle })
        assertEquals(listOf("https://news.example/icon.png", "https://news.example/icon.png"), page.items.map { it.imageUrl })
        assertEquals("https://news.example/index.rdf::https://news.example/story/1", page.items[0].id, "ids stay the parser's")
    }

    @Test
    fun aRefusedReadIsANetworkRequestException() = runBlocking {
        val failure = assertFailsWith<NetworkRequestException> { RssClient(FakeWeb(emptyMap())).channel("https://gone.example/feed") }

        assertEquals("rss", failure.network)
        assertEquals(404, failure.code)
    }

    @Test
    fun noConnectionStaysAnIOException() {
        val web = FakeWeb(mapOf("https://down.example/feed" to "offline"))
        assertFailsWith<IOException> { runBlocking { RssClient(web).channel("https://down.example/feed") } }
    }

    @Test
    fun aSitesPageNamesItsFeedAndTheFeedIsReadOnce() = runBlocking {
        val web = FakeWeb(
            mapOf(
                "https://blog.example.org/" to fixture("site.html"),
                "https://blog.example.org/feed.xml" to fixture("atom_rich.xml"),
            ),
        )

        val feed = RssClient(web).lookup("blog.example.org")

        assertEquals(listOf("https://blog.example.org/", "https://blog.example.org/feed.xml"), web.asked)
        assertEquals(
            RssFeed(
                id = "https://blog.example.org/feed.xml",
                feedUrl = "https://blog.example.org/feed.xml",
                name = "Rich Atom",
                siteUrl = "https://atom.example/",
                iconUrl = "https://atom.example/logo.png",
                description = "Everything Atom can say",
            ),
            feed,
        )
    }

    @Test
    fun aNamedFeedThatFailsGivesWayToTheNextThenToTheUsualPaths() = runBlocking {
        val web = FakeWeb(
            mapOf(
                "https://blog.example.org/about" to fixture("site.html"),
                "https://cdn.example.org/atom.xml" to "<html><body>Not a feed</body></html>",
                "https://blog.example.org/rss" to fixture("slow_boring.xml"),
            ),
        )

        val url = RssClient(web).resolveFeedUrl("https://blog.example.org/about")

        assertEquals("https://blog.example.org/rss", url)
        assertEquals(
            listOf(
                "https://blog.example.org/about",
                "https://blog.example.org/feed.xml",
                "https://cdn.example.org/atom.xml",
                "https://blog.example.org/feed",
                "https://blog.example.org/rss",
            ),
            web.asked,
        )
    }

    @Test
    fun aPastedFeedAddressIsReadOnceAndNamedAfterItsHostWhenUntitled() = runBlocking {
        val web = FakeWeb(mapOf("https://quiet.example/feed" to "<rss><channel><item><link>https://quiet.example/1</link></item></channel></rss>"))

        val feed = RssClient(web).lookup("https://quiet.example/feed")

        assertEquals(listOf("https://quiet.example/feed"), web.asked)
        assertEquals("quiet.example", feed.name)
        assertEquals("https://quiet.example/feed", feed.feedUrl)
    }

    @Test
    fun whatIsNoAddressOrHasNoFeedIsAnRssException() = runBlocking {
        val notAUrl = assertFailsWith<RssException> { RssClient(FakeWeb(emptyMap())).lookup("   ") }
        assertEquals(RssException.Reason.NOT_A_URL, notAUrl.reason)

        val web = FakeWeb(mapOf("https://plain.example/" to "<html><head></head><body>Nothing</body></html>"))
        val none = assertFailsWith<RssException> { RssClient(web).lookup("https://plain.example/") }
        assertEquals(RssException.Reason.NO_FEED, none.reason)
        assertEquals(7, web.asked.size, "the page, then the six usual paths")
    }

    @Test
    fun aSitePageThatCannotBeReadFailsTheLookupOnceNoUsualPathHasAFeed() = runBlocking {
        val web = FakeWeb(emptyMap())
        val failure = assertFailsWith<NetworkRequestException> { RssClient(web).lookup("https://gone.example/") }
        assertEquals(404, failure.code, "the page's own refusal is what the reader is told")
        assertEquals(7, web.asked.size, "the page, then the six usual paths")
    }

    @Test
    fun aRefusedSitePageStillFindsItsFeedAtAUsualPath() = runBlocking {
        val walled = FakeWeb(mapOf("https://walled.example/feed" to fixture("slow_boring.xml")))
        assertEquals("https://walled.example/feed", RssClient(walled).lookup("walled.example").feedUrl)

        val gone = FakeWeb(mapOf("https://moved.example/feed" to fixture("slow_boring.xml")))
        assertFailsWith<NetworkRequestException> { RssClient(gone).lookup("https://moved.example/old/rss.xml") }
        assertEquals(listOf("https://moved.example/old/rss.xml"), gone.asked, "a feed's own address that fails is not swapped for another feed")
    }

    @Test
    fun theTimelineReadsAFewFeedsAtATime() = runBlocking {
        var reading = 0
        var most = 0
        val web = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                synchronized(this) { reading++; most = maxOf(most, reading) }
                kotlinx.coroutines.delay(5)
                synchronized(this) { reading-- }
                return XResponse(200, fixture("rdf.xml"))
            }
        }
        val feeds = (1..20).map { RssFeed(id = "f$it", feedUrl = "https://f$it.example/feed", name = "F$it") }

        val timeline = RssClient(web).timeline(feeds)

        assertEquals(0, timeline.failed)
        assertEquals(RssClient.AT_ONCE, most)
    }

    @Test
    fun theTimelineMergesEveryFeedNewestFirstAndCountsTheOnesThatFail() = runBlocking {
        val web = FakeWeb(
            mapOf(
                "https://news.example/index.rdf" to fixture("rdf.xml"),
                "https://www.slowboring.com/feed" to fixture("slow_boring.xml"),
            ),
        )
        val feeds = listOf(
            RssFeed(id = "news", feedUrl = "https://news.example/index.rdf", name = "News"),
            RssFeed(id = "gone", feedUrl = "https://gone.example/feed", name = "Gone"),
            RssFeed(id = "slow", feedUrl = "https://www.slowboring.com/feed", name = "Slow"),
        )

        val timeline = RssClient(web).timeline(feeds)

        assertEquals(1, timeline.failed)
        assertEquals(listOf("First story", "Second story", "Hello"), timeline.items.map { it.title })
        assertEquals(Instant.parse("2026-10-29T08:00:00Z"), timeline.items.first().publishedAt)
    }

    @Test
    fun aFeedAddressAnsweringAWebPageIsAFailureNotAnEmptyFeed() = runBlocking {
        val web = FakeWeb(mapOf("https://moved.example/feed" to "<!DOCTYPE html><html><body>Sign in to continue</body></html>"))

        val failure = assertFailsWith<NetworkRequestException> { RssClient(web).channel("https://moved.example/feed") }

        assertEquals(Rss.NETWORK, failure.network)
        assertEquals(200, failure.code, "an answer that could not be used, which the shared lists call something gone wrong")
    }

    @Test
    fun aFeedWithNoItemsYetIsStillAnEmptyFeed() = runBlocking {
        val web = FakeWeb(mapOf("https://quiet.example/feed" to """<rss version="2.0"><channel><title>Quiet</title></channel></rss>"""))

        val channel = RssClient(web).channel("https://quiet.example/feed")

        assertEquals("Quiet", channel.title)
        assertTrue(channel.items.isEmpty())
    }

    @Test
    fun aTimelineNoFeedAnswersSaysWhyTheFirstFailed() = runBlocking {
        val web = FakeWeb(mapOf("https://a.example/feed" to "offline", "https://b.example/feed" to "offline"))
        val feeds = listOf(
            RssFeed(id = "a", feedUrl = "https://a.example/feed", name = "A"),
            RssFeed(id = "b", feedUrl = "https://b.example/feed", name = "B"),
        )

        val timeline = RssClient(web).timeline(feeds)

        assertEquals(2, timeline.failed)
        assertTrue(timeline.problem is IOException, "no connection, for the timeline to say so: ${timeline.problem}")
    }

    @Test
    fun aStalledFeedIsCountedFailedWithinTheReadsBudgetAndTheRestStillShow() = runBlocking<Unit> {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val web = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                asked.incrementAndGet()
                if (url.host == "stalled.example") kotlinx.coroutines.awaitCancellation()
                return XResponse(200, fixture("rdf.xml"))
            }
        }
        val feeds = listOf(
            RssFeed(id = "stalled", feedUrl = "https://stalled.example/feed", name = "Stalled"),
            RssFeed(id = "news", feedUrl = "https://news.example/index.rdf", name = "News"),
        )
        val started = System.nanoTime()
        val timeline = RssClient(web).timeline(feeds, budgetMillis = 300)
        assertEquals(1, timeline.failed)
        assertTrue(timeline.items.isNotEmpty())
        assertTrue((System.nanoTime() - started) / 1_000_000 < 5_000, "the stalled feed holds nothing up past the budget")
    }

    @Test
    fun feedsStillWaitingWhenTheBudgetIsSpentFailWithoutBeingAsked() = runBlocking<Unit> {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val web = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                asked.incrementAndGet()
                kotlinx.coroutines.awaitCancellation()
            }
        }
        val feeds = (1..20).map { RssFeed(id = "f$it", feedUrl = "https://f$it.example/feed", name = "F$it") }
        val timeline = RssClient(web).timeline(feeds, budgetMillis = 200)
        assertEquals(20, timeline.failed)
        assertTrue(asked.get() < 20, "only the first wave was asked: ${asked.get()}")
    }

    @Test
    fun channelCacheReusesWithinTtlAndSendsConditionalGetOnForceAndExpiry() = runBlocking {
        var now = 1_000_000L
        val receivedHeaders = ArrayList<Map<String, String>>()
        val calls = AtomicInteger()
        val body = fixture("slow_boring.xml")
        val web = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                receivedHeaders += headers
                val n = calls.incrementAndGet()
                return if (n == 1) {
                    XResponse(
                        200,
                        body,
                        mapOf(
                            "ETag" to listOf("\"v1\""),
                            "Last-Modified" to listOf("Thu, 29 Oct 2026 08:00:00 GMT"),
                        ),
                    )
                } else {
                    XResponse(304, "")
                }
            }
        }
        val client = RssClient(web, clock = { now })

        val first = client.channel("https://www.slowboring.com/feed")
        assertEquals("Slow Boring", first.title)
        assertEquals(1, calls.get())

        // Within TTL, no HTTP request is made.
        val cached = client.channel("https://www.slowboring.com/feed")
        assertEquals("Slow Boring", cached.title)
        assertEquals(1, calls.get())

        // force=true bypasses TTL, sends conditional headers, and reuses cached channel on 304.
        val forced = client.channel("https://www.slowboring.com/feed", force = true)
        assertEquals("Slow Boring", forced.title)
        assertEquals(2, calls.get())
        assertEquals("\"v1\"", receivedHeaders.last()["If-None-Match"])
        assertEquals("Thu, 29 Oct 2026 08:00:00 GMT", receivedHeaders.last()["If-Modified-Since"])

        // 304 refreshed fetchedAt, so another non-forced read inside TTL hits cache again.
        assertEquals("Slow Boring", client.channel("https://www.slowboring.com/feed").title)
        assertEquals(2, calls.get())

        // After TTL expires, sends conditional headers again and reuses on 304.
        now += RssClient.TTL_MILLIS
        val expired = client.channel("https://www.slowboring.com/feed")
        assertEquals("Slow Boring", expired.title)
        assertEquals(3, calls.get())
        assertEquals("\"v1\"", receivedHeaders.last()["If-None-Match"])
    }

    @Test
    fun concurrentChannelReadsForTheSameFeedShareOneInFlightRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val body = fixture("slow_boring.xml")
        val web = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                calls.incrementAndGet()
                started.complete(Unit)
                gate.await()
                return XResponse(200, body)
            }
        }
        val client = RssClient(web)

        val first = async { client.channel("https://www.slowboring.com/feed") }
        started.await()
        val second = async { client.channel("https://www.slowboring.com/feed") }
        repeat(5) { yield() }
        gate.complete(Unit)

        assertEquals("Slow Boring", first.await().title)
        assertEquals("Slow Boring", second.await().title)
        assertEquals(1, calls.get(), "concurrent reads for the same feed share one HTTP call")
    }
}
