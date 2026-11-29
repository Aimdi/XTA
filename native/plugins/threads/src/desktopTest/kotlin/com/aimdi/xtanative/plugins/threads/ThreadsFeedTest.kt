package com.aimdi.xtanative.plugins.threads

import com.aimdi.xtanative.networks.threads.ThreadsLinkCard
import com.aimdi.xtanative.networks.threads.ThreadsMedia
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.networks.threads.ThreadsTextFragment
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThreadsFeedTest {
    private fun post(id: String, handle: String = "zuck", at: Long = 1_000) =
        ThreadsPost(id = id, handle = handle, authorName = handle, text = "post $id", publishedAt = Instant.ofEpochSecond(at))

    @Test
    fun theSnapshotKeepsTheNewestPostsAndWhenEachAccountAnswered() {
        val at = Instant.parse("2026-11-04T08:00:00Z")
        val posts = (1..130).map { post("$it") } + post("r", handle = "meta").repostedBy("rp", "mosseri", "Adam")
        val snapshot = ThreadsFeedSnapshot.decode(ThreadsFeedSnapshot(posts, mapOf("zuck" to at, "mosseri" to at)).encode())

        assertEquals(ThreadsFeedSnapshot.CAP, snapshot.posts.size)
        assertEquals(at, snapshot.answeredAt["zuck"])
        val followed = ThreadsFeedSnapshot(listOf(post("1"), post("r", handle = "meta").repostedBy("rp", "mosseri", "Adam")), mapOf("zuck" to at, "mosseri" to at))
            .followedBy(setOf("mosseri"))
        assertEquals(listOf("rp"), followed.posts.map { it.id }, "a repost is its reposter's: an account dropped since does not come back")
        assertEquals(setOf("mosseri"), followed.answeredAt.keys)
        assertEquals(listOf("rp"), followed.postsOf("mosseri").map { it.id })
    }

    @Test
    fun aSnapshotOfAnotherShapeIsNoSnapshot() {
        assertTrue(ThreadsFeedSnapshot.decode("""{"v":2,"posts":[{"id":"1","handle":"zuck"}]}""").isEmpty)
        assertTrue(ThreadsFeedSnapshot.decode("").isEmpty)
        assertTrue(ThreadsFeedSnapshot.decode(null).isEmpty)
    }

    @Test
    fun theFiltersAreReadAsXtaWritesThemAndHideWhatTheyName() {
        val options = ThreadsFeedOptions.decode("""{"content":"media","hideReplies":true,"hideReposts":false}""")
        assertEquals(ThreadsFeedOptions(ThreadsFeedContent.MEDIA, hideReplies = true), options)
        assertEquals(2, options.activeCount)
        assertEquals(options, ThreadsFeedOptions.decode(options.encode()))
        assertEquals(ThreadsFeedOptions(), ThreadsFeedOptions.decode("{oops"))

        val photo = post("p").copy(media = listOf(ThreadsMedia("https://cdn/p.jpg")))
        val quotedPhoto = post("q").copy(quoted = photo)
        val reply = photo.copy(id = "r", isReply = true)
        assertEquals(listOf("p", "q"), options.shown(listOf(photo, quotedPhoto, reply, post("t"))).map { it.id })
    }

    @Test
    fun aMutedWordHidesAPostWhereverItsWordsShowAndStaysThroughAReset() {
        val options = ThreadsFeedOptions(hideReplies = true).muting("cat, Black Friday\ncat").muting("CAT")
        assertEquals(listOf("cat", "Black Friday"), options.mutedWords, "split as typed, a word muted once in any case")
        assertEquals(2, options.activeCount)
        assertEquals("""{"content":"all","hideReplies":true,"hideReposts":false,"mutedWords":["cat","Black Friday"]}""", options.encode())
        assertEquals(options, ThreadsFeedOptions.decode(options.encode()))
        assertEquals("""{"content":"all","hideReplies":false,"hideReposts":false}""", ThreadsFeedOptions().encode(), "nothing muted: XTA's keys alone")

        val posts = listOf(
            post("1").copy(text = "My Cat sleeps"),
            post("2").copy(text = "a category of its own"),
            post("3").copy(linkCard = ThreadsLinkCard("https://shop.example", title = "black friday deals")),
            post("4").copy(quoted = post("q").copy(text = "cat!")),
            post("5").copy(topicTag = "Cat"),
            post("6"),
        )
        assertEquals(listOf("2", "6"), options.unmuted(posts).map { it.id }, "a single word only whole, a phrase anywhere")
        assertEquals(listOf("2", "6"), options.shown(posts).map { it.id })

        val reset = options.reset()
        assertEquals(ThreadsFeedOptions(mutedWords = listOf("cat", "Black Friday")), reset)
        assertEquals(false, reset.resettable)
        assertEquals(true, reset.filtered)
        assertEquals(listOf("Black Friday"), reset.unmuting("cat").mutedWords)
        assertEquals(posts, ThreadsFeedOptions().unmuted(posts))
    }

    @Test
    fun aPostLinksOutByItsCardItsResolvedLinkOrABareAddress() {
        assertTrue(ThreadsFeedOptions.hasLink(post("1").copy(linkCard = ThreadsLinkCard("https://example.com"))))
        assertTrue(ThreadsFeedOptions.hasLink(post("2").copy(fragments = listOf(ThreadsTextFragment(ThreadsTextFragment.Kind.LINK, "example.com/a…", "https://example.com/a")))))
        assertTrue(ThreadsFeedOptions.hasLink(post("3").copy(text = "see HTTPS://example.com")))
        assertEquals(false, ThreadsFeedOptions.hasLink(post("4")))
    }

    @Test
    fun maxPostsPerAccountCapsLoudAccountsInOrderAndResets() {
        val options = ThreadsFeedOptions(maxPostsPerAccount = 2)
        assertEquals(1, options.activeCount)
        assertTrue(options.resettable)
        assertEquals(options, ThreadsFeedOptions.decode(options.encode()))

        val posts = listOf(
            post("1", handle = "alice"),
            post("2", handle = "alice"),
            post("3", handle = "bob"),
            post("4", handle = "alice"),
            post("5", handle = "charlie").repostedBy("rp1", "bob", "Bob"),
            post("6", handle = "dave").repostedBy("rp2", "bob", "Bob"),
        )
        assertEquals(listOf("1", "2", "3", "rp1"), options.shown(posts).map { it.id })
        assertEquals(0, options.reset().maxPostsPerAccount)
    }

    @Test
    fun expiringMutedWordsStopFilteringOnceTheirTimePasses() {
        val t0 = 1_700_000_000_000L
        val t1 = t0 + 10_000L
        val t2 = t0 + 20_000L
        val options = ThreadsFeedOptions()
            .muting("spoiler", expiresAt = t1, now = t0)
            .muting("forever", expiresAt = null, now = t0)

        assertEquals(options, ThreadsFeedOptions.decode(options.encode()))
        assertEquals(t1, options.expiryOf("SPOILER"))
        assertEquals(null, options.expiryOf("forever"))

        val posts = listOf(
            post("1").copy(text = "big spoiler alert"),
            post("2").copy(text = "forever mood"),
            post("3").copy(text = "plain post"),
        )
        assertEquals(listOf("3"), options.shown(posts, now = t0).map { it.id })
        assertEquals(listOf("3"), options.unmuted(posts, now = t0).map { it.id })
        assertEquals(listOf("1", "3"), options.shown(posts, now = t2).map { it.id })
        assertEquals(listOf("1", "3"), options.unmuted(posts, now = t2).map { it.id })
        assertEquals(listOf("forever"), options.pruningExpired(now = t2).mutedWords)
        assertEquals(emptyMap(), options.unmuting("spoiler").mutedWordExpiries)
    }
}
