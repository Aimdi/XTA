package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** The shared listing cache, the merged following feed and the gallery loader, as XTA's reddit_listing_cache_test and reddit_gallery_loader_test hold them. */
class RedditFeedsTest {
    private var now = 1_700_000_000_000L
    private val key = RedditListingKey("dartlang", RedditSort.HOT, null)

    private fun cache(maxEntries: Int = RedditListingCache.MAX_ENTRIES) = RedditListingCache(maxEntries = maxEntries, clock = { now })

    private fun onePost(id: String) = Page(listOf(RedditPost(id = id, title = id, subreddit = "dartlang", permalink = "/r/dartlang/comments/$id/")), null)

    @Test
    fun aListingFetchedForOneSurfaceIsHandedToTheNext() = runBlocking {
        val subject = cache()
        val fetches = AtomicInteger()
        val first = subject.listing(key) { fetches.incrementAndGet(); onePost("a") }
        now += 30_000
        val second = subject.listing(key) { fetches.incrementAndGet(); onePost("b") }

        assertEquals(1, fetches.get())
        assertEquals(first, second)
    }

    @Test
    fun surfacesAskingAtTheSameMomentJoinOneRequest() = runBlocking {
        val subject = cache()
        val gate = CompletableDeferred<Page<RedditPost>>()
        val fetches = AtomicInteger()
        val both = List(2) { async { subject.listing(key) { fetches.incrementAndGet(); gate.await() } } }
        gate.complete(onePost("a"))

        assertEquals(listOf("a", "a"), both.awaitAll().map { it.items.single().id })
        assertEquals(1, fetches.get(), "the second joined the request in flight")
    }

    @Test
    fun aSortOrAWindowOfItsOwnIsAListingOfItsOwn() = runBlocking {
        val subject = cache()
        val fetches = AtomicInteger()
        val count: suspend () -> Page<RedditPost> = { fetches.incrementAndGet(); Page(emptyList(), null) }
        subject.listing(key, fetch = count)
        subject.listing(key.copy(sort = RedditSort.NEW), fetch = count)
        subject.listing(RedditListingKey("dartlang", RedditSort.TOP, RedditTimeFilter.WEEK), fetch = count)
        subject.listing(RedditListingKey("dartlang", RedditSort.TOP, RedditTimeFilter.MONTH), fetch = count)

        assertEquals(4, fetches.get())
    }

    @Test
    fun aForcedRefreshGoesPastItAndIsWhatTheNextReaderIsHanded() = runBlocking {
        val subject = cache()
        val fetches = AtomicInteger()
        val fetch: suspend () -> Page<RedditPost> = { onePost("post${fetches.incrementAndGet()}") }
        subject.listing(key, fetch = fetch)

        assertEquals("post2", subject.listing(key, forceRefresh = true, fetch = fetch).items.single().id)
        assertEquals("post2", subject.listing(key, fetch = fetch).items.single().id)
        assertEquals(2, fetches.get())
    }

    @Test
    fun anOldEntryIsFetchedAgainAndReplacedNotAccumulatedHoweverFastItSettled() = runBlocking {
        // A fetch can be done before its caller awaits it; it has to have settled by then all the same.
        repeat(50) {
            val subject = cache()
            val fetches = AtomicInteger()
            subject.listing(key) { fetches.incrementAndGet(); onePost("a") }
            now += RedditListingCache.TTL_MILLIS + 1_000
            subject.listing(key) { fetches.incrementAndGet(); onePost("a") }

            assertEquals(2, fetches.get())
            assertEquals(1, subject.size)
        }
    }

