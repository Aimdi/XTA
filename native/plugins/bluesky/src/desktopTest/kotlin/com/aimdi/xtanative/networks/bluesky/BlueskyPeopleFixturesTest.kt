package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The AppView's lists of people (followers, reposters, account search), an
 * empty feed and its XRPC refusals, read from fixtures shaped like what
 * public.api.bsky.app answers.
 */
class BlueskyPeopleFixturesTest {
    private fun client(answer: (okhttp3.HttpUrl) -> XResponse): Pair<BlueskyClient, FakeAppView> {
        val http = FakeAppView(answer)
        return BlueskyClient(http) to http
    }

    private fun xrpcError(name: String, code: Int = 400) = XResponse(code, fixtureJson("xrpc_errors.json")[name].raw.toString())

    @Test
    fun aFollowersPageReadsEachPersonAndHandsBackTheCursor() = runBlocking<Unit> {
        val (bluesky, http) = client { ok(fixture("followers.json")) }
        val page = bluesky.followers("alice.bsky.social", cursor = "3lbxaaa")

        val asked = http.asked.single()
        assertEquals("/xrpc/app.bsky.graph.getFollowers", asked.encodedPath)
        assertEquals("3lbxaaa", asked.queryParameter("cursor"))
        assertEquals("3lbxyz2ab7c2k", page.next)
        assertEquals(listOf("bob.bsky.social", "carol.example.com", "handle.invalid"), page.items.map { it.handle }, "the person naming no one is left out")

        val bob = page.items.first()
        assertEquals("did:plc:bob", bob.did)
        assertEquals("Bob", bob.displayName)
        assertEquals("Writes about trains.", bob.description)
        assertEquals(Instant.parse("2023-06-02T11:00:00Z"), bob.createdAt)
    }

    @Test
    fun aPersonWithoutOptionalFieldsReadsAsTheirHandleAndNothingElse() = runBlocking<Unit> {
        val (bluesky, _) = client { ok(fixture("followers.json")) }
        val carol = bluesky.followers("alice.bsky.social").items.single { it.did == "did:plc:carol" }

        assertEquals("carol.example.com", carol.displayName, "a blank name falls back to the handle")
        assertEquals("", carol.description)
        assertNull(carol.avatarUrl)
        assertNull(carol.bannerUrl)
        assertNull(carol.createdAt)
        assertNull(carol.pinnedPostUri)
        assertEquals(listOf(0L, 0L, 0L), listOf(carol.followersCount, carol.followsCount, carol.postsCount))
    }

    @Test
    fun repostersWithoutACursorAreTheLastPage() = runBlocking<Unit> {
        val (bluesky, http) = client { ok(fixture("reposted_by.json")) }
        val page = bluesky.repostedBy("at://did:plc:alice/app.bsky.feed.post/3l6oveex3ii2l")

        assertEquals("/xrpc/app.bsky.feed.getRepostedBy", http.asked.single().encodedPath)
        assertEquals("100", http.asked.single().queryParameter("limit"))
        assertEquals(listOf("Erin", "frank.bsky.social"), page.items.map { it.displayName })
        assertNull(page.next)
    }

    @Test
    fun anAccountSearchKeepsItsCursorAndReadsNullsAndBadTimesAsNothing() = runBlocking<Unit> {
        val (bluesky, http) = client { ok(fixture("search_actors.json")) }
        val page = bluesky.searchActorsPage("sky", limit = 500, cursor = "0")

        assertEquals("100", http.asked.single().queryParameter("limit"), "kept within the AppView's 1 to 100")
        assertEquals("25", page.next)
        val fan = page.items.single { it.handle == "skyfan.bsky.social" }
        assertEquals("skyfan.bsky.social", fan.displayName)
        assertEquals("", fan.description)
        assertNull(fan.avatarUrl, "an empty avatar is none")
        assertNull(fan.createdAt, "a time that cannot be read is none")
    }

    @Test
    fun anEmptyFeedIsAnEmptyLastPage() = runBlocking<Unit> {
        val (bluesky, _) = client { ok(fixture("author_feed_empty.json")) }
        val page = bluesky.authorFeed("alice.bsky.social")
        assertTrue(page.items.isEmpty())
        assertNull(page.next)
    }

    @Test
    fun anAccountOrPostTheAppViewDoesNotHaveIsNotFoundThoughItAnswers400NotXtas400() {
        val (profiles, _) = client { xrpcError("profileNotFound") }
        val profile = assertFailsWith<NetworkRequestException> { runBlocking { profiles.profile("gone.bsky.social") } }
        assertEquals(404, profile.code)
        assertEquals(BlueskyErrorKind.NOT_FOUND, BlueskyErrorKind.of(profile))

        val (feeds, _) = client { xrpcError("profileNotFound") }
        assertEquals(BlueskyErrorKind.NOT_FOUND, BlueskyErrorKind.of(assertFailsWith<NetworkRequestException> { runBlocking { feeds.authorFeed("gone.bsky.social") } }))

        val (threads, _) = client { xrpcError("postNotFound") }
        val thread = assertFailsWith<NetworkRequestException> { runBlocking { threads.postThread("at://did:plc:alice/app.bsky.feed.post/gone") } }
        assertEquals(BlueskyErrorKind.NOT_FOUND, BlueskyErrorKind.of(thread))
    }

    @Test
    fun otherXrpcRefusalsKeepTheirStatus() {
        fun refusal(name: String) = client { xrpcError(name) }.first.let { bluesky ->
            assertFailsWith<NetworkRequestException> { runBlocking { bluesky.followers("alice.bsky.social", cursor = "x") } }
        }
        listOf("blocked", "badCursor").forEach { name ->
            val failure = refusal(name)
            assertEquals(400, failure.code, name)
            assertEquals(BlueskyErrorKind.BAD_RESPONSE, BlueskyErrorKind.of(failure), name)
        }
        val (bluesky, _) = client { XResponse(400, "<html><body>Bad gateway</body></html>") }
        assertEquals(400, assertFailsWith<NetworkRequestException> { runBlocking { bluesky.profile("bsky.app") } }.code, "a page that is no XRPC error keeps its status")
    }

    @Test
    fun aMaintenancePageWhereFollowersWereIsAnUnusableAnswer() {
        val (bluesky, _) = client { ok("<!DOCTYPE html><html><head><title>Bluesky</title></head><body>Down for maintenance</body></html>") }
        val failure = assertFailsWith<NetworkRequestException> { runBlocking { bluesky.followers("alice.bsky.social") } }
        assertEquals(200, failure.code)
        assertEquals(BlueskyErrorKind.BAD_RESPONSE, BlueskyErrorKind.of(failure))
    }
}
