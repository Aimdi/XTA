package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.ui.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** An opened post's previous and next in the home feed it came from. */
class FeedTrailsTest {
    private val user = XUser("u", "a", "A")

    private fun post(id: String, reposted: XPost? = null) = XPost(id, user, null, "post $id", reposted = reposted)

    private fun thread(vararg posts: XPost) = XThread(posts.last().id, posts.toList())

    @Test
    fun aFeedsStepsAreEveryPostItShowsOnceAndARepostAsThePostReposted() {
        val threads = listOf(
            thread(post("1")),
            thread(post("2"), post("3")),
            thread(post("r", reposted = post("4"))),
            thread(post("3")),
        )
        assertEquals(listOf("1", "2", "3", "4"), FeedTrail.idsOf(threads))
    }

    @Test
    fun aPostsNeighboursAreThePostsBeforeAndAfterIt() {
        val ids = listOf("1", "2", "3")
        assertEquals(FeedPlace(previous = "1", next = "3"), FeedTrail.placeOf(ids, "2"))
        assertEquals(FeedPlace(previous = null, next = "2"), FeedTrail.placeOf(ids, "1"), "nothing before the first")
        assertEquals(FeedPlace(previous = "2", next = null), FeedTrail.placeOf(ids, "3"), "nothing after the last, until more loads")
        assertNull(FeedTrail.placeOf(ids, "9"), "a post the feed no longer shows has no place in it")
    }

    @Test
    fun leftGoesBackAndRightGoesOn() {
        val place = FeedPlace(previous = "1", next = "3")
        assertEquals("1", place.step(-1))
        assertEquals("3", place.step(1))
        assertNull(place.step(0))
        assertNull(FeedPlace(previous = null, next = "3").step(-1))
    }

    @Test
    fun theLastFewPostsAskForMore() {
        val ids = (1..10).map(Int::toString)
        assertFalse(FeedTrail.nearEnd(ids, "6"))
        assertTrue(FeedTrail.nearEnd(ids, ids[ids.size - FeedTrail.FETCH_AHEAD]))
        assertTrue(FeedTrail.nearEnd(ids, "10"))
        assertFalse(FeedTrail.nearEnd(ids, "x"), "not a post of the feed")
    }

    @Test
    fun aTrailFollowsItsFeedAsItGrows() = runBlocking {
        val feed = MutableStateFlow(listOf(thread(post("1"))))
        var asked = 0
        val trail = FeedTrail.of(feed, { it }, loadMore = { asked++ })
        assertTrue(trail.holds("1"))
        assertFalse(trail.holds("2"), "a quote or what a post answers opens as any other")
        feed.value = feed.value + thread(post("2"))
        assertEquals(listOf("1", "2"), trail.ids())
        assertEquals(listOf("1", "2"), trail.ids.first())
        trail.loadMore()
        assertEquals(1, asked)
    }

    @Test
    fun theFeedGoesBackToTheThreadAStepEndedOn() {
        val threads = listOf(
            thread(post("1")),
            thread(post("2"), post("3")),
            thread(post("r", reposted = post("4"))),
        )
        assertEquals(0, FeedTrail.threadOf(threads, "1"))
        assertEquals(1, FeedTrail.threadOf(threads, "2"), "a conversation's first post is in its thread")
        assertEquals(1, FeedTrail.threadOf(threads, "3"))
        assertEquals(2, FeedTrail.threadOf(threads, "4"), "a repost is found as the post reposted, as a tap opens it")
        assertNull(FeedTrail.threadOf(threads, "r"))
        assertNull(FeedTrail.threadOf(threads, "9"), "a post refreshed away leaves the feed where it is")
    }

    @Test
    fun aTrailTellsItsFeedWhereAStepLanded() {
        val landed = mutableListOf<String>()
        val trail = FeedTrail.of(MutableStateFlow(listOf(thread(post("1")))), { it }, loadMore = {}, reached = landed::add)
        trail.reached("1")
        assertEquals(listOf("1"), landed)
    }

    @Test
    fun aTrailIsFoundByItsKeyUntilItIsLetGo() {
        val trail = FeedTrail(MutableStateFlow(emptyList()), { emptyList() })
        val key = FeedTrails.put(trail)
        assertSame(trail, FeedTrails.get(key))
        repeat(8) { FeedTrails.put(FeedTrail(MutableStateFlow(emptyList()), { emptyList() })) }
        assertNull(FeedTrails.get(key), "the oldest are let go")
        assertNull(FeedTrails.get("an-earlier-run-1"), "a key from before a restart names nothing")
    }

    @Test
    fun aPostsRouteNamesTheFeedItCameFrom() {
        assertEquals("post/1", Routes.post("1"))
        assertEquals("post/1?media=2", Routes.post("1", media = 2))
        assertEquals("post/1?from=ab-3", Routes.post("1", from = "ab-3"))
        assertEquals("post/1?media=2&from=ab-3", Routes.post("1", media = 2, from = "ab-3"))
    }
}
