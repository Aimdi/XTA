package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

class BlueskyFollowingTest {
    private var now = 1_700_000_000_000L
    private var appView: String? = null

    /** Each account answers with one post named after it, unless [failing] says it is down. */
    private val failing = mutableSetOf<String>()
    private val written = mutableMapOf<String, String>()

    private val http = FakeAppView { url -> answer(url) }
    private val client = BlueskyClient(http, clock = { now }) { appView }

    /** Accounts the AppView refuses with a 429, and the headers it sends with it. */
    private val limited = mutableSetOf<String>()
    private var limitHeaders = mapOf<String, List<String>>()

    private fun answer(url: HttpUrl): XResponse {
        val actor = url.queryParameter("actor")!!
        if (actor in limited) return XResponse(429, "", limitHeaders)
        if (actor in failing) return XResponse(503, "")
        val id = actor.substringBefore('.')
        val time = written[actor] ?: "2026-08-01T10:00:00Z"
        return ok("""{"feed":[{"post":{"uri":"at://did:plc:$id/app.bsky.feed.post/$id","author":{"did":"did:plc:$id","handle":"$actor"},"record":{"text":"$id","createdAt":"$time"}}}]}""")
    }

    private fun following(filter: String? = null) = BlueskyFollowing(client, filter, clock = { now })

    private val asked get() = http.asked.map { it.queryParameter("actor")!! }

    @Test
    fun eachAccountsPageIsReadAndMergedNewestFirst() = runBlocking {
        written["alice.test"] = "2026-08-01T09:00:00Z"
        written["bob.test"] = "2026-08-01T11:00:00Z"
        val result = following().read(listOf("alice.test", "bob.test", "alice.test"))
        assertEquals(listOf("bob", "alice"), result.posts.map { it.text })
        assertNull(result.error)
        assertEquals(listOf("alice.test", "bob.test"), asked, "each account once")
        val url = http.asked.first()
        assertEquals(mapOf("actor" to "alice.test", "limit" to "40"), url.queryParameterNames.associateWith { url.queryParameter(it) })
    }

    @Test
    fun aFeedThatHidesRepliesAsksForPostsWithoutReplies() = runBlocking {
        following(Bluesky.AUTHOR_FEED_NO_REPLIES).read(listOf("alice.test"))
        assertEquals("posts_no_replies", http.asked.single().queryParameter("filter"))
    }

    @Test
    fun theSamePostFromTwoAccountsIsOneRow() = runBlocking {
        val shared = """{"post":{"uri":"at://did:plc:alice/app.bsky.feed.post/shared","author":{"did":"did:plc:alice","handle":"alice.test"},"record":{"text":"shared","createdAt":"2026-08-01T10:00:00Z"}}"""
        val http = FakeAppView { url ->
            if (url.queryParameter("actor") == "alice.test") ok("""{"feed":[$shared}]}""")
            else ok("""{"feed":[$shared,"reason":{"${'$'}type":"app.bsky.feed.defs#reasonRepost","by":{"handle":"bob.test"},"indexedAt":"2026-08-02T10:00:00Z"}}]}""")
        }
        val rows = BlueskyFollowing(BlueskyClient(http)).read(listOf("alice.test", "bob.test")).posts
        assertEquals(1, rows.size)
        assertEquals(false, rows.single().isRepost, "the followed original wins over a repost of it")
    }

    @Test
    fun aReadWithinTenMinutesReusesThePagesUnlessForced() = runBlocking {
        val feed = following()
        feed.read(listOf("alice.test"))
        feed.read(listOf("alice.test"))
        assertEquals(1, http.asked.size)
        assertEquals(0, feed.pending(listOf("alice.test")))
        feed.read(listOf("alice.test"), force = true)
        assertEquals(2, http.asked.size, "pull-to-refresh asks again")
        now += 10 * 60 * 1000L + 1
        assertEquals(1, feed.pending(listOf("alice.test")))
        feed.read(listOf("alice.test"))
        assertEquals(3, http.asked.size, "past ten minutes the page is read again")
    }

