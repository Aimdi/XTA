package com.aimdi.xtanative.plugins.bluesky

import com.aimdi.xtanative.networks.bluesky.ok
import com.aimdi.xtanative.ui.plugins.FeedKinds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** XTA's bluesky_import_test.dart and bluesky_interleaved_test.dart: what the import of an account's follows takes, and what it refuses out loud. */
class BlueskyImportTest {
    @Test
    fun aHandleItCannotReadIsRefusedAndAsksNothing() = runBlocking {
        val host = FakeHost { ok("""{"follows":[{"did":"did:plc:b","handle":"b.bsky.social"}]}""") }
        val app = BlueskyApp(host)
        val scope = CoroutineScope(coroutineContext + Job())
        val run = ImportRun(app, scope)
        assertFalse(run.start(ImportKind.FOLLOWING, "elios", "en"), "the screen says the handle is not one")
        assertFalse(run.start(ImportKind.FOLLOWING, "   ", "en"))
        assertTrue(host.asked.isEmpty())
        assertEquals(ImportRun.State.Idle, run.state.value)
        assertTrue(run.start(ImportKind.FOLLOWING, "https://bsky.app/profile/alice.bsky.social", "en"))
        eventually { run.state.value is ImportRun.State.Done }
        assertEquals("alice.bsky.social", host.asked.first().queryParameter("actor"))
        scope.cancel()
        app.close()
    }

    private fun view(id: String, date: String?, reply: Boolean = false): String {
        val created = date?.let { ""","createdAt":"$it"""" } ?: ""
        val parent = if (reply) ""","reply":{"parent":{"uri":"at://did:plc:a/app.bsky.feed.post/p"},"root":{"uri":"at://did:plc:a/app.bsky.feed.post/p"}}""" else ""
        return """{"post":{"uri":"at://did:plc:a/app.bsky.feed.post/$id","cid":"c$id","author":{"did":"did:plc:a","handle":"alice.bsky.social"},"record":{"text":"$id"$created$parent}}}"""
    }

    @Test
    fun homeTakesSixtyDatedPostsAndLeavesRepliesOutWhereTheyAreOff() = runBlocking {
        val alice = (1..35).map { view("a$it", "2026-08-%02dT%02d:00:00Z".format((it - 1) / 24 + 1, (it - 1) % 24)) } +
            view("undated", null) + view("reply", "2026-08-20T00:00:00Z", reply = true)
        val bob = (1..35).map { view("b$it", "2026-09-%02dT%02d:00:00Z".format((it - 1) / 24 + 1, (it - 1) % 24)) }
        val host = FakeHost { url -> ok("""{"feed":[${(if (url.queryParameter("actor") == "did:plc:b") bob else alice).joinToString(",")}]}""") }
        val app = BlueskyApp(host)
        val both = listOf("did:plc:a", "did:plc:b")
        val all = app.feed.posts(both, FeedKinds.ALL, force = false)
        assertEquals(60, all.size, "of the 71 dated ones the two accounts gave")
        assertTrue(all.take(35).all { it.id.contains("/b") }, "the newest first")
        assertTrue(all.none { it.text.joinToString { run -> run.text }.contains("undated") }, "a post without a date has no place among the others")
        assertTrue(all.any { it.replyingTo != null || it.id.endsWith("/reply") })
        val noReplies = app.feed.posts(both, FeedKinds(replies = false), force = false)
        assertTrue(noReplies.none { it.id.endsWith("/reply") })
        app.close()
    }
}
