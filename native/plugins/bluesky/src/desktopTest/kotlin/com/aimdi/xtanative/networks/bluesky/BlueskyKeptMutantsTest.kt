package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.mutants.JsonMutants
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps as JSON (liked posts, pinned feeds and lists, the
 * feed or list last opened, the follows and likes, the reading place and
 * filters, and XTA's backup rows) reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type reads as what
 * is left, never a throw. Every kept post is made from the recorded
 * answers, so it holds what a real one holds.
 */
class BlueskyKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val now = Instant.parse("2026-11-01T10:00:00Z")
    private val server = "https://public.api.bsky.app"

    private val posts: List<BlueskyPost> =
        runBlocking { BlueskyClient(FakeAppView { ok(fixture("author_feed.json")) }).authorFeed("alice.bsky.social") }.items.take(3)

    private val follows = listOf(
        BlueskyFollow("did:plc:alice", "alice.bsky.social", "Alice", "https://cdn.bsky.app/a.jpg", now.toEpochMilli()),
        BlueskyFollow("", "bob.bsky.social", "Bob", null, 0, inFeed = false),
    )

    private val likes = listOf(BlueskyLike(uriOf("1"), now.toEpochMilli()), BlueskyLike(uriOf("2"), 0))

    @Test
    fun keptPostsReshapedNeverCrash() {
        JsonMutants.assertReads(BlueskyLocal.likedPostsJson(posts), never) { text -> BlueskySnapshot.posts(text) }
    }

    @Test
    fun pinnedFeedsAndListsReshapedNeverCrash() {
        val feeds = runBlocking { BlueskyClient(FakeAppView { ok(fixture("feed_generators.json")) }).popularFeedGenerators() }.items
        JsonMutants.assertReads(BlueskySnapshot.feedsJson(feeds), never) { BlueskySnapshot.feeds(it) }
        val list = runBlocking { BlueskyClient(FakeAppView { ok(fixture("list.json")) }).list("at://did:plc:alice/app.bsky.graph.list/3abc") }.list!!
        JsonMutants.assertReads(BlueskySnapshot.listsJson(listOf(list)), never) { BlueskySnapshot.lists(it) }
    }

    @Test
    fun theLastSelectionReshapedNeverCrashes() {
        val kept = BlueskySnapshot.withSelection("{}", server, BlueskySelection("at://did:plc:alice/app.bsky.feed.generator/x", "X"))
        JsonMutants.assertReads(kept, never) { text ->
            BlueskySnapshot.selection(text, server)
            BlueskySnapshot.withSelection(text, "https://api.bsky.app", BlueskySelection(uriOf("1"), "One"))
        }
    }

    @Test
    fun theFollowsAndLikesReshapedNeverCrash() {
        JsonMutants.assertReads(BlueskyLocal.followsJson(follows), never) { BlueskyLocal.follows(it) }
        JsonMutants.assertReads(BlueskyLocal.likesJson(likes), never) { BlueskyLocal.likes(it) }
    }

    @Test
    fun xtasBackupRowsReshapedNeverCrash() {
        JsonMutants.assertReads(BlueskyXtaRows.followRows(follows), never) { text -> BlueskyXtaRows.follows(text, now).map(BlueskyXtaRows::idOf) }
        JsonMutants.assertReads(BlueskyXtaRows.likeRows(likes), never) { BlueskyXtaRows.likes(it) }
    }

    @Test
    fun theReadingPlaceAndFiltersReshapedNeverCrash() {
        val place = BlueskyReadingPrefs.write("", server, BlueskyReadPoint(posts, posts[1].uri, -120.5))
        val kept = BlueskyReadingPrefs.write(place, BlueskyReading(BlueskyTab.LIKED, BlueskyReaderFilter(hideReplies = true)))
        JsonMutants.assertReads(kept, never) { text ->
            BlueskyReadingPrefs.point(text, server)?.let { BlueskyReadingPrefs.window(it.posts, it.anchor) }
            BlueskyReadingPrefs.parse(text)
            BlueskyReadingPrefs.write(text, BlueskyReading())
        }
    }
}