    @Test
    fun aFailureIsHandedToTheNextSurfaceThenForgottenSoonerThanASuccess() = runBlocking {
        val subject = cache()
        val fetches = AtomicInteger()
        val failing: suspend () -> Page<RedditPost> = { fetches.incrementAndGet(); throw notFound("gone") }

        assertFailsWith<NetworkRequestException> { subject.listing(key, fetch = failing) }
        assertFailsWith<NetworkRequestException> { subject.listing(key, fetch = failing) }
        assertEquals(1, fetches.get(), "the second surface was handed the same failure")
        now += RedditListingCache.FAILURE_TTL_MILLIS + 1_000
        assertFailsWith<NetworkRequestException> { subject.listing(key, fetch = failing) }
        assertEquals(2, fetches.get())

        val good = RedditListingKey("flutterdev", RedditSort.HOT, null)
        subject.listing(good) { fetches.incrementAndGet(); onePost("a") }
        now += RedditListingCache.FAILURE_TTL_MILLIS + 1_000
        subject.listing(good) { fetches.incrementAndGet(); onePost("a") }
        assertEquals(3, fetches.get(), "a good listing outlives the failure window")
    }

    @Test
    fun itStopsGrowingDroppingTheLeastRecentlyUsed() = runBlocking {
        val subject = cache(maxEntries = 2)
        val empty: suspend () -> Page<RedditPost> = { Page(emptyList(), null) }
        fun keyOf(name: String) = RedditListingKey(name, RedditSort.HOT, null)
        subject.listing(keyOf("a"), fetch = empty)
        subject.listing(keyOf("b"), fetch = empty)
        subject.listing(keyOf("a"), fetch = empty)
        subject.listing(keyOf("c"), fetch = empty)
        assertEquals(2, subject.size)

        val fetches = AtomicInteger()
        val counted: suspend () -> Page<RedditPost> = { fetches.incrementAndGet(); Page(emptyList(), null) }
        subject.listing(keyOf("a"), fetch = counted)
        assertEquals(0, fetches.get(), "a was used most recently")
        subject.listing(keyOf("b"), fetch = counted)
        assertEquals(1, fetches.get(), "b was the least recently used")

        subject.clear()
        assertEquals(0, subject.size)
    }

    /** Followed communities over the API, each answering with [posts]; one in [failing] is private (breaking any batch containing it). */
    private class Communities(val posts: Map<String, List<String>>, val failing: Set<String> = emptySet()) {
        val http = FakeReddit { asked ->
            val names = asked.url.pathSegments[1].split('+')
            if (names.any { it in failing }) {
                page("", 404)
            } else {
                page(listingBody(children = names.flatMap { posts[it].orEmpty() }.joinToString(",")))
            }
        }
        val requests: List<String> get() = http.urls.map { it.pathSegments.drop(1).joinToString("/") }
        val feed = RedditFollowingFeed(RedditClient(http))
    }

    private val signedIn = RedditSession(userToken = "tok")

    private fun post(sub: String, id: String, at: Long? = 1_769_000_000, stickied: Boolean = false, score: Int = 0, over18: Boolean = false) =
        """{"kind":"t3","data":{"id":"$id","title":"$id","subreddit":"$sub","permalink":"/r/$sub/comments/$id/","score":$score,""" +
            """"stickied":$stickied,"over_18":$over18${at?.let { ",\"created_utc\":$it" }.orEmpty()}}}"""

    @Test
    fun everySurfaceReadingTheSameCommunitiesPaysForOneFetchBetweenThem() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a")), "flutterdev" to listOf(post("flutterdev", "b"))))
        reddit.feed.posts(listOf("dartlang", "flutterdev"), limit = 10, session = signedIn)
        reddit.feed.posts(listOf("dartlang", "flutterdev"), limit = 10, session = signedIn)
        reddit.feed.posts(listOf("dartlang", "flutterdev"), session = signedIn)