    @Test
    fun aFailedAccountKeepsItsLastPageAndIsAskedAgain() = runBlocking {
        val feed = following()
        feed.read(listOf("alice.test", "bob.test"))
        failing += "bob.test"
        written["alice.test"] = "2026-08-02T10:00:00Z"
        val partial = feed.read(listOf("alice.test", "bob.test"), force = true)
        assertEquals(listOf("alice", "bob"), partial.posts.map { it.text }, "bob's last page stays")
        val error = assertIs<NetworkRequestException>(partial.error)
        assertEquals(503, error.code)
        assertEquals(1, feed.pending(listOf("alice.test", "bob.test")))

        assertEquals(1, partial.failed)

        failing.clear()
        val recovered = feed.read(listOf("alice.test", "bob.test"))
        assertNull(recovered.error)
        assertEquals(0, recovered.failed)
        assertEquals(listOf("bob.test"), asked.drop(4), "only the failed account is asked again; alice's page is fresh")
        assertEquals(0, feed.pending(listOf("alice.test", "bob.test")))
    }

    @Test
    fun nothingReadAndAFailureSaysSo() {
        failing += "alice.test"
        val feed = following()
        val result = runBlocking { feed.read(listOf("alice.test")) }
        assertTrue(result.posts.isEmpty())
        assertIs<NetworkRequestException>(result.error)
        assertFailsWith<NetworkRequestException> { runBlocking { feed.posts(listOf("alice.test")) } }
        assertTrue(runBlocking { following().posts(emptyList()) }.isEmpty())
    }

    @Test
    fun aBoundedReadProgressesPastTheFirstAccounts() = runBlocking {
        val cap = Bluesky.MAX_ACCOUNTS_PER_LOAD
        val actors = (0 until cap + 5).map { "actor$it.test" }
        val feed = following()
        assertEquals(cap, feed.read(actors).posts.size)
        assertEquals(actors.take(cap), asked)
        assertEquals(5, feed.pending(actors))
        feed.read(actors, force = true)
        assertEquals(actors.drop(cap), asked.drop(cap).take(5), "the accounts never asked come first")
        assertTrue(asked.toSet().containsAll(actors))
        assertEquals(0, feed.pending(actors))
    }

    @Test
    fun rotationCyclesThroughAllAccountsEvenWithinTheSameMillisecond() = runBlocking {
        val cap = Bluesky.MAX_ACCOUNTS_PER_LOAD
        val actors = (0 until cap + 5).map { "actor$it.test" }
        val feed = following()

        // First read loads cap (40) accounts; non-forced second read loads only the remaining 5 while reusing the 40 cached.
        assertEquals(cap, feed.read(actors).posts.size)
        assertEquals(cap, asked.size)
        val second = feed.read(actors, force = false)
        assertEquals(cap + 5, second.posts.size, "cached 40 + newly fetched 5")
        assertEquals(cap + 5, asked.size, "only the 5 uncached accounts are fetched")
        assertEquals(actors.drop(cap), asked.drop(cap))

        // Forced reads with frozen clock still rotate deterministically by fetch order across all accounts.
        val beforeThird = asked.size
        feed.read(actors, force = true)
        val thirdBatch = asked.drop(beforeThird)
        assertEquals(cap, thirdBatch.size)
        assertEquals(actors.take(cap), thirdBatch, "oldest-fetched 40 refresh first")

        val beforeFourth = asked.size
        feed.read(actors, force = true)
        val fourthBatch = asked.drop(beforeFourth)
        assertEquals(cap, fourthBatch.size)
        assertEquals(actors.drop(cap), fourthBatch.take(5), "remaining 5 rotate to the front on next forced read")
    }

    @Test
    fun aFailedBatchCannotStarveTheAccountsNeverAsked() = runBlocking {
        val actors = (0 until Bluesky.MAX_ACCOUNTS_PER_LOAD + 5).map { "actor$it.test" }
        failing += actors
        val feed = following()
        feed.read(actors)
        feed.read(actors)
        assertTrue(asked.toSet().containsAll(actors))
    }

