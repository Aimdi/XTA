package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * Every read of the client on its fixtures reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type answers what is
 * left, or fails as a [com.aimdi.xtanative.networks.NetworkRequestException],
 * never a crash.
 */
class BlueskyMutantsTest {
    private fun reads(name: String, read: suspend BlueskyClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { BlueskyClient(FakeAppView { ok(body) }).read() } }

    @Test
    fun aProfileReshapedNeverCrashes() {
        reads("profile.json") { profile("alice.bsky.social") }
    }

    @Test
    fun anAuthorFeedReshapedNeverCrashes() {
        reads("author_feed.json") { authorFeed("alice.bsky.social") }
        reads("author_feed.json") { feed("at://did:plc:alice/app.bsky.feed.generator/x") }
    }

    @Test
    fun aThreadReshapedNeverCrashes() {
        reads("post_thread.json") {
            val thread = postThread("at://did:plc:alice/app.bsky.feed.post/1")
            BlueskyReplySort.entries.forEach { order ->
                listOf(false, true).forEach { authorOnly ->
                    val branches = BlueskyReplies.branches(thread, authorOnly, order)
                    BlueskyReplies.visible(branches, branches.map { it.post.uri }.take(1).toSet())
                }
            }
        }
    }

    @Test
    fun searchedPostsReshapedNeverCrash() {
        reads("search_posts.json") { searchPosts("cats") }
        reads("search_posts.json") { quotes("at://did:plc:alice/app.bsky.feed.post/1") }
        reads("search_posts.json") { posts(listOf("at://did:plc:alice/app.bsky.feed.post/1")) }
    }

    @Test
    fun peopleReshapedNeverCrash() {
        reads("search_actors.json") { searchActorsPage("alice") }
        reads("followers.json") { followers("alice.bsky.social") }
        reads("reposted_by.json") { repostedBy("at://did:plc:alice/app.bsky.feed.post/1") }
    }

    @Test
    fun listsAndFeedsReshapedNeverCrash() {
        reads("list.json") { list("at://did:plc:alice/app.bsky.graph.list/3abc") }
        reads("feed_generators.json") { popularFeedGenerators() }
        reads("feed_generators.json") { feedGenerators(listOf("at://did:plc:alice/app.bsky.feed.generator/x")) }
    }

    /** An answer of [shape] around the part of [name]'s fixture at [key], read by [read]. */
    private fun readsAround(name: String, key: String, shape: (String) -> String, read: suspend BlueskyClient.() -> Unit) =
        JsonMutants.assertReads(shape(fixtureJson(name)[key].raw.toString())) { body -> runBlocking { BlueskyClient(FakeAppView { ok(body) }).read() } }

    @Test
    fun anAccountsListsReshapedNeverCrash() {
        readsAround("list.json", "list", { list -> """{"cursor":"c2","lists":[$list]}""" }) { lists("alice.bsky.social") }
    }

    @Test
    fun aSingleFeedReshapedNeverCrashes() {
        readsAround("feed_generators.json", "feeds", { feeds -> """{"view":${J.parse(feeds)[0].raw},"isOnline":true,"isValid":true}""" }) {
            feedGenerator("at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot")
        }
        reads("feed_generators.json") { actorFeeds("bsky.app") }
    }

    @Test
    fun aStarterPackReshapedNeverCrashes() {
        val pack = """{"starterPack":{"uri":"at://did:plc:alice/app.bsky.graph.starterpack/3sp","cid":"bafy-sp",""" +
            """"record":{"${'$'}type":"app.bsky.graph.starterpack","list":"at://did:plc:alice/app.bsky.graph.list/3abc","name":"Friends"},""" +
            """"creator":{"did":"did:plc:alice","handle":"alice.bsky.social"},"list":{"uri":"at://did:plc:alice/app.bsky.graph.list/3abc","name":"Friends"}}}"""
        JsonMutants.assertReads(pack) { body -> runBlocking { BlueskyClient(FakeAppView { ok(body) }).starterPackListUri("at://did:plc:alice/app.bsky.graph.starterpack/3sp") } }
    }

    @Test
    fun aLinkResolvedThroughItsOwnersProfileReshapedNeverCrashes() {
        reads("profile.json") { resolveListUri(BlueskyRef.Web("alice.bsky.social", "3abc")) }
    }
}