        assertEquals(1, reddit.requests.size, "one batched request across all surfaces")
        assertEquals(listOf("dartlang+flutterdev/hot"), reddit.requests)
    }

    @Test
    fun aGroupSharingACommunityWithTheTabDoesNotFetchItAgainAndOneNamedTwiceIsReadOnce() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a")), "androiddev" to listOf(post("androiddev", "c"))))
        reddit.feed.posts(listOf("dartlang", "dartlang"), session = signedIn)
        reddit.feed.posts(listOf("dartlang", "androiddev"), session = signedIn)

        assertEquals(listOf("dartlang/hot", "androiddev/hot"), reddit.requests)
    }

    @Test
    fun oneCommunityThatFailsAddsNothingButAllOfThemFailingIsAFailure(): Unit = runBlocking {
        val some = Communities(mapOf("dartlang" to listOf(post("dartlang", "a"))), failing = setOf("gone"))
        assertEquals(listOf("a"), some.feed.posts(listOf("dartlang", "gone"), session = signedIn).map { it.id })

        val none = Communities(emptyMap(), failing = setOf("gone", "private"))
        val read = runCatching { none.feed.posts(listOf("gone", "private"), session = signedIn) }
        assertTrue(read.isFailure, "nothing could be read: the feed says so, not that there is nothing new")
    }

    @Test
    fun aForcedReadReachesRedditAgain() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a"))))
        reddit.feed.posts(listOf("dartlang"), session = signedIn)
        reddit.feed.posts(listOf("dartlang"), forceRefresh = true, session = signedIn)

        assertEquals(2, reddit.requests.size)
    }

    @Test
    fun aForcedReadThatFailsAnswersWithTheListingStillHeldWhichStaysTheCachedOne() = runBlocking {
        val subject = cache()
        val fetches = AtomicInteger()
        val throttled: suspend () -> Page<RedditPost> = { fetches.incrementAndGet(); throw refused(429, "HTTP 429") }
        subject.listing(key) { onePost("held") }

        assertEquals("held", subject.listing(key, forceRefresh = true, fetch = throttled).items.single().id)
        assertEquals("held", subject.listing(key, fetch = throttled).items.single().id, "the failure did not take the listing's place")
        assertEquals(1, fetches.get())
    }

    @Test
    fun aForcedReadThatFailsWithNothingHeldIsTheFailure(): Unit = runBlocking {
        val subject = cache()
        val throttled: suspend () -> Page<RedditPost> = { throw refused(429, "HTTP 429") }

        assertFailsWith<NetworkRequestException> { subject.listing(key, forceRefresh = true, fetch = throttled) }
    }

    @Test
    fun aListingHeldTooLongIsNotWhatAFailedForcedReadFallsBackTo(): Unit = runBlocking {
        val subject = cache()
        subject.listing(key) { onePost("old") }
        now += RedditListingCache.TTL_MILLIS + 1_000

        assertFailsWith<NetworkRequestException> { subject.listing(key, forceRefresh = true) { throw refused(429, "HTTP 429") } }
    }

    @Test
    fun aPullThatRedditThrottlesKeepsThePostsOfTheReadBefore() = runBlocking {
        var throttled = false
        val http = FakeReddit { asked ->
            if (throttled) {
                page("", 429)
            } else {
                val children = asked.url.pathSegments[1].split('+').joinToString(",") { post(it, "a") }
                page(listingBody(children = children))
            }
        }
        val feed = RedditFollowingFeed(RedditClient(http))
        feed.posts(listOf("dartlang", "flutterdev"), session = signedIn)
        throttled = true

        val pulled = feed.posts(listOf("dartlang", "flutterdev"), forceRefresh = true, session = signedIn)
        assertEquals(setOf("dartlang", "flutterdev"), pulled.mapTo(HashSet()) { it.subreddit }, "stale posts, not an error")
        assertEquals(2, http.urls.size, "one initial batch and one throttled refresh batch (no 429 fan-out)")
    }

    @Test
    fun aReadThatFailedForEveryCommunityIsReadAgainByTheRetry(): Unit = runBlocking {
        val none = Communities(emptyMap(), failing = setOf("gone", "private"))
        assertFailsWith<NetworkRequestException> { none.feed.posts(listOf("gone", "private"), session = signedIn) }
        assertFailsWith<NetworkRequestException> { none.feed.posts(listOf("gone", "private"), session = signedIn) }

        assertEquals(6, none.requests.size, "each failed read tried batch + fallback and forgot failures for the retry")
    }

    @Test
    fun aThrottleSayingWhenToComeBackCarriesItToTheReader(): Unit = runBlocking {
        val http = FakeReddit { asked ->
            if (asked.url.pathSegments[1] == "slow") page("", 429, mapOf("Retry-After" to listOf("30"))) else page("", 403)
        }
        val failure = assertFailsWith<NetworkRequestException> {
            RedditFollowingFeed(RedditClient(http)).posts(listOf("refused", "slow"), session = signedIn)
        }

        assertEquals(429, failure.code, "the failure that says when, not the first")
        assertNotNull(failure.retryAt)
    }

    @Test
    fun oneBadCommunityDoesNotEmptyTheFeedAndIsNotAskedAgainByTheNextSurface() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a"))), failing = setOf("private"))
        val first = reddit.feed.posts(listOf("private", "dartlang"), session = signedIn)
        val second = reddit.feed.posts(listOf("private", "dartlang"), session = signedIn)

        assertEquals(listOf("a"), first.map { it.id })
        assertEquals(listOf("a"), second.map { it.id })
        assertEquals(3, reddit.requests.size, "batch failed then fell back to one try each; both failure and success remembered")
    }

    @Test
    fun nothingToShowIsARealAnswerNotAReasonToKeepTheOldPosts() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a")), "quiet" to emptyList()))

        assertEquals(listOf("a"), reddit.feed.posts(listOf("dartlang"), session = signedIn).map { it.id })
        assertTrue(reddit.feed.posts(listOf("quiet"), session = signedIn).isEmpty())
        assertTrue(reddit.feed.posts(emptyList(), session = signedIn).isEmpty())
    }

    @Test
    fun newestFirstPinnedDroppedTrimmedToWhatTheSurfaceShows() = runBlocking {
        val reddit = Communities(
            mapOf(
                "dartlang" to listOf(
                    post("dartlang", "pinned", at = 1_769_007_200, stickied = true),
                    post("dartlang", "old", at = 1_769_000_000),
                    post("dartlang", "new", at = 1_769_007_200),
                    post("dartlang", "spare", at = 1_769_000_000),
                ),
            ),
        )

        assertEquals(listOf("new", "old"), reddit.feed.posts(listOf("dartlang"), limit = 2, session = signedIn).map { it.id }, "the pin is gone and the fourth trimmed")
    }

    @Test
    fun anotherSessionThrowsAwayWhatWasCachedForTheOldOne() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a"))))
        reddit.feed.posts(listOf("dartlang"), session = signedIn)
        reddit.feed.posts(listOf("dartlang"), session = RedditSession(userToken = "another"))

        assertEquals(2, reddit.requests.size, "the cached listing answered a different Reddit")

        reddit.feed.posts(listOf("dartlang"), session = RedditSession(userToken = "another", preferPublic = true))
        assertTrue(reddit.requests.size > 2, "asking for the account-free route throws it away too")
    }

    @Test
    fun theSortAndItsWindowAreWhatTheFeedAsksFor() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "a"))))
        reddit.feed.posts(listOf("dartlang"), sort = RedditSort.NEW, session = signedIn)
        reddit.feed.posts(listOf("dartlang"), sort = RedditSort.TOP, timeFilter = RedditTimeFilter.WEEK, session = signedIn)

        assertEquals(listOf("dartlang/new", "dartlang/top"), reddit.requests)
        assertEquals("week", reddit.http.urls.last().queryParameter("t"))
    }

    @Test
    fun hidingNsfwFiltersTheMergedFeed() = runBlocking {
        val reddit = Communities(mapOf("dartlang" to listOf(post("dartlang", "safe"), post("dartlang", "adult", over18 = true))))

        assertEquals(listOf("safe"), reddit.feed.posts(listOf("dartlang"), hideNsfw = true, session = signedIn).map { it.id })
    }

    @Test
    fun undatedPostsAmongDatedOnesAreOrderedByScoreAndNeverThrow() {
        val posts = (0 until 200).map { i ->
            RedditPost(
                id = "p$i",
                title = "t",
                subreddit = "x",
                permalink = "/r/x/comments/p$i/",
                score = (i * 7919) % 97,
                createdAt = if (i % 3 == 0) null else Instant.ofEpochSecond(1_769_000_000L + (i * 104_729L) % 5_000),
            )
        }

        val sorted = newestFirst(posts)
        assertEquals(posts.toSet(), sorted.toSet())
        val dated = sorted.filter { it.createdAt != null }
        assertEquals(dated.sortedByDescending { it.createdAt }.map { it.createdAt }, newestFirst(dated).map { it.createdAt })
    }

    private val two = listOf("https://i.redd.it/1.jpg", "https://i.redd.it/2.jpg")

    /** A loader whose answers per permalink are scripted call by call, counting what it was asked. */
    private class Scripted(val script: Map<String, List<List<String>>>) {
        val asked = HashMap<String, Int>()
        var now = 1_000_000L
        val loader = RedditGalleryLoader(fetch = { permalink ->
            val n = synchronized(asked) { asked.merge(permalink, 1, Int::plus)!! }
            val answers = script[permalink] ?: listOf(emptyList())
            answers[(n - 1).coerceAtMost(answers.size - 1)]
        }, clock = { now })
    }

    @Test
    fun aGalleryAnswerIsFetchedOnceAndReused() = runBlocking {
        val scripted = Scripted(mapOf("/p/a" to listOf(two)))
        scripted.loader.images("/p/a")
        scripted.loader.images("/p/a")

        assertEquals(1, scripted.asked["/p/a"])
        assertEquals(two, scripted.loader.known("/p/a"))
    }

    @Test
    fun anEmptyAnswerIsAskedAgainAndCanRecoverButNotForever() = runBlocking {
        val recovering = Scripted(mapOf("/p/a" to listOf(emptyList(), two)))
        assertTrue(recovering.loader.images("/p/a").isEmpty())
        assertTrue(recovering.loader.images("/p/a").isEmpty(), "not asked again on the next draw of the card")
        assertEquals(1, recovering.asked["/p/a"])
        recovering.now += RedditGalleryLoader.EMPTY_RETRY_AFTER_MILLIS
        assertEquals(two, recovering.loader.images("/p/a"))
        assertEquals(2, recovering.asked["/p/a"])

        val plain = Scripted(mapOf("/p/plain" to listOf(emptyList())))
        repeat(10) {
            plain.loader.images("/p/plain")
            plain.now += RedditGalleryLoader.EMPTY_RETRY_AFTER_MILLIS
        }
        assertEquals(RedditGalleryLoader.EMPTY_RETRIES, plain.asked["/p/plain"], "more than once, far fewer than every scroll-past")
    }

    @Test
    fun whatTheLoaderHoldsIsBoundedOldestFirstOut() = runBlocking {
        val scripted = Scripted((0 until 300).associate { "/p/$it" to listOf(two) })
        (0 until 300).forEach { scripted.loader.images("/p/$it") }

        assertTrue(scripted.loader.size <= RedditGalleryLoader.CACHE_CAP)
        assertNotNull(scripted.loader.known("/p/299"))
        assertNull(scripted.loader.known("/p/0"))
    }

    @Test
    fun aFetchThatThrowsDoesNotPinItsFailureForeverHoweverFastItFails() = runBlocking {
        // A fetch that fails at once can be done before its caller awaits it; the next ask must still be a new one.
        repeat(50) {
            val asked = AtomicInteger()
            val loader = RedditGalleryLoader(fetch = { if (asked.incrementAndGet() == 1) throw IllegalStateException("boom") else two })

            assertFailsWith<IllegalStateException> { loader.images("/p/a") }
            assertEquals(two, loader.images("/p/a"))
        }
    }

    @Test
    fun twoCardsAskingAtOnceShareOneRequest() = runBlocking {
        val gate = CompletableDeferred<List<String>>()
        val fetches = AtomicInteger()
        val loader = RedditGalleryLoader(fetch = { fetches.incrementAndGet(); gate.await() })
        val both = List(2) { async { loader.images("/p/a") } }
        gate.complete(two)

        val answers = both.awaitAll()
        assertEquals(listOf(two, two), answers)
        assertSame(answers[0], answers[1])
        assertEquals(1, fetches.get())
    }

    @Test
    fun multiSubredditBatchingChunksLargeListsAndCachesPerCommunity() = runBlocking {
        assertEquals(128, RedditListingCache.MAX_ENTRIES)
        val subs = (1..25).map { "sub$it" }
        val reddit = Communities(subs.associateWith { listOf(post(it, "p_$it")) })
        val first = reddit.feed.posts(subs, session = signedIn)

        assertEquals(25, first.size)
        assertEquals(2, reddit.requests.size, "25 communities batched into 20 + 5")
        assertEquals(listOf(20, 5), reddit.requests.map { it.substringBefore('/').split('+').size }.sortedDescending())

        // Reading a subset hits the per-community cache with zero additional requests.
        val subset = reddit.feed.posts(listOf("sub1", "sub25"), session = signedIn)
        assertEquals(setOf("p_sub1", "p_sub25"), subset.mapTo(HashSet()) { it.id })
        assertEquals(2, reddit.requests.size)

        // Very long names are split to stay within MAX_MULTI_LENGTH.
        val longKeys = (1..15).map { RedditListingKey("long_subreddit_${it.toString().padStart(2, '0')}", RedditSort.HOT, null) }
        val chunks = RedditFollowingFeed.chunkSubreddits(longKeys)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { chunk -> chunk.joinToString("+") { it.subreddit }.length <= RedditFollowingFeed.MAX_MULTI_LENGTH })
    }

    @Test
    fun multiSubredditBatchFallsBackOn400And403And404ButNeverFansOutOn429() = runBlocking {
        for (status in listOf(400, 403, 404)) {
            val fake = FakeReddit { asked ->
                val path = asked.url.pathSegments[1]
                when {
                    '+' in path || path == "bad" -> page("", status)
                    else -> page(listingBody(children = post("good", "ok")))
                }
            }
            val read = RedditFollowingFeed(RedditClient(fake)).read(listOf("good", "bad"), session = signedIn)
            assertEquals(listOf("ok"), read.posts.map { it.id }, "HTTP $status fallback")
            assertEquals(setOf("bad"), read.failures.keys, "HTTP $status failure reported")
            assertEquals(3, fake.urls.size, "1 failed batch + 2 individual fallbacks for HTTP $status")
        }

        val limited = FakeReddit { page("", 429, mapOf("Retry-After" to listOf("60"))) }
        assertFailsWith<NetworkRequestException> {
            RedditFollowingFeed(RedditClient(limited)).read(listOf("sub1", "sub2", "sub3"), session = signedIn)
        }
        assertEquals(1, limited.urls.size, "429 on multi-sub batch must not fan out into individual requests")
    }

    @Test
    fun anonymousFollowingUsesWwwDirectlyInsteadOfDeadMultiRoutes() = runBlocking {
        val fake = FakeReddit { asked ->
            when {
                asked.isWww -> page(WWW_LISTING.replace("dartlang", asked.url.queryParameter("name")!!))
                else -> page("", 429, mapOf("Retry-After" to listOf("60")))
            }
        }
        val read = RedditFollowingFeed(RedditClient(fake)).read(listOf("charts", "europe", "MapPorn"))

        assertEquals(3, read.posts.size)
        assertTrue(read.failures.isEmpty())
        assertTrue(fake.asked.all { it.isWww }, "anonymous Following must use working WWW instead of dead old.reddit/.json multi routes: ${fake.urls}")
    }

    @Test
    fun anonymousFollowingBatchesWhenMultiRouteIsPreferredAndFallsBackToWwwOn429() = runBlocking {
        var now = 1_700_000_000_000L
        var wwwBlocked = true
        var htmlLimited = false
        val fake = FakeReddit { asked ->
            when {
                asked.isWww && wwwBlocked -> page("", 403)
                asked.isWww -> page(WWW_LISTING.replace("dartlang", asked.url.queryParameter("name")!!))
                asked.url.host == "old.reddit.com" && !asked.url.encodedPath.endsWith(".json") ->
                    if (htmlLimited) page("", 429, mapOf("Retry-After" to listOf("60"))) else page(LISTING_HTML)
                else -> page("", 429, mapOf("Retry-After" to listOf("60")))
            }
        }
        val client = RedditClient(fake, clock = { now })
        val feed = RedditFollowingFeed(client)

        // First read sees WWW 403, so old.reddit HTML becomes the preferred route.
        assertEquals(listOf("abc123"), client.listing("seed").items.map { it.id })
        assertTrue(client.canMultiList(RedditSession.ANONYMOUS))
        assertFalse(client.hasFreshWww())

        // While WWW is cooling down and HTML is preferred, anonymous Following batches into one multi-sub request.
        val beforeBatch = fake.urls.size
        val batched = feed.read(listOf("dartlang", "flutterdev"))
        assertEquals(listOf("abc123"), batched.posts.map { it.id })
        assertEquals(1, fake.urls.drop(beforeBatch).size, "should batch when a multi-capable route is preferred")
        assertEquals("/r/dartlang+flutterdev/hot", fake.urls.last().encodedPath)

        // Once WWW cooldown expires, HTML is still lastGood so batching runs first; if HTML/JSON 429, it falls back to fresh WWW.
        now += PublicRoutes.COOLDOWN_MILLIS + 1
        wwwBlocked = false
        htmlLimited = true
        val beforeFallback = fake.urls.size
        val recovered = feed.read(listOf("charts", "europe"))
        assertEquals(setOf("charts", "europe"), recovered.posts.mapTo(HashSet()) { it.subreddit })
        assertTrue(recovered.failures.isEmpty())
        assertTrue(fake.asked.drop(beforeFallback).any { it.isWww }, "must fall back to fresh WWW when multi-sub route returns 429")
    }

    @Test
    fun multiSubredditFeedBudgetStaysUnderHomeTimeoutAndReturnsFastCommunities() = runBlocking {
        assertTrue(RedditFollowingFeed.FEED_BUDGET_MILLIS < 30_000L, "must finish under Home's 30 s plugin timeout")
        val fake = FakeReddit { asked ->
            if (asked.url.queryParameter("name") == "stalled") {
                delay(5_000)
                page(WWW_LISTING)
            } else {
                page(WWW_LISTING.replace("dartlang", asked.url.queryParameter("name")!!))
            }
        }
        val feed = RedditFollowingFeed(RedditClient(fake, readBudgetMillis = 5_000, timeoutMillis = 5_000), feedBudgetMillis = 350)
        val started = System.currentTimeMillis()
        val read = feed.read(listOf("fast", "stalled"))

        assertTrue(System.currentTimeMillis() - started < 2_000, "multi-subreddit read must honor its feed budget")
        assertEquals(listOf("fast"), read.posts.map { it.subreddit })
        assertEquals(setOf("stalled"), read.failures.keys)
    }
}
