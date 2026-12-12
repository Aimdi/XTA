package com.aimdi.xtanative.core.feed

import com.aimdi.xtanative.core.feed.Posts.ids
import com.aimdi.xtanative.core.feed.Posts.page
import com.aimdi.xtanative.core.feed.Posts.post
import com.aimdi.xtanative.core.feed.Posts.thread
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAnswerException
import com.aimdi.xtanative.core.x.XEndpointRefusedException
import com.aimdi.xtanative.core.x.XNoAccountException
import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.core.x.XRequestException
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.signing.SigningUnavailableException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** XTA's group feed rules (feed_search_fallback_test, unrelated_posts_test, feed_chunk_concurrency_test and the feed's page pass), for the native port. */
class GroupFeedTest {
    /** Stands in for X: a search answers by the first key its query contains, page by page. */
    private class Reads(
        var pages: Map<Pair<String, String?>, XTimelinePage> = emptyMap(),
        val failing: MutableMap<String, Throwable> = mutableMapOf(),
        val profiles: Map<String, XTimelinePage> = emptyMap(),
        /** Searches (by a key their query contains) that never answer. */
        val silent: MutableSet<String> = mutableSetOf(),
        /** Cursors whose page never comes. */
        val stuck: MutableSet<String> = mutableSetOf(),
    ) : FeedReads {
        val searches = ArrayList<Pair<String, String?>>()
        val profileReads = ArrayList<String>()
        val withReplies = ArrayList<Boolean>()
        val searchReplies = ArrayList<Boolean>()

        override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
            synchronized(searches) { searches += query to cursor; searchReplies += includeReplies }
            if (silent.any { query.contains(it) } || cursor in stuck) delay(Long.MAX_VALUE)
            failing.entries.firstOrNull { query.contains(it.key) }?.let { throw it.value }
            return pages.entries.firstOrNull { (key, _) -> query.contains(key.first) && key.second == cursor }?.value ?: page()
        }

