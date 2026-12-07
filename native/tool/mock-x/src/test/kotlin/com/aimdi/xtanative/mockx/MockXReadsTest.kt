package com.aimdi.xtanative.mockx

import com.aimdi.xtanative.core.feed.FeedQueries
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XGuest
import com.aimdi.xtanative.core.x.XRequestException
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.model.XConversation
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The stand-in read as the apps read it: XTA Native's own client and parsers
 * over [MockX], each request mapped as :ui's data/MockX.kt maps it. A parser
 * or a request that changes until a fixture no longer reads fails here, not
 * as an empty screen on the emulator.
 */
class MockXReadsTest {
    private val mock = MockX()
    private val asked = ArrayList<String>()

    private val http = object : XHttp {
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = answer("GET", url)

        override suspend fun post(url: HttpUrl, headers: Map<String, String>) = answer("POST", url)
    }

    private val account = XAccount("mock", "mock", mapOf("Cookie" to "auth_token=mock; ct0=mock", "x-csrf-token" to "mock"))

    private val client = XClient(http, { listOf(account) }, XSigners({ TransactionSigner(IntArray(48) { it }, "mock") }), guest = XGuest(http))

    private fun answer(method: String, url: HttpUrl): XResponse {
        val answer = mock.answer(method, XRequest.of("/${url.host}${url.encodedPath}", url.encodedQuery))
        synchronized(asked) { asked += "${answer.status} ${answer.fixture ?: url.encodedPath}" }
        return XResponse(answer.status, answer.body)
    }

    private fun texts(posts: List<XPost>) = posts.map { it.text.substring(it.text.offsetByCodePoints(0, it.displayStart)) }

    @Test
    fun aSearchFindsPostsOnTopAndLatestAndASecondPageBehindItsCursor(): Unit = runBlocking {
        listOf("Top", "Latest").forEach { product ->
            val first = client.search("kotlin", product = product)
            assertEquals(listOf("2096320000000000003", "2096310000000000002", "2096300000000000001"), first.threads.map { it.id }, product)
            assertEquals(listOf("quax_tests", "quax_tests_2", "quax_tests"), first.threads.map { it.posts.single().author.screenName })
            assertEquals("Kotlin Multiplatform: one set of screens for the phone and the desktop.", first.threads.first().posts.single().text)
            assertEquals("MOCK-SEARCH-PAGE-2", first.bottomCursor)
            assertNotNull(first.threads.first().posts.single().createdAt)

            val second = client.search("kotlin", first.bottomCursor, product = product)
            assertEquals(listOf("2096200000000000002", "2096100000000000001"), second.threads.map { it.id })
            assertEquals("MOCK-SEARCH-PAGE-3", second.bottomCursor)

            val end = client.search("kotlin", second.bottomCursor, product = product)
            assertEquals(emptyList(), end.threads)
            assertNull(end.bottomCursor)
        }
    }

    @Test
    fun aSearchHasAMediaGridAndPeople(): Unit = runBlocking {
        val media = client.search("kotlin", product = "Media")
        assertEquals(listOf("2112137440945119394", "2111985092549812238", "2111780107400696160"), media.threads.map { it.id })
        assertTrue(media.threads.all { it.posts.single().media.isNotEmpty() })
        assertEquals(emptyList(), client.search("kotlin", media.bottomCursor, product = "Media").threads)

        val people = client.searchUsers("kotlin")
        assertEquals(listOf("quax_tests", "quax_tests_2", "X"), people.users.map { it.screenName })
    }

    @Test
    fun oneSearchFindsNothingOnAnyTab(): Unit = runBlocking {
        listOf("Top", "Latest", "Media").forEach { product ->
            val page = client.search(MockX.EMPTY_SEARCH, product = product)
            assertEquals(emptyList(), page.threads, product)
            assertEquals(emptyList(), client.search(MockX.EMPTY_SEARCH, page.bottomCursor, product = product).threads)
        }
        assertEquals(emptyList(), client.searchUsers(MockX.EMPTY_SEARCH).users)
        assertEquals(emptyList(), client.quotes(MockX.MOCK_CONVERSATION).threads)
    }

    @Test
    fun theFeedsSearchGivesTheRecordedPostsOfTheAccountsFollowed(): Unit = runBlocking {
        val query = FeedQueries.query(listOf("quax_tests", "quax_tests_2").map(FeedQueries::term), includeReplies = false, includeReposts = true)
        val page = client.search(query, includeReplies = false)
        assertEquals(listOf(MockX.MOCK_CONVERSATION, "2095934584533680451"), page.threads.map { it.id })
        assertEquals(listOf("Quoting tweet with limited replies", "Quoting a deleted tweet"), page.threads.map { it.posts.single().text })
        // The same posts the profile holds, so Home shows what it showed when its search was not answered.
        assertEquals(client.userPosts("2095914123905118211").threads.map { it.id }, page.threads.map { it.id })
        assertEquals(emptyList(), client.search(query, page.bottomCursor, includeReplies = false).threads)
    }

