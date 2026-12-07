package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Searches and a community's `about` read from JSON that is not a listing:
 * Reddit's `{"message", "error"}` sent with 200, which is no search that
 * found nothing, so the next route is asked and, when none answers, the
 * search fails. A listing with no children is still nothing found.
 */
class RedditSearchAnswersTest {
    private val app = RedditSession(clientId = "id")
    private val error = fixture("json_error.json")

    private fun isToken(asked: Asked) = asked.url.encodedPath.contains("access_token")

    private fun refusal(block: suspend () -> Unit): NetworkRequestException =
        assertFailsWith<NetworkRequestException> { runBlocking { block() } }

    @Test
    fun anErrorWhereThePublicJsonListingWasIsNoSearchThatFoundNothing() {
        val fake = FakeReddit(wwwRefused { asked -> if (asked.url.encodedPath.endsWith(".json")) page(error) else page(LOGIN_PAGE) })
        val failure = refusal { RedditClient(fake).searchPosts("flutter") }

        assertEquals(403, failure.code, "www's refusal is the one reported")
        assertTrue(fake.urls.any { it.host == "old.reddit.com" && it.encodedPath == "/search" }, "every route was asked")
    }

    @Test
    fun anErrorWhereTheJsonListingWasGivesWayToOldRedditsResults() = runBlocking {
        val results = """<html><body><div class="search-result search-result-user"><a href="/user/spez">spez</a></div></body></html>"""
        val fake = FakeReddit(wwwRefused { asked -> if (asked.url.encodedPath.endsWith(".json")) page(error) else page(results) })
        val people = RedditClient(fake).searchUsers("spez")

        assertEquals(listOf("spez"), people.items.map { it.name })
    }

    @Test
    fun anErrorFromTheApiGivesWayToThePublicSearch() = runBlocking {
        val fake = FakeReddit { asked ->
            when {
                isToken(asked) -> page(tokenBody())
                asked.url.host == "oauth.reddit.com" -> page(error)
                else -> page(fixture("search_posts.html"))
            }
        }
        val posts = RedditClient(fake).searchPosts("flutter", session = app)

        assertEquals(3, posts.items.size)
        assertEquals("www.reddit.com", fake.urls.last().host)
    }

    @Test
    fun aListingWithNoChildrenIsStillASearchThatFoundNothing() = runBlocking {
        val fake = FakeReddit(wwwRefused { page(EMPTY_LISTING_JSON) })
        assertTrue(RedditClient(fake).searchSubreddits("zzzz").items.isEmpty())
        assertEquals(1, fake.urls.count { it.encodedPath.endsWith(".json") }, "the first JSON route answered")
    }

    @Test
    fun anErrorWhereACommunitysAboutWasIsAFailureNotABlankCommunity() {
        val fake = FakeReddit { asked -> if (isToken(asked)) page(tokenBody()) else page(error) }
        val failure = refusal { RedditClient(fake).about("dartlang", app) }
        assertEquals(200, failure.code, "an answer that could not be used")
    }
}