        override suspend fun userPosts(userId: String, includeReplies: Boolean): XTimelinePage {
            synchronized(profileReads) {
                profileReads += userId
                withReplies += includeReplies
            }
            return profiles[userId] ?: page()
        }
    }

    /** A handle long enough that no two share a search. */
    private fun member(name: String, order: Long) = FeedMember(name, name.padEnd(250, '_'), order)

    private val a = member("a", 1)
    private val b = member("b", 2)

    @Test
    fun aSavedSearchIsSearchedInBracketsBesideTheAccountsAndHasNoProfileToFallBackOn() = runBlocking {
        val nasa = FeedMember("nasa", "nasa", followedAt = 1)
        val list = FeedMember.search("list:123", followedAt = 2)
        val plan = GroupFeedPlan("g", listOf(list, nasa))
        assertEquals(listOf("(from:nasa OR (list:123)) include:nativeretweets"), plan.chunks.map(plan::queryOf))

        val reads = Reads(failing = mutableMapOf("list:123" to XRequestException(500, "X failed")), profiles = mapOf("nasa" to page(thread(10, by = "nasa"))))
        val first = GroupFeed(plan, reads).first()
        assertEquals(listOf("10"), ids(first.threads))
        assertEquals(listOf("nasa"), reads.profileReads, "the saved search has no profile of its own")
        assertEquals(500, assertIs<XRequestException>(first.failures.single()).code, "without the saved search's posts the chunk is still failed")

        val onlySearch = Reads(failing = mutableMapOf("list:9" to XRequestException(403, "refused")))
        val failed = GroupFeed(GroupFeedPlan("g", listOf(FeedMember.search("list:9"))), onlySearch).first()
        assertIs<XRequestException>(failed.failures.single())
        assertTrue(onlySearch.profileReads.isEmpty())
    }

    @Test
    fun aFeedWithoutRepliesAsksItsSearchesToKeepNone() = runBlocking {
        val reads = Reads()
        GroupFeed(GroupFeedPlan("g", listOf(a), includeReplies = false), reads).first()
        GroupFeed(GroupFeedPlan("g", listOf(b)), reads).first()
        assertEquals(listOf(false, true), reads.searchReplies)
    }

    @Test
    fun postsByAccountsOutsideAChunkAreNoticedUnlessItHoldsASavedSearch() {
        val members = listOf(FeedMember("1", "nasa"), FeedMember("2", "esa"))
        assertFalse(UnrelatedPosts.found(listOf(thread(1, by = "1"), thread(2, by = "2")), members))
        assertTrue(UnrelatedPosts.found(listOf(thread(1, by = "1"), thread(2, by = "99")), members))
        assertFalse(UnrelatedPosts.found(listOf(thread(post(1, by = "1", screenName = "NASA_official"))), members), "a renamed member is still itself")
        assertFalse(UnrelatedPosts.found(listOf(thread(1, by = "99")), members + FeedMember.search("list:123")))
    }

    @Test
    fun theUnrelatedPostsNoticeStaysUntilTheNextFirstPage() = runBlocking {
        val reads = Reads(
            mapOf(
                ("from:a" to null) to page(thread(100, by = "a"), thread(90, by = "stranger"), next = "a2"),
                ("from:a" to "a2") to page(thread(80, by = "a"), next = null),
            ),
        )
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a)), reads)
        assertTrue(feed.first().unrelated)
        assertTrue(feed.more().unrelated, "later pages keep it up even when they are fine")
        reads.pages = mapOf(("from:a" to null) to page(thread(110, by = "a"), next = null))
        assertFalse(feed.first().unrelated)
    }

    @Test
    fun whatTheRulesHideTakesNoPlaceAndWhatTheyFoldSaysWhy() = runBlocking {
        val rules = FeedRules(mutedKeywords = listOf(MutedKeyword("spam"), MutedKeyword("spoilers", action = KeywordAction.FOLD)))
        val reads = Reads(mapOf(("from:a" to null) to page(thread(100, text = "spam"), thread(90, text = "spoilers"), thread(80, text = "ok"), next = null)))
        val first = GroupFeed(GroupFeedPlan("g", listOf(a), shaping = FeedShaping(rules = rules)), reads).first()
        assertEquals(listOf("90", "80"), ids(first.threads))
        assertEquals(mapOf("90" to "spoilers"), first.foldReasons)
    }

    @Test
    fun aPopularFeedOrdersEachLoadByLikesAndCapsAnAuthorPerLoad() = runBlocking {
        val reads = Reads(mapOf(("from:a" to null) to page(thread(100, likes = 1), thread(90, likes = 30), thread(80, likes = 20), next = null)))
        val plan = GroupFeedPlan("g", listOf(a), shaping = FeedShaping(sort = FeedSort.POPULAR, postCaps = mapOf("a" to 2)))
        assertEquals(listOf("90", "80"), ids(GroupFeed(plan, reads).first().threads))
    }

    @Test
    fun aRetryReadsOnlyTheChunksThatFailedAndTheProgressSaysSo() = runBlocking {
        val reads = Reads(
            mapOf(("from:a" to null) to page(thread(100, by = "a"), next = null), ("from:b" to null) to page(thread(95, by = "b"), next = null)),
            failing = mutableMapOf("from:b" to IOException("offline")),
        )
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads)
        val first = feed.first()
        assertEquals(listOf("100"), ids(first.threads))
        assertIs<IOException>(first.failures.single())
        assertEquals(FeedProgress(answered = 2, total = 2, failed = 1, loading = false), feed.progress.value)
        assertTrue(feed.progress.value.canRetry)

        reads.failing.clear()
        reads.searches.clear()
        val retried = feed.retryFailed()
        assertEquals(listOf("95"), ids(retried.threads))
        assertTrue(retried.failures.isEmpty())
        assertEquals(1, reads.searches.size)
        assertTrue("from:b" in reads.searches.single().first, "the chunk that answered is not asked again")
        assertFalse(feed.progress.value.canRetry)
    }

    @Test
    fun aChunkThatFailedBeforeTheAppClosedIsReadAgainOnRetry() = runBlocking {
        val reads = Reads(
            mapOf(("from:a" to null) to page(thread(100, by = "a"), next = null), ("from:b" to null) to page(thread(95, by = "b"), next = null)),
            failing = mutableMapOf("from:b" to IOException("offline")),
        )
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads)
        val shown = feed.first().threads
        val saved = SavedFeed.decode(SavedFeed.encode(SavedFeed(shown, feed.state(), savedAt = 5)))!!
        assertEquals(listOf(false, true), saved.state!!.chunks.map { it.failed })
        assertEquals(5L, saved.savedAt)

        reads.failing.clear()
        val again = GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads)
        assertTrue(again.restore(saved.state!!, ids(shown)))
        assertEquals(listOf("95"), ids(again.retryFailed().threads))
    }

    @Test
    fun profilesAreAskedForOnlyAfterATimeoutOrXsOwnFailure() {
        assertTrue(GroupFeed.fallsBack(SearchTimeoutException(20_000)), "a search that timed out is no lost connection")
        assertTrue(GroupFeed.fallsBack(InterruptedIOException("socket timed out")))
        assertTrue(GroupFeed.fallsBack(XRequestException(500, "X failed")))
        assertTrue(GroupFeed.fallsBack(XRequestException(503, "X failed")))
        assertTrue(GroupFeed.fallsBack(XAnswerException(29, "Timeout: Unspecified")))
        assertFalse(GroupFeed.fallsBack(XRateLimitedException()), "the profiles would only spend more of the limited accounts")
        assertFalse(GroupFeed.fallsBack(XAnswerException(88, "Rate limit exceeded")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(226, "Automated")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(326, "Locked")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(344, "Daily limit exceeded")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(353, "CSRF mismatch")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(32, "Could not authenticate you")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(89, "Invalid token")))
        assertFalse(GroupFeed.fallsBack(XAnswerException(215, "Bad authentication data")))
        assertFalse(GroupFeed.fallsBack(XRequestException(429, "limited")))
        assertFalse(GroupFeed.fallsBack(XRequestException(401, "refused")))
        assertFalse(GroupFeed.fallsBack(XRequestException(403, "refused")))
        assertFalse(GroupFeed.fallsBack(XEndpointRefusedException("SearchTimeline")))
        assertFalse(GroupFeed.fallsBack(IllegalStateException("parse")))
        assertFalse(GroupFeed.fallsBack(IOException("offline")))
        assertFalse(GroupFeed.fallsBack(XNoAccountException()))
        assertFalse(GroupFeed.fallsBack(SigningUnavailableException("no signer")))
    }

    @Test
    fun aRateLimitedOrRefusedSearchFailsItsChunkWithoutAskingAnyProfile() = runBlocking {
        listOf(XRateLimitedException(), XRequestException(403, "refused"), XEndpointRefusedException("SearchTimeline")).forEach { error ->
            val reads = Reads(failing = mutableMapOf("from:a" to error), profiles = mapOf("a" to page(thread(50, by = "a"))))
            val feed = GroupFeed(GroupFeedPlan("g", listOf(a)), reads)
            val first = feed.first()
            assertTrue(first.threads.isEmpty())
            assertSame(error, first.failures.single())
            assertTrue(reads.profileReads.isEmpty(), "no profile is asked after $error")
            assertTrue(feed.progress.value.canRetry)
        }
    }

    @Test
    fun aFallbackAsksAtMostFiveProfilesAndAChunkWithMembersLeftOutStaysFailed() = runBlocking {
        val members = (1..8).map { FeedMember("m$it", "m$it", it.toLong()) }
        val profiles = members.associate { it.id to page(thread(10L + it.followedAt, by = it.id)) }
        val reads = Reads(failing = mutableMapOf("from:m1" to XRequestException(500, "X failed")), profiles = profiles)
        val feed = GroupFeed(GroupFeedPlan("g", members), reads)
        val first = feed.first()
        assertEquals(GroupFeed.FALLBACK_MEMBERS, reads.profileReads.size)
        assertEquals(GroupFeed.FALLBACK_MEMBERS, first.threads.size, "what the profiles brought is shown")
        assertEquals(500, assertIs<XRequestException>(first.failures.single()).code)
        assertTrue(feed.progress.value.canRetry, "the members left out are the retry's")

        reads.failing.clear()
        reads.searches.clear()
        reads.pages = mapOf(("from:m1" to null) to page(thread(30, by = "m8"), thread(15, by = "m5"), next = "n2"))
        val retried = feed.retryFailed()
        assertEquals(listOf(null as String?), reads.searches.map { it.second }, "the retry reads the search from where it stood")
        assertEquals(listOf("30"), ids(retried.threads), "a post the fallback already showed is not shown again")
        assertFalse(feed.progress.value.canRetry)
    }

    @Test
    fun aFallbackWhoseProfilesDidNotAllAnswerInTimeStaysFailed() = runBlocking {
        val slow = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage = throw XRequestException(500, "X failed")

            override suspend fun userPosts(userId: String, includeReplies: Boolean): XTimelinePage {
                if (userId == "b") delay(Long.MAX_VALUE)
                return page(thread(10, by = userId))
            }
        }
        val small = listOf(FeedMember("a", "a", 1), FeedMember("b", "b", 2))
        val feed = GroupFeed(GroupFeedPlan("g", small), slow, fallbackMillis = 100)
        val first = feed.first()
        assertEquals(listOf("10"), ids(first.threads))
        assertIs<XRequestException>(first.failures.single())
        assertTrue(feed.state().chunks.single().failed, "kept as failed for the next launch too")
    }

    @Test
    fun whenNothingCouldBeReadARateLimitIsShownFirstThenARefusal() {
        val refused = XRequestException(403, "refused")
        val limited = XRateLimitedException()
        val other = IllegalStateException("other")
        assertSame(limited, FeedErrors.toShow(listOf(refused, limited, other)))
        assertSame(refused, FeedErrors.toShow(listOf(other, refused)))
        assertSame(other, FeedErrors.toShow(listOf(other)))
        assertNull(FeedErrors.toShow(emptyList()))
    }

    @Test
    fun eachUsableAccountAddsAboutTwoSearchesBetweenThreeAndSix() {
        assertEquals(listOf(3, 3, 4, 4, 4), listOf(0, 1, 2, 3, 12).map(ChunkConcurrency::forAccounts))
        val accounts = listOf("a", "b", "c", "d").map { XAccount(it, it, emptyMap()) }
        assertEquals(2, ChunkConcurrency.usableAccounts(accounts, setOf("d"), broken = { it.id == "c" }))
        assertEquals(2, ChunkConcurrency.usableAccounts(accounts.take(3), setOf("a", "b", "c"), broken = { it.id == "c" }), "with every account off, all working ones count")
        assertEquals(1, ChunkConcurrency.usableAccounts(accounts.take(3), emptySet(), searchLimited = { it.id != "a" }))
        assertEquals(0, ChunkConcurrency.usableAccounts(emptyList(), emptySet()))
    }

    @Test
    fun aPlanReadsItsMembersOldestFirstAndKeepsAPositionOnlyInTimeOrder() {
        val plan = GroupFeedPlan("g", listOf(member("late", 9), member("early", 1)))
        assertEquals(listOf("early", "late"), plan.chunks.map { it.single().id })
        assertTrue(plan.tracksReadPosition(readingPosition = true))
        assertFalse(plan.copy(shaping = FeedShaping(sort = FeedSort.POPULAR)).tracksReadPosition(readingPosition = true))
        assertTrue(plan.copy(catchUp = true).tracksReadPosition(readingPosition = false))
    }

    // ---- feed_search_fallback_test: the search's time and the fallback on every page ----

    @Test
    fun aSearchThatGivesNoAnswerInItsTimeFallsBackToTheProfilesWithTheFeedsReplies() = runBlocking {
        val reads = Reads(silent = mutableSetOf("from:a"), profiles = mapOf("a" to page(thread(50, by = "a"))))
        val first = GroupFeed(GroupFeedPlan("g", listOf(a), includeReplies = true), reads, searchMillis = 50).first()
        assertEquals(listOf("50"), ids(first.threads))
        assertTrue(first.failures.isEmpty())
        assertEquals(listOf(true), reads.withReplies, "the profiles are asked with their replies when the feed shows replies")

        val without = Reads(silent = mutableSetOf("from:a"))
        val failed = GroupFeed(GroupFeedPlan("g", listOf(a), includeReplies = false), without, searchMillis = 50).first()
        assertIs<SearchTimeoutException>(failed.failures.single(), "with nothing from the profiles, the search's failure is kept")
        assertEquals(listOf(false), without.withReplies)
    }

    @Test
    fun theProfilesFallbackDropsRepostsTheFeedLeavesOutAndSkipsSavedSearches() = runBlocking {
        val repost = thread(post(60, by = "a", repostOf = post(5, by = "z")))
        val reads = Reads(
            failing = mutableMapOf("from:a" to XRequestException(503, "X failed")),
            profiles = mapOf("a" to page(thread(70, by = "a"), repost)),
        )
        val members = listOf(a, FeedMember.search("list:1", followedAt = 3))
        val first = GroupFeed(GroupFeedPlan("g", members, includeReposts = false), reads).first()
        assertEquals(listOf("70"), ids(first.threads), "-filter:retweets holds for the profiles too")
        assertEquals(listOf("a"), reads.profileReads, "a saved search has no profile")
    }

    @Test
    fun theProfilesFallbackAsksTwoAtATimeAndKeepsWhatAnsweredInItsTime() = runBlocking {
        var inFlight = 0
        var peak = 0
        val members = (1..6).map { FeedMember("m$it", "m$it", it.toLong()) }
        val slow = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage = throw XRequestException(500, "X failed")

            override suspend fun userPosts(userId: String, includeReplies: Boolean): XTimelinePage {
                synchronized(this) { inFlight++; peak = maxOf(peak, inFlight) }
                try {
                    if (userId == "m1") return page(thread(10, by = "m1"))
                    delay(if (userId == "m2") 20 else Long.MAX_VALUE)
                    return page(thread(20, by = userId))
                } finally {
                    synchronized(this) { inFlight-- }
                }
            }
        }
        val first = GroupFeed(GroupFeedPlan("g", members), slow, fallbackMillis = 300).first()
        assertEquals(GroupFeed.FALLBACK_CONCURRENCY, peak)
        assertEquals(setOf("10", "20"), ids(first.threads).toSet(), "what answered before the budget ran out stays")
    }

    @Test
    fun anEmptyStoredCursorIsAFreshSearch() {
        val text = """{"v":1,"threads":[],"chunks":[{"query":"from:a","cursor":"","exhausted":false},{"query":"from:b","cursor":"c2","exhausted":false}]}"""
        assertEquals(listOf(null, "c2"), SavedFeed.decode(text)!!.state!!.chunks.map { it.cursor })
    }

    @Test
    fun aLaterPageWhoseSearchFailsShowsWhatTheProfilesBringAndStaysToBeReadAgain() = runBlocking {
        val reads = Reads(
            mapOf(
                ("from:a" to null) to page(thread(100, by = "a"), thread(90, by = "a"), next = "a2"),
                ("from:a" to "a2") to page(thread(60, by = "a"), next = null),
            ),
            profiles = mapOf("a" to page(thread(100, by = "a"), thread(70, by = "a"))),
        )
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a)), reads)
        assertEquals(listOf("100", "90"), ids(feed.first().threads))
        val failure = XAnswerException(29, "Timeout: Unspecified")
        reads.failing["from:a"] = failure
        val more = feed.more()
        assertEquals(listOf("70"), ids(more.threads), "what is already shown is not shown again")
        assertSame(failure, more.failures.single(), "a profile's newest posts are not the page the cursor asked for")
        assertFalse(more.hasMore)

        reads.failing.clear()
        val again = feed.moreAfterFailure()
        assertEquals(listOf("60"), ids(again.threads))
        assertEquals("a2", reads.searches.last().second, "the search reads on from where it failed")
        assertTrue(again.failures.isEmpty())
    }

    @Test
    fun aGroupOfManyMembersReadsOnPastAChunkXKeepsFailing() = runBlocking<Unit> {
        val members = (1..6).map { member("m$it", it.toLong()) }
        val pages = members.withIndex().flatMap { (index, member) ->
            val top = 1000L - index
            listOf(
                ("from:${member.screenName}" to null) to page(thread(top, by = member.id), next = "${member.id}-2"),
                ("from:${member.screenName}" to "${member.id}-2") to page(thread(top - 100, by = member.id), next = "${member.id}-3"),
                ("from:${member.screenName}" to "${member.id}-3") to page(thread(top - 200, by = member.id), next = null),
            )
        }.toMap()
        val reads = Reads(pages)
        val feed = GroupFeed(GroupFeedPlan("g", members), reads, concurrency = 3)
        assertEquals(6, feed.chunkCount)
        val seen = ArrayList(ids(feed.first().threads))
        reads.failing["from:${members[2].screenName}"] = XRequestException(404, "X refused this search")

        var page = feed.more()
        seen += ids(page.threads)
        var loads = 1
        while (page.hasMore && loads++ < 10) {
            page = if (page.threads.isEmpty() && page.failures.isNotEmpty()) feed.moreAfterFailure() else feed.more()
            seen += ids(page.threads)
        }
        val later = members.indices.filter { it != 2 }.flatMap { listOf(900L - it, 800L - it) }
        val expected = (members.indices.map { 1000L - it } + later).sortedDescending().map(Long::toString)
        assertEquals(expected, seen, "the five chunks that answer are read to their end, in time order")
        assertIs<XRequestException>(page.failures.single(), "and the end says which chunk it lacks")
    }

    // ---- the first page over the kept one (_feed.dart's stored chunk rows and gap fill) ----

    private fun keep(feed: GroupFeed, threads: List<XThread>) = runBlocking {
        SavedFeed.decode(SavedFeed.encode(SavedFeed(threads, feed.state(), savedAt = 1, key = feed.plan.readKey)))!!
    }

    @Test
    fun aFeedOpenedAgainReadsWhatWasWrittenSinceDownToTheKeptPostsAndShowsThemUnderIt() = runBlocking {
        val plan = GroupFeedPlan("g", listOf(a))
        val reads = Reads(mapOf(("from:a" to null) to page(thread(100, by = "a"), thread(90, by = "a"), next = "a2")))
        val before = GroupFeed(plan, reads)
        val saved = keep(before, before.first().threads)

        reads.pages = mapOf(
            ("from:a" to null) to page(thread(130, by = "a"), thread(120, by = "a"), next = "n2"),
            ("from:a" to "n2") to page(thread(110, by = "a"), thread(100, by = "a"), next = "n3"),
            ("from:a" to "a2") to page(thread(80, by = "a"), next = null),
        )
        reads.searches.clear()
        val feed = GroupFeed(plan, reads)
        val first = feed.reopen(saved)!!
        assertEquals(listOf("130", "120", "110", "100", "90"), ids(first.threads))
        assertFalse(first.gap)
        assertEquals(listOf(null, "n2"), reads.searches.map { it.second }, "paged down until the fresh posts met the kept ones")
        assertEquals(listOf("80"), ids(feed.more().threads), "loading more reads on below the kept posts")

        val lastSeen = ReadPosition("100", null)
        val reaches = FirstPageAction.reaches(first.threads, lastSeen, first.hasMore, first.gap)
        assertEquals(FirstPageAction.RestoreToBoundary(3), FirstPageAction.of(first.threads, lastSeen, false, null, true, reaches))
    }

    @Test
    fun aHoleLeftAfterTheLastExtraPageIsSaidAndMarksNothingRead() = runBlocking {
        val plan = GroupFeedPlan("g", listOf(a))
        val reads = Reads(mapOf(("from:a" to null) to page(thread(100, by = "a"), next = "a2")))
        val before = GroupFeed(plan, reads)
        val saved = keep(before, before.first().threads)
        reads.pages = mapOf(
            ("from:a" to null) to page(thread(200, by = "a"), next = "p2"),
            ("from:a" to "p2") to page(thread(190, by = "a"), next = "p3"),
            ("from:a" to "p3") to page(thread(180, by = "a"), next = "p4"),
            ("from:a" to "p4") to page(thread(170, by = "a"), next = "p5"),
            ("from:a" to "p5") to page(thread(160, by = "a"), next = "p6"),
        )
        val first = GroupFeed(plan, reads).reopen(saved)!!
        assertTrue(first.gap)
        assertEquals(listOf("200", "190", "180", "170", "160", "100"), ids(first.threads))
        val elsewhere = ReadPosition("50", Instant.EPOCH)
        assertFalse(FirstPageAction.reaches(first.threads, elsewhere, first.hasMore, first.gap))
        assertEquals(FirstPageAction.DoNothing, FirstPageAction.of(first.threads, elsewhere, true, null, true, reachesLastSeen = false))
    }

    /** X with ever more pages of one post for every search, newest first from [newest]; it counts the searches. */
    private class Endless(var newest: Long) : FeedReads {
        val searches = java.util.concurrent.atomic.AtomicInteger()

        override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
            searches.incrementAndGet()
            val page = cursor?.toInt() ?: 0
            val by = query.substringAfter("from:").take(1)
            return page(thread(newest - page * 100 - (by[0] - 'a'), by = by), next = "${page + 1}")
        }

        override suspend fun userPosts(userId: String, includeReplies: Boolean) = page()
    }

    private suspend fun searchesToReopenAfterALongAbsence(chunks: Int): Pair<Int, FeedPage> {
        val plan = GroupFeedPlan("g", ('a' until 'a' + chunks).mapIndexed { index, name -> member(name.toString(), index.toLong()) })
        assertEquals(chunks, plan.chunks.size)
        val reads = Endless(newest = 1_000)
        val before = GroupFeed(plan, reads)
        val saved = keep(before, before.first().threads)
        assertEquals(chunks, reads.searches.get(), "a first page is one search a chunk")
        reads.newest = 100_000
        reads.searches.set(0)
        val first = GroupFeed(plan, reads).reopen(saved)!!
        return reads.searches.get() to first
    }

    @Test
    fun aFeedOfManyChunksOpenedAfterALongAbsenceDoesNotSpendAnAccountsSearchesOnItsHole() = runBlocking {
        val (few, bridged) = searchesToReopenAfterALongAbsence(chunks = 2)
        assertEquals(2 * (1 + GapFill.MAX_FILLS), few, "a small feed reads its five pages a chunk, as before")
        assertTrue(bridged.gap)

        val (many, first) = searchesToReopenAfterALongAbsence(chunks = 8)
        assertEquals(16, many, "eight chunks read two pages each, where five each were forty of the fifty searches an account has")
        assertTrue(many <= GapFill.MAX_SEARCHES)
        assertTrue(first.gap, "the hole left is said")
        assertTrue(first.threads.isNotEmpty())

        val (most, _) = searchesToReopenAfterALongAbsence(chunks = 26)
        assertEquals(26, most, "never less than the newest page of each chunk")
    }

    @Test
    fun aKeptFeedOfOtherSearchesOrRulesIsNotReadOnFrom() = runBlocking {
        val plan = GroupFeedPlan("g", listOf(a))
        val reads = Reads(mapOf(("from:a" to null) to page(thread(100, by = "a"), next = "a2")))
        val before = GroupFeed(plan, reads)
        val saved = keep(before, before.first().threads)
        assertNull(GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads).reopen(saved))
        assertNull(GroupFeed(plan.copy(shaping = FeedShaping(sort = FeedSort.POPULAR)), reads).reopen(saved))
        assertNull(GroupFeed(plan, reads).reopen(saved.copy(state = null)))
        assertNull(GroupFeed(plan, reads).reopen(saved.copy(key = null)), "a feed kept before its key was written is read from the top")
    }

    @Test
    fun aChunkThatFailedToReadWhatWasWrittenSinceReadsItOnRetry() = runBlocking {
        val plan = GroupFeedPlan("g", listOf(a, b))
        val reads = Reads(
            mapOf(("from:a" to null) to page(thread(100, by = "a"), next = null), ("from:b" to null) to page(thread(95, by = "b"), next = null)),
        )
        val before = GroupFeed(plan, reads)
        val saved = keep(before, before.first().threads)
        reads.pages = mapOf(("from:a" to null) to page(thread(120, by = "a"), thread(100, by = "a"), next = null), ("from:b" to null) to page(thread(110, by = "b"), thread(95, by = "b"), next = null))
        reads.failing["from:b"] = IOException("offline")
        val feed = GroupFeed(plan, reads)
        val first = feed.reopen(saved)!!
        assertEquals(listOf("120", "100", "95"), ids(first.threads))
        assertIs<IOException>(first.failures.single())
        assertTrue(feed.progress.value.canRetry)

        reads.failing.clear()
        assertEquals(listOf("110"), ids(feed.retryFailed().threads))
        assertFalse(feed.progress.value.canRetry)
    }

    @Test
    fun keptPostsAreReadAgainUnderTodaysRulesButKeepTheirOrderAndCaps() {
        val kept = listOf(thread(100, text = "spoilers"), thread(90), thread(80), thread(70), thread(60, text = "hidden"))
        val rules = FeedRules(mutedKeywords = listOf(MutedKeyword("spoilers", action = KeywordAction.FOLD), MutedKeyword("hidden")))
        val again = FeedShaping(rules = rules, postCaps = mapOf("a" to 1), zen = true).again(kept, Instant.EPOCH)
        assertEquals(listOf("100", "90", "80", "70"), ids(again.threads), "each load's caps were applied when it was read")
        assertEquals(mapOf("100" to "spoilers"), again.foldReasons)
    }

    // ---- first loads, plan changes, interrupted loads ----

    @Test
    fun aFirstLoadShowsEachChunkAsItAnswers() = runBlocking {
        val reads = Reads(
            mapOf(("from:a" to null) to page(thread(100, by = "a"), thread(90, by = "a"), next = "a2"), ("from:b" to null) to page(thread(95, by = "b"), next = "b2")),
            silent = mutableSetOf("from:b"),
        )
        val previews = ArrayList<List<String>>()
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads)
        val job = launch { feed.first { previews += ids(it.threads) } }
        delay(200)
        job.cancelAndJoin()
        assertEquals(listOf(listOf("100", "90")), previews, "a's posts show before b answers")
    }

    @Test
    fun aPlanThatReadsTheSameIsTakenWithoutReadingAgain() {
        val plan = GroupFeedPlan("g", listOf(a))
        val feed = GroupFeed(plan, Reads())
        val zen = plan.copy(shaping = plan.shaping.copy(zen = true, postCaps = mapOf("a" to 2)), catchUp = true)
        assertTrue(feed.replan(zen))
        assertSame(zen, feed.plan)
        assertFalse(feed.replan(plan.copy(includeReplies = false)), "other searches are another feed")
        assertFalse(feed.replan(plan.copy(shaping = FeedShaping(sort = FeedSort.POPULAR))))
        assertFalse(feed.replan(plan.copy(shaping = FeedShaping(rules = FeedRules(minLikes = 10)))))
        assertSame(zen, feed.plan)
    }

    @Test
    fun aLoadStoppedHalfwayLosesNothingItTook() = runBlocking {
        val reads = Reads(
            mapOf(
                ("from:a" to null) to page(thread(100, by = "a"), next = "a2"),
                ("from:a" to "a2") to page(thread(90, by = "a"), next = "a3"),
                ("from:a" to "a3") to page(thread(80, by = "a"), next = null),
                ("from:b" to null) to page(thread(95, by = "b"), next = null),
            ),
            stuck = mutableSetOf("a3"),
        )
        val feed = GroupFeed(GroupFeedPlan("g", listOf(a, b)), reads)
        assertEquals(listOf("100"), ids(feed.first().threads))
        val job = launch { feed.more() }
        delay(200)
        job.cancelAndJoin()
        reads.stuck.clear()
        assertEquals(listOf("95", "90", "80"), ids(feed.more().threads))
    }
}