    @Test
    fun aPostOpensWithItsRepliesANestedReplyAndTheOnesBehindShowMore(): Unit = runBlocking {
        val conversation = XConversation.of(client.conversation(MockX.MOCK_CONVERSATION), MockX.MOCK_CONVERSATION)
        assertEquals("Quoting tweet with limited replies", conversation.focal?.text)
        assertEquals(emptyList(), conversation.before)
        assertEquals(
            listOf(
                listOf("2095953000000000001", "2095954000000000002"),
                listOf("2095955000000000003"),
                listOf("2095956000000000004", "2095957000000000005"),
            ),
            conversation.replies.map { thread -> thread.posts.map { it.id } },
        )
        val nested = conversation.replies.first().posts
        assertEquals(listOf(MockX.MOCK_CONVERSATION, "2095953000000000001"), nested.map { it.replyToPostId })
        assertEquals(listOf("quax_tests_2", "quax_tests"), nested.map { it.replyToScreenName })
        assertEquals(
            listOf("The quoted post still opens from here, replies or not.", "It does, and its own replies stay with it."),
            texts(nested),
        )
        assertTrue(conversation.replies.flatMap { it.posts }.all { it.conversationId == MockX.MOCK_CONVERSATION })
        assertNull(conversation.repliesCursor)
        assertEquals("MOCK-REPLIES-MORE", conversation.showMoreCursor)

        val more = XConversation.of(client.conversation(MockX.MOCK_CONVERSATION, conversation.showMoreCursor), MockX.MOCK_CONVERSATION)
        assertEquals(listOf("A reply X kept behind Show more replies."), texts(more.replies.flatMap { it.posts }))
        assertNull(more.showMoreCursor)
        assertNull(more.repliesCursor)
    }

    @Test
    fun aPostWithoutARecordingOpensEmptyAndItsRepostersAreTheRecordedAccounts(): Unit = runBlocking {
        val unknown = XConversation.of(client.conversation("2096320000000000003"), "2096320000000000003")
        assertNull(unknown.focal)
        assertEquals(emptyList(), unknown.replies)
        val reposters = client.reposters(MockX.MOCK_CONVERSATION)
        assertEquals(listOf("quax_tests", "quax_tests_2", "X"), reposters.users.map { it.screenName })
        assertEquals(emptyList(), client.reposters(MockX.MOCK_CONVERSATION, reposters.bottomCursor).users)
    }

    @Test
    fun forYouAndTheTrendsAreAnswered(): Unit = runBlocking {
        val home = client.homeTimeline(account)
        assertEquals(3, home.threads.size)
        assertEquals("2112137440945119394", home.threads.first().id)
        assertEquals(emptyList(), client.homeTimeline(account, home.bottomCursor).threads)

        val places = client.trendPlaces()
        assertEquals(listOf("Canada", "Japan", "Toronto", "United Kingdom", "United States", "Worldwide"), places.map { it.name })
        assertTrue(places.single { it.name == "Japan" }.isCountry)
        val trends = client.trends(1)
        assertEquals(8, trends.trends.size)
        assertEquals("#Kotlin", trends.trends.first().name)
        assertEquals("#Kotlin", trends.trends.first().query)
        assertEquals(48200L, trends.trends.first().volume)
        assertTrue(trends.trends.none { it.promoted })
        assertNotNull(trends.asOf)
    }

    @Test
    fun theTourOfAProfileIsAnsweredFromTheRecordings(): Unit = runBlocking {
        val (user, _) = client.profile("quax_tests")
        assertEquals(user.id, client.profileById(user.id).first.id)
        assertEquals(2, client.userPosts(user.id).threads.size)
        assertEquals(2, client.userReplies(user.id).threads.size)
        assertEquals(emptyList(), client.userReposts(user.id).threads)
        assertEquals(3, client.userMedia(user.id).threads.size)
        assertEquals(3, client.following(user.id).users.size)
        assertEquals(3, client.followers(user.id).users.size)
        assertTrue(synchronized(asked) { asked.all { it.startsWith("200 ") } }, asked.toString())
    }

    @Test
    fun whatTheStandInDoesNotHoldIsAFailedReadNotAnEmptyOne(): Unit = runBlocking {
        assertEquals(501, assertFailsWith<XRequestException> { client.audioSpace("1") }.code)
    }
}
