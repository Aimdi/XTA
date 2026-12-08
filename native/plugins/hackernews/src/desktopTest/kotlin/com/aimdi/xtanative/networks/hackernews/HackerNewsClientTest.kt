package com.aimdi.xtanative.networks.hackernews

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import okhttp3.HttpUrl

class HackerNewsClientTest {
    private fun fixture(name: String) = javaClass.getResource("/hackernews/$name")!!.readText()

    /** Answers by path; records what was asked. */
    private class FakeHn(val answer: (HttpUrl) -> XResponse) : XHttp {
        val asked = ArrayList<HttpUrl>()
        val headers = ArrayList<Map<String, String>>()

        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
            synchronized(asked) {
                asked += url
                this.headers += headers
            }
            return answer(url)
        }
    }

    @Test
    fun anAlgoliaHitBecomesAStory() = runBlocking {
        val hn = FakeHn { XResponse(200, fixture("front_page.json")) }

        val page = HackerNewsClient(hn).feed(HnFeed.TOP)

        val url = hn.asked.single()
        assertEquals("hn.algolia.com", url.host)
        assertEquals("/api/v1/search", url.encodedPath)
        assertEquals("front_page", url.queryParameter("tags"))
        assertEquals("0", url.queryParameter("page"))
        assertEquals("50", url.queryParameter("hitsPerPage"))
        assertNull(url.queryParameter("query"))
        assertEquals("XTA Hacker News plugin", hn.headers.single()["User-Agent"])
        assertEquals("application/json", hn.headers.single()["Accept"])

        assertEquals("1", page.next, "nbPages 2: there is a page 1")
        val story = page.items.first()
        assertEquals(8863L, story.id)
        assertEquals("paulgraham.com", story.host)
        assertEquals("pg", story.author)
        assertEquals(100, story.score)
        assertEquals(12, story.commentCount)
        assertEquals(Instant.ofEpochSecond(1175714200), story.createdAt)
        assertEquals("story", story.type)
        assertEquals("", story.text)
    }

    @Test
    fun hitsTakeTheirTypeFromTagsAndAStoryIdStandsInForTheObjectId() = runBlocking {
        val page = HackerNewsClient(FakeHn { XResponse(200, fixture("front_page.json")) }).feed(HnFeed.TOP)

        assertEquals(listOf(8863L, 121003L, 42L), page.items.map { it.id }, "a hit with neither id is left out")
        val ask = page.items[1]
        assertEquals("ask", ask.type)
        assertNull(ask.url)
        assertNull(ask.host)
        assertEquals("or HN: the Next Iteration\n\nI get the impression that with Arc being released a lot of people...", ask.text)
        assertEquals("show", page.items[2].type)
        assertEquals(0, page.items[2].score)
    }

    @Test
    fun eachListAsksAlgoliaForItsTags() = runBlocking {
        val hn = FakeHn { XResponse(200, """{"nbPages": 1, "hits": []}""") }
        val client = HackerNewsClient(hn)

        for (feed in listOf(HnFeed.TOP, HnFeed.NEWEST, HnFeed.ASK, HnFeed.SHOW, HnFeed.JOBS)) client.feed(feed)

        assertEquals(
            listOf(
                "/api/v1/search" to "front_page",
                "/api/v1/search_by_date" to "story",
                "/api/v1/search" to "ask_hn",
                "/api/v1/search" to "show_hn",
                "/api/v1/search_by_date" to "job",
            ),
            hn.asked.map { it.encodedPath to it.queryParameter("tags") },
        )
    }

    @Test
    fun theNextPageIsAskedByItsNumberAndTheLastHasNoNext() = runBlocking {
        val hn = FakeHn { XResponse(200, fixture("front_page.json")) }

        val second = HackerNewsClient(hn).feed(HnFeed.TOP, cursor = "1")

        assertEquals("1", hn.asked.single().queryParameter("page"))
        assertNull(second.next, "page 1 of 2 is the last")
    }

    @Test
    fun searchAndSubmissionsAskForStories() = runBlocking {
        val hn = FakeHn { XResponse(200, """{"nbPages": 3, "hits": []}""") }
        val client = HackerNewsClient(hn)

        client.search("  rust async  ")
        client.search(" ")
        client.submissions(" pg ", cursor = "2")

        val (search, blank, submissions) = hn.asked
        assertEquals("/api/v1/search", search.encodedPath)
        assertEquals("story", search.queryParameter("tags"))
        assertEquals("rust async", search.queryParameter("query"))
        assertNull(blank.queryParameter("query"), "a blank query is left out")
        assertEquals("/api/v1/search_by_date", submissions.encodedPath)
        assertEquals("story,author_pg", submissions.queryParameter("tags"))
        assertEquals("2", submissions.queryParameter("page"))
    }

    @Test
    fun bestReadsFirebaseIdsThenItems() = runBlocking {
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, "[1, 2]")
                "/v0/item/1.json" -> XResponse(200, fixture("item_1.json"))
                else -> XResponse(200, """{"id": 2, "type": "comment", "text": "nope"}""")
            }
        }

        val page = HackerNewsClient(hn).feed(HnFeed.BEST)

        assertEquals("hacker-news.firebaseio.com", hn.asked.first().host)
        assertEquals(setOf("/v0/beststories.json", "/v0/item/1.json", "/v0/item/2.json"), hn.asked.map { it.encodedPath }.toSet())
        val story = page.items.single()
        assertEquals("Best", story.title)
        assertEquals("alice", story.author)
        assertEquals(9, story.score)
        assertEquals(3, story.commentCount)
        assertEquals("example.com", story.host)
        assertNull(page.next)
    }

    @Test
    fun bestPagesFiftyIdsAtATime() = runBlocking {
        val ids = (1..75).joinToString(prefix = "[", postfix = "]")
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, ids)
                else -> XResponse(200, """{"id": ${url.pathSegments.last().removeSuffix(".json")}, "type": "story", "title": "t"}""")
            }
        }
        val client = HackerNewsClient(hn)

        val first = client.feed(HnFeed.BEST)
        val second = client.feed(HnFeed.BEST, cursor = first.next)
        val past = client.feed(HnFeed.BEST, cursor = "2")

        assertEquals((1L..50L).toList(), first.items.map { it.id })
        assertEquals("1", first.next)
        assertEquals((51L..75L).toList(), second.items.map { it.id })
        assertNull(second.next)
        assertTrue(past.items.isEmpty())
        assertNull(past.next)
    }

    @Test
    fun aBestStoryThatFailsIsLeftOutAndTheRestStay() = runBlocking {
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, "[1, 2, 3]")
                "/v0/item/2.json" -> XResponse(503, "")
                else -> XResponse(200, """{"id": ${url.pathSegments.last().removeSuffix(".json")}, "type": "story", "title": "t"}""")
            }
        }
        assertEquals(listOf(1L, 3L), HackerNewsClient(hn).feed(HnFeed.BEST).items.map { it.id })
    }

    @Test
    fun aBestPageWhoseStoriesAllFailSaysSo() {
        val hn = FakeHn { url -> if (url.encodedPath == "/v0/beststories.json") XResponse(200, "[1, 2]") else XResponse(503, "") }
        val error = assertFailsWith<NetworkRequestException> { runBlocking { HackerNewsClient(hn).feed(HnFeed.BEST) } }
        assertEquals(503, error.code)
    }

    @Test
    fun bestAsksAtMostSixStoriesAtOnce() = runBlocking {
        val open = AtomicInteger()
        val most = AtomicInteger()
        val hn = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                if (url.encodedPath == "/v0/beststories.json") return XResponse(200, (1..50).joinToString(prefix = "[", postfix = "]"))
                most.accumulateAndGet(open.incrementAndGet(), ::maxOf)
                delay(5)
                open.decrementAndGet()
                return XResponse(200, """{"id": ${url.pathSegments.last().removeSuffix(".json")}, "type": "story", "title": "t"}""")
            }
        }
        assertEquals(50, withContext(Dispatchers.Default) { HackerNewsClient(hn).feed(HnFeed.BEST) }.items.size)
        assertEquals(HackerNewsClient.ITEMS_AT_ONCE, most.get())
    }

    @Test
    fun aThreadKeepsNestedCommentsAndCountsThem() = runBlocking {
        val hn = FakeHn { XResponse(200, fixture("thread.json")) }

        val thread = HackerNewsClient(hn).thread(10)

        assertEquals("/api/v1/items/10", hn.asked.single().encodedPath)
        assertEquals("Ask HN: tools", thread.story.title)
        assertEquals("Which tools do you use?\n\nAsking for a friend.", thread.story.text)
        assertEquals(4, thread.story.commentCount, "every comment with an id, at any depth")
        val first = thread.comments.single()
        assertEquals("Try this", first.text)
        assertEquals(Instant.ofEpochSecond(1175714300), first.createdAt)
        assertEquals(listOf("dan", null), first.children.map { it.author })
        val deleted = first.children[1]
        assertTrue(deleted.deleted)
        assertEquals("", deleted.text)
        assertEquals("erin", deleted.children.single().author, "replies to a deleted comment keep their place")
        assertFalse(first.deleted)
    }

    @Test
    fun aFirebaseUserKeepsKarmaAndAbout() = runBlocking {
        val hn = FakeHn { XResponse(200, fixture("user_pg.json")) }

        val user = HackerNewsClient(hn).user(" pg ")

        assertEquals("/v0/user/pg.json", hn.asked.single().encodedPath)
        assertEquals("pg", user.id)
        assertEquals(155000, user.karma)
        assertEquals("Bug fixer of paulgraham.com.\n\nAbout me", user.about)
        assertEquals(Instant.ofEpochSecond(1160418092), user.createdAt)
        assertEquals(3, user.submittedCount)
    }

    @Test
    fun anUnknownUserIsA404() = runBlocking {
        val failure = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, "null") }).user("nobody") }
        assertEquals("hackernews", failure.network)
        assertEquals(404, failure.code)
    }

    @Test
    fun anythingButA200IsANetworkRequestException() = runBlocking {
        val failure = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(503, "") }).feed(HnFeed.TOP) }
        assertEquals(503, failure.code)
        val created = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(204, "") }).thread(1) }
        assertEquals(204, created.code, "XTA accepted only 200")
    }

    @Test
    fun anAnswerThatIsNotJsonIsAFailureNotAnEmptyPage() = runBlocking {
        val failure = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, "<html>maintenance</html>") }).feed(HnFeed.NEWEST) }
        assertEquals("hackernews", failure.network)
        assertEquals(200, failure.code, "an answer that could not be used, which the shared lists call something gone wrong")
    }

    @Test
    fun aReshapedAnswerIsAFailureNotAnEmptyPage() = runBlocking {
        val search = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, """{"results": []}""") }).search("rust") }
        assertEquals(200, search.code)
        val best = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, """{"ids": [1]}""") }).feed(HnFeed.BEST) }
        assertEquals(200, best.code)
        val thread = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, "[]") }).thread(1) }
        assertEquals(200, thread.code)
        val user = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, "<html></html>") }).user("pg") }
        assertEquals(200, user.code, "a page, not Firebase's null: no 404")
    }

    @Test
    fun algoliasErrorWhereTheItemWasIsAFailureNotAnEmptyStory() = runBlocking {
        val failure = assertFailsWith<NetworkRequestException> { HackerNewsClient(FakeHn { XResponse(200, fixture("item_error.json")) }).thread(1) }
        assertEquals("hackernews", failure.network)
        assertEquals(200, failure.code)
        val bare = HackerNewsClient(FakeHn { XResponse(200, """{"id": 2, "children": []}""") }).thread(2)
        assertTrue(bare.comments.isEmpty(), "an item without comments is still the item")
    }

    @Test
    fun anEmptySearchIsStillAnEmptyPage() = runBlocking {
        val page = HackerNewsClient(FakeHn { XResponse(200, """{"hits": [], "nbPages": 0}""") }).search("zzzz")
        assertTrue(page.items.isEmpty())
        assertNull(page.next)
    }

    @Test
    fun bestWithOneDeletedItemAndTwentyNineFailuresThrowsInsteadOfReturningEmpty() {
        val ids = (1..30).joinToString(prefix = "[", postfix = "]")
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, ids)
                "/v0/item/1.json" -> XResponse(200, "null")
                else -> XResponse(503, "")
            }
        }
        val error = assertFailsWith<NetworkRequestException> { runBlocking { HackerNewsClient(hn).feed(HnFeed.BEST) } }
        assertEquals(503, error.code)
    }

    @Test
    fun bestSnapshotsIdsOnPageZeroAndReusesThemForSubsequentPagesWithinTtl() = runBlocking {
        var now = 1_700_000_000_000L
        val ids = (1..75).joinToString(prefix = "[", postfix = "]")
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, ids)
                else -> XResponse(200, """{"id": ${url.pathSegments.last().removeSuffix(".json")}, "type": "story", "title": "t"}""")
            }
        }
        val client = HackerNewsClient(hn, clock = { now })

        val page0 = client.feed(HnFeed.BEST)
        now += 30_000L
        val page1 = client.feed(HnFeed.BEST, cursor = page0.next)

        assertEquals((1L..50L).toList(), page0.items.map { it.id })
        assertEquals((51L..75L).toList(), page1.items.map { it.id })
        assertEquals(1, hn.asked.count { it.encodedPath == "/v0/beststories.json" }, "beststories.json fetched once across page 0 and page 1")

        now += HackerNewsClient.BEST_IDS_TTL_MILLIS
        client.feed(HnFeed.BEST, cursor = "1")
        assertEquals(2, hn.asked.count { it.encodedPath == "/v0/beststories.json" }, "expired snapshot re-fetches beststories.json")
    }

    @Test
    fun rateLimitParksPerHostHonoringRetryAfterClampedAndFallback() = runBlocking {
        var now = 1_700_000_000_000L
        var algoliaLimited = true
        val hn = FakeHn { url ->
            when {
                url.host == HackerNewsClient.ALGOLIA && algoliaLimited ->
                    XResponse(429, "", mapOf("Retry-After" to listOf("120")))
                url.host == HackerNewsClient.ALGOLIA -> XResponse(200, fixture("front_page.json"))
                else -> XResponse(200, fixture("user_pg.json"))
            }
        }
        val client = HackerNewsClient(hn, clock = { now })

        val first = assertFailsWith<NetworkRequestException> { client.feed(HnFeed.TOP) }
        assertEquals(429, first.code)
        assertEquals(now + 120_000L, first.retryAt?.toEpochMilli())
        assertEquals(1, hn.asked.size)

        // Second Algolia call fails fast with 0 HTTP requests while Firebase still works
        now += 30_000L
        val parked = assertFailsWith<NetworkRequestException> { client.search("rust") }
        assertEquals(429, parked.code)
        assertEquals(1_700_000_000_000L + 120_000L, parked.retryAt?.toEpochMilli())
        assertEquals(1, hn.asked.size, "Algolia is parked: zero additional HTTP calls")

        assertEquals("pg", client.user("pg").id, "Firebase is a separate host and remains unparked")
        assertEquals(2, hn.asked.size)

        // Once Retry-After elapses, Algolia resumes
        algoliaLimited = false
        now = 1_700_000_000_000L + 120_000L
        assertTrue(client.feed(HnFeed.TOP).items.isNotEmpty())
        assertEquals(3, hn.asked.size)

        // Fallback (60s) and clamping (10s..30m)
        val noHeader = HackerNewsClient(FakeHn { XResponse(429, "") }, clock = { now })
        assertEquals(now + HackerNewsClient.DEFAULT_RETRY_MILLIS, assertFailsWith<NetworkRequestException> { noHeader.feed(HnFeed.TOP) }.retryAt?.toEpochMilli())

        val tiny = HackerNewsClient(FakeHn { XResponse(429, "", mapOf("Retry-After" to listOf("2"))) }, clock = { now })
        assertEquals(now + HackerNewsClient.MIN_RETRY_MILLIS, assertFailsWith<NetworkRequestException> { tiny.feed(HnFeed.TOP) }.retryAt?.toEpochMilli())

        val huge = HackerNewsClient(FakeHn { XResponse(429, "", mapOf("Retry-After" to listOf("99999"))) }, clock = { now })
        assertEquals(now + HackerNewsClient.MAX_RETRY_MILLIS, assertFailsWith<NetworkRequestException> { huge.feed(HnFeed.TOP) }.retryAt?.toEpochMilli())
    }

    @Test
    fun submissionsOfBatchesAuthorsIntoAlgoliaOrTagsAndChunksLargeLists() = runBlocking {
        val hn = FakeHn { url ->
            val tags = url.queryParameter("tags").orEmpty()
            val id = if ("author_u21" in tags) 200 else 100
            XResponse(200, """{"nbPages":1,"hits":[{"objectID":"$id","title":"Story $id","author":"pg","created_at_i":$id}]}""")
        }
        val client = HackerNewsClient(hn)

        assertTrue(client.submissionsOf(emptyList()).isEmpty())
        assertTrue(hn.asked.isEmpty())

        val two = client.submissionsOf(listOf(" pg ", "dang", "pg"))
        assertEquals(1, hn.asked.size, "multiple authors batched into one Algolia request")
        assertEquals("/api/v1/search_by_date", hn.asked.single().encodedPath)
        assertEquals("story,(author_pg,author_dang)", hn.asked.single().queryParameter("tags"))
        assertEquals(listOf(100L), two.map { it.id })

        hn.asked.clear()
        val many = (1..25).map { "u$it" }
        val batched = client.submissionsOf(many)
        assertEquals(2, hn.asked.size, "25 authors split into chunks of 20 and 5")
        assertEquals(listOf(200L, 100L), batched.map { it.id }, "newest first across batches")

        // Very long author names split to stay under maxTagsLength.
        val longNames = (1..5).map { "a".repeat(200) + it }
        val longChunks = HackerNewsClient.chunkAuthors(longNames, maxPerChunk = 20, maxTagsLength = 500)
        assertTrue(longChunks.size > 1, "long author tags split by URL length bound")
    }

    @Test
    fun submissionsOfCachesWithinTtlRespectsForceAndCoalescesConcurrentReads() = runBlocking {
        var now = 1_700_000_000_000L
        val calls = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        var block = true
        val hn = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                val n = calls.incrementAndGet()
                if (block) {
                    started.complete(Unit)
                    gate.await()
                }
                return XResponse(200, """{"nbPages":1,"hits":[{"objectID":"$n","title":"Story $n","author":"pg","created_at_i":$n}]}""")
            }
        }
        val client = HackerNewsClient(hn, clock = { now })

        val first = async { client.submissionsOf(listOf("pg", "dang")) }
        started.await()
        val second = async { client.submissionsOf(listOf("dang", "pg")) }
        repeat(5) { yield() }
        gate.complete(Unit)

        assertEquals(listOf(1L), first.await().map { it.id })
        assertEquals(listOf(1L), second.await().map { it.id })
        assertEquals(1, calls.get(), "concurrent reads for the same author set share one request")

        block = false
        assertEquals(listOf(1L), client.submissionsOf(listOf("pg", "dang")).map { it.id })
        assertEquals(1, calls.get(), "cached within TTL")

        assertEquals(listOf(2L), client.submissionsOf(listOf("pg", "dang"), force = true).map { it.id })
        assertEquals(2, calls.get(), "force=true bypasses TTL cache")

        now += HackerNewsClient.AUTHORS_TTL_MILLIS
        assertEquals(listOf(3L), client.submissionsOf(listOf("pg", "dang")).map { it.id })
        assertEquals(3, calls.get(), "expired cache re-fetches")
    }

    @Test
    fun bestCachesFirebaseItemsWithinTtlAndEvictsLru() = runBlocking {
        var now = 1_700_000_000_000L
        var bestIds = "[1, 2, 3]"
        var failThree = true
        val itemCalls = AtomicInteger()
        val hn = FakeHn { url ->
            when (url.encodedPath) {
                "/v0/beststories.json" -> XResponse(200, bestIds)
                "/v0/item/2.json" -> {
                    itemCalls.incrementAndGet()
                    XResponse(200, "null")
                }
                "/v0/item/3.json" -> {
                    itemCalls.incrementAndGet()
                    if (failThree) XResponse(503, "") else XResponse(200, """{"id": 3, "type": "story", "title": "s3"}""")
                }
                else -> {
                    itemCalls.incrementAndGet()
                    val id = url.pathSegments.last().removeSuffix(".json")
                    XResponse(200, """{"id": $id, "type": "story", "title": "s$id"}""")
                }
            }
        }
        val client = HackerNewsClient(hn, clock = { now })

        // First visit fetches 1 (story), 2 (null/deleted), 3 (503 failure).
        assertEquals(listOf(1L), client.feed(HnFeed.BEST).items.map { it.id })
        assertEquals(3, itemCalls.get())

        // Revisit with overlapping IDs: 1 and 2 hit cache (0 calls), 3 was a failure so it retries, 4 is new.
        failThree = false
        bestIds = "[1, 2, 3, 4]"
        assertEquals(listOf(1L, 3L, 4L), client.feed(HnFeed.BEST).items.map { it.id })
        assertEquals(5, itemCalls.get(), "cached story and null item reuse cache; failed item and new item fetch")

        // Another revisit within TTL makes 0 item requests.
        assertEquals(listOf(1L, 3L, 4L), client.feed(HnFeed.BEST).items.map { it.id })
        assertEquals(5, itemCalls.get(), "revisit within TTL makes zero item HTTP calls")

        // Past ITEM_TTL_MILLIS, cached items expire and are re-fetched.
        now += HackerNewsClient.ITEM_TTL_MILLIS
        assertEquals(listOf(1L, 3L, 4L), client.feed(HnFeed.BEST).items.map { it.id })
        assertEquals(9, itemCalls.get(), "expired items re-fetch")

        // Fill to MAX_ITEM_CACHE (512) with 100 and 101 inserted singly first so their LRU positions are deterministic.
        bestIds = "[100]"
        client.feed(HnFeed.BEST)
        bestIds = "[101]"
        client.feed(HnFeed.BEST)
        val remaining = (102L until 100L + HackerNewsClient.MAX_ITEM_CACHE).toList()
        for (chunk in remaining.chunked(HackerNewsClient.PAGE_SIZE)) {
            bestIds = chunk.joinToString(prefix = "[", postfix = "]")
            client.feed(HnFeed.BEST)
        }
        val afterFill = itemCalls.get()
        // Touch item 100 (oldest) before inserting one more so item 101 becomes the LRU victim.
        bestIds = "[100]"
        client.feed(HnFeed.BEST)
        assertEquals(afterFill, itemCalls.get(), "item 100 still cached before eviction")

        bestIds = "[9999]"
        client.feed(HnFeed.BEST)
        assertEquals(afterFill + 1, itemCalls.get(), "inserting 513th item evicts LRU (101)")

        bestIds = "[100]"
        client.feed(HnFeed.BEST)
        assertEquals(afterFill + 1, itemCalls.get(), "recently touched item 100 survived eviction")

        bestIds = "[101]"
        client.feed(HnFeed.BEST)
        assertEquals(afterFill + 2, itemCalls.get(), "LRU item 101 was evicted and re-fetched")
    }

    @Test
    fun bestCoalescesConcurrentFirebaseItemReads() = runBlocking {
        val itemCalls = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val hn = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                if (url.encodedPath == "/v0/beststories.json") return XResponse(200, "[10, 20]")
                itemCalls.incrementAndGet()
                started.complete(Unit)
                gate.await()
                val id = url.pathSegments.last().removeSuffix(".json")
                return XResponse(200, """{"id": $id, "type": "story", "title": "Story $id"}""")
            }
        }
        val client = HackerNewsClient(hn)

        val first = async { client.feed(HnFeed.BEST) }
        started.await()
        val second = async { client.feed(HnFeed.BEST) }
        repeat(10) { yield() }
        gate.complete(Unit)

        assertEquals(listOf(10L, 20L), first.await().items.map { it.id })
        assertEquals(listOf(10L, 20L), second.await().items.map { it.id })
        assertEquals(2, itemCalls.get(), "concurrent BEST reads share one Firebase item fetch per id")
    }
}
