package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.live.served
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Live Reddit without an account, as XTA's test/live/reddit_smoke_test.dart
 * reads it: a public community's listing and its next page, and one thread.
 * Skipped unless RUN_LIVE=true. Reddit turns some networks away outright,
 * datacenters among them (GitHub's runners too), with a 403 and "blocked by
 * network security"; the test is skipped there too, saying so, since that
 * answer says nothing about the reader, as it is when Reddit does not serve
 * a read otherwise ([served]: a rate limit, an outage, no answer). Run it
 * from a home connection.
 */
class RedditLiveTest {
    private val reddit = RedditClient(OkHttpXHttp())

    @Test
    fun aPublicCommunityListsItsPostsAndPagesOn() = runBlocking {
        assumeTrue(System.getenv("RUN_LIVE") == "true", "Set RUN_LIVE=true to read live Reddit")
        val first = live("r/FlutterDev") { reddit.listing("FlutterDev") }
        assertTrue(first.items.isNotEmpty())
        assertTrue(first.items.all { it.title.isNotEmpty() && "/comments/" in it.permalink })

        val next = live("r/FlutterDev's next page") { reddit.listing("FlutterDev", after = assertNotNull(first.next, "a busy community has a next page")) }
        assertTrue(next.items.isNotEmpty())
        assertNotEquals(first.items.first().id, next.items.first().id)
        println("LIVE r/FlutterDev: ${first.items.size} posts, then ${next.items.size} after ${first.next}")
    }

    @Test
    fun aThreadReadsItsComments() = runBlocking {
        assumeTrue(System.getenv("RUN_LIVE") == "true", "Set RUN_LIVE=true to read live Reddit")
        val post = assertNotNull(live("r/AskReddit") { reddit.listing("AskReddit") }.items.filterNot { it.stickied }.maxByOrNull { it.commentCount })
        val thread = live("a thread") { reddit.thread(post.permalink) }

        assertTrue(thread.comments.any { !it.isStub && it.body.isNotEmpty() }, "${post.permalink} has comments to read")
        println("LIVE ${post.permalink}: ${thread.comments.size} top-level rows of ${post.commentCount} comments")
    }

    private suspend fun <T> live(what: String, read: suspend () -> T): T = served("Reddit", what, ::turnedAway, read)

    /** Reddit's block of this network: the 403 its "network security" page comes with (the page's text stays with the route that met it). */
    private fun turnedAway(failure: Throwable): String? = (failure as? NetworkRequestException)
        ?.takeIf { "network security" in it.message.orEmpty() || it.code == 403 }
        ?.let { "it refuses this network: ${it.message}" }
}