    @Test
    fun anotherAppViewForgetsWhatTheFirstOneAnswered() = runBlocking {
        val feed = following()
        feed.read(listOf("alice.test"))
        appView = "https://appview.example"
        assertEquals(1, feed.pending(listOf("alice.test")))
        feed.read(listOf("alice.test"))
        assertEquals(listOf("public.api.bsky.app", "appview.example"), http.asked.map { it.host })
    }

    @Test
    fun aFailingAccountDoesNotMakeTheOthersBeAskedAgain() = runBlocking {
        val feed = following()
        failing += "gone.test"
        val actors = listOf("alice.test", "bob.test", "gone.test")
        feed.read(actors)
        feed.read(actors)
        feed.read(actors)
        assertEquals(listOf(1, 1, 3), listOf("alice.test", "bob.test", "gone.test").map { actor -> asked.count { it == actor } })
    }

    @Test
    fun a429StopsTheReadAndEveryReadUntilTheResetTheAppViewNames() = runBlocking {
        val actors = (0 until 6).map { "actor$it.test" }
        limited += "actor0.test"
        limitHeaders = mapOf("RateLimit-Reset" to listOf("${now / 1000 + 120}"))
        val feed = following()
        val first = feed.read(actors)
        val error = assertIs<NetworkRequestException>(first.error)
        assertEquals(BlueskyErrorKind.RATE_LIMITED, BlueskyErrorKind.of(error))
        assertTrue(asked.size <= 2, "only what was already under way when the 429 came: $asked")

        val askedBefore = asked.size
        limited.clear()
        now += 60_000
        val parked = feed.read(actors, force = true)
        assertEquals(askedBefore, asked.size, "a pull within the reset asks nothing")
        assertEquals(BlueskyErrorKind.RATE_LIMITED, BlueskyErrorKind.of(parked.error!!))

        now += 61_000
        val after = feed.read(actors)
        assertNull(after.error)
        assertEquals(6, after.posts.size)
    }

    @Test
    fun a429WithoutAResetRestsFiveMinutes() = runBlocking {
        limited += "alice.test"
        val feed = following()
        feed.read(listOf("alice.test"))
        limited.clear()
        now += BlueskyFollowing.REST_MILLIS - 1
        feed.read(listOf("alice.test"))
        assertEquals(1, asked.size)
        now += 2
        feed.read(listOf("alice.test"))
        assertEquals(2, asked.size)
    }

    @Test
    fun theRateLimitHeadersSayWhenToAskAgain() {
        val now = java.time.Instant.ofEpochSecond(1_700_000_000)
        fun at(vararg headers: Pair<String, String>, code: Int = 429) =
            BlueskyRateLimit.retryAt(XResponse(code, "", headers.associate { it.first to listOf(it.second) }), now)
        assertEquals(java.time.Instant.ofEpochSecond(1_700_000_300), at("ratelimit-reset" to "1700000300"))
        assertEquals(now.plusSeconds(30), at("RateLimit-Reset" to "30"))
        assertEquals(now.plusSeconds(45), at("Retry-After" to "45"))
        assertNull(at())
        assertNull(at("ratelimit-reset" to "1700000300", code = 503))
    }

    @Test
    fun concurrentReadsForTheSameActorShareOneInFlightRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)
        val slowHttp = XHttp { url, _, _ ->
            calls.incrementAndGet()
            started.complete(Unit)
            release.await()
            answer(url)
        }
        val feed = BlueskyFollowing(BlueskyClient(slowHttp, clock = { now }), clock = { now })
        val first = async(Dispatchers.Default) { feed.read(listOf("alice.test")) }
        started.await()
        val second = async(Dispatchers.Default) { feed.read(listOf("alice.test")) }
        delay(50)
        release.complete(Unit)
        val r1 = first.await()
        val r2 = second.await()
        assertEquals(1, calls.get(), "concurrent reads for the same actor should share one HTTP call")
        assertEquals(listOf("alice"), r1.posts.map { it.text })
        assertEquals(listOf("alice"), r2.posts.map { it.text })
    }
}
