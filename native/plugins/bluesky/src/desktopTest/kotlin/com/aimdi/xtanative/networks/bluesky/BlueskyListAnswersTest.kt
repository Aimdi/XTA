package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Every list the AppView answers, read from an answer without its list: the
 * XRPC error object an AppView or a proxy in front of it sends with 200, and
 * an answer whose list moved. Neither is an empty list; an empty list in its
 * own key still is one.
 */
class BlueskyListAnswersTest {
    /** One list read: the key its answer holds the list in, and how many it read. */
    private class ListRead(val key: String, val read: suspend (BlueskyClient) -> Int)

    private val gen = "at://did:plc:a/app.bsky.feed.generator/cats"
    private val listUri = "at://did:plc:a/app.bsky.graph.list/1"
    private val post = "at://did:plc:a/app.bsky.feed.post/1"

    private val reads = listOf(
        ListRead("feed") { it.authorFeed("alice.bsky.social").items.size },
        ListRead("feed") { it.feed(gen).items.size },
        ListRead("feed") { it.listFeed(listUri).items.size },
        ListRead("posts") { it.posts(listOf(post)).size },
        ListRead("posts") { it.quotes(post).items.size },
        ListRead("posts") { it.searchPosts("cats").items.size },
        ListRead("repostedBy") { it.repostedBy(post).items.size },
        ListRead("actors") { it.searchActors("cats").size },
        ListRead("actors") { it.searchActorsPage("cats").items.size },
        ListRead("actors") { it.suggestions().size },
        ListRead("suggestions") { it.suggestedFollowsByActor("alice.bsky.social").size },
        ListRead("follows") { it.follows("alice.bsky.social").items.size },
        ListRead("followers") { it.followers("alice.bsky.social").items.size },
        ListRead("lists") { it.lists("alice.bsky.social").items.size },
        ListRead("items") { it.list(listUri).members.items.size },
        ListRead("feeds") { it.feedGenerators(listOf(gen)).size },
        ListRead("feeds") { it.popularFeedGenerators().items.size },
        ListRead("feeds") { it.actorFeeds("alice.bsky.social").items.size },
    )

    private fun client(body: String) = BlueskyClient(FakeAppView { ok(body) })

    @Test
    fun theAppViewsErrorObjectSentWith200IsABadResponseNotAnEmptyList() {
        val error = fixture("error_200.json")
        reads.forEachIndexed { index, list ->
            val failure = assertFailsWith<NetworkRequestException>("read $index (${list.key})") { runBlocking { list.read(client(error)) } }
            assertEquals(Bluesky.NETWORK, failure.network)
            assertEquals(200, failure.code, list.key)
            assertEquals(BlueskyErrorKind.BAD_RESPONSE, BlueskyErrorKind.of(failure), list.key)
        }
    }

    @Test
    fun anAnswerWhoseListMovedIsABadResponse() {
        reads.forEachIndexed { index, list ->
            val moved = """{"data":{"${list.key}":[]},"cursor":"next"}"""
            val failure = assertFailsWith<NetworkRequestException>("read $index (${list.key})") { runBlocking { list.read(client(moved)) } }
            assertEquals(BlueskyErrorKind.BAD_RESPONSE, BlueskyErrorKind.of(failure), list.key)
        }
    }

    @Test
    fun anEmptyListInItsOwnKeyIsStillAnEmptyList() = runBlocking {
        reads.forEachIndexed { index, list ->
            assertEquals(0, list.read(client("""{"${list.key}":[]}""")), "read $index (${list.key})")
        }
        assertTrue(client(fixture("author_feed_empty.json")).authorFeed("alice.bsky.social").items.isEmpty())
    }
}
