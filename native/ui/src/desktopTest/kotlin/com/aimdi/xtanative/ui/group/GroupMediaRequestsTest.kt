package com.aimdi.xtanative.ui.group

import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.core.feed.FeedReads
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.feed.MediaReads
import com.aimdi.xtanative.ui.media.MediaGridItems
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * What a group's Media tab costs of X's searches (fifty an account in a
 * quarter of an hour): the group's feed read by its view model, with the
 * grid's own reading ([MediaReads]) driven as the grid drives it while its
 * end stays in sight, against a stand-in for X that counts.
 */
class GroupMediaRequestsTest {
    private val base = Instant.parse("2026-11-01T00:00:00Z")
    private val members = (1..MEMBERS).map { FollowedAccount("$it", "account_%04d".format(it), "Account $it", null, verified = false, inFeed = true, followedAt = it.toLong()) }
    private val session = Session(following = members, groups = listOf(FollowGroup("g1", "Forty", members.map { it.id })))
    private val chunks = session.feedPlan("g1").chunks.size

    /**
     * X with [PAGES] pages of twenty posts for every search, the searches'
     * posts interleaved in time, and a picture on one post in [mediaEvery].
     * A search past [limitAfter] is rate limited until [resetsAt].
     */
    private inner class CountingX(private val mediaEvery: Int, private val limitAfter: Int = Int.MAX_VALUE, private val resetsAt: Long = 0) : FeedReads {
        val searches = AtomicInteger()
        private val slots = HashMap<String, Int>()

        override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
            if (searches.incrementAndGet() > limitAfter) throw XRateLimitedException(resetsAt)
            val slot = synchronized(slots) { slots.getOrPut(query) { slots.size } }
            val page = cursor?.removePrefix("p")?.toInt() ?: 0
            val author = members.first { query.contains("from:${it.screenName}") }
            val threads = (0 until 20).map { row -> thread(NEWEST - ((page * 20L + row) * chunks + slot), author) }
            return XTimelinePage(threads, "p${page + 1}".takeIf { page + 1 < PAGES }, null)
        }

        override suspend fun userPosts(userId: String, includeReplies: Boolean) = XTimelinePage(emptyList(), null, null)

        private fun thread(id: Long, by: FollowedAccount): XThread {
            val media = if (id % mediaEvery == 0L) listOf(XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/$id.jpg", 1200, 800)) else emptyList()
            return XThread(id.toString(), listOf(XPost(id.toString(), XUser(by.id, by.screenName, by.name), base.plusSeconds(id), "post $id", media = media)))
        }
    }

    private fun withFeed(x: FeedReads, test: suspend (GroupFeedViewModel) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("group-media").toFile()
        try {
            val graph = AppGraph(dir, kotlinx.coroutines.flow.flowOf(true), "test")
            graph.sessions.update { session }
            val vm = GroupFeedViewModel(graph, "g1", reads = x, sessions = FeedSessionCache())
            try {
                test(vm)
            } finally {
                vm.viewModelScope.cancel()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private suspend fun GroupFeedViewModel.until(what: (GroupFeedUi) -> Boolean): GroupFeedUi = withTimeout(20_000) { ui.first(what) }

    private fun tiles(ui: GroupFeedUi) = MediaGridItems.of(ui.run.shown.threads).size

    /**
     * The Media tab left open and not touched, as `rememberMediaReads` runs
     * it: each time no read is under way, [reads] looks at how the last one
     * ended and asks for the next while the grid's end is in sight (fewer
     * than [fills] tiles) and it does not rest. Answers the feed as it rests.
     */
    private suspend fun GroupFeedViewModel.leftOpen(reads: MediaReads, fills: Int = FILLS): GroupFeedUi {
        var now = until { it.run.answered && !it.run.refreshing }
        while (true) {
            reads.idle(tiles(now))
            val canLoadMore = now.run.shown.canLoadMore && now.run.moreProblem == null
            if (!reads.readsOn(nearEnd = tiles(now) < fills, canLoadMore)) return now
            reads.asked(tiles(now))
            val shown = now.run.shown.threads.size
            withContext(Dispatchers.Main) { loadMore() }
            now = until { !it.run.loadingMore && (it.run.shown.threads.size > shown || it.run.moreProblem != null || !it.run.shown.canLoadMore) }
        }
    }

    /** How the grid read on before: until four reads in a row brought no media, however many brought some. */
    private fun asBefore() = MediaReads(restsAfter = 4, unaskedReads = Int.MAX_VALUE)

    private fun searchesLeftOpen(mediaEvery: Int, reads: MediaReads): Pair<Int, Int> {
        val x = CountingX(mediaEvery)
        var shown = 0
        withFeed(x) { vm -> shown = tiles(vm.leftOpen(reads)) }
        return x.searches.get() to shown
    }

    @Test
    fun fortyMembersAreAFewSearchesToOpen() {
        val x = CountingX(mediaEvery = 30)
        withFeed(x) { vm -> vm.until { it.run.answered && !it.run.refreshing } }
        assertTrue(chunks in 2..3, "forty accounts with handles of twelve letters pack into $chunks searches")
        assertEquals(chunks, x.searches.get(), "a first page is one search a chunk")
    }

    @Test
    fun aMediaTabLeftOpenOverAFeedWithFewPicturesStopsAfterAFewSearches() {
        val (before, tilesBefore) = searchesLeftOpen(mediaEvery = 30, asBefore())
        val (after, tilesAfter) = searchesLeftOpen(mediaEvery = 30, MediaReads())
        val ceiling = chunks + MediaReads.UNASKED_READS * ROUNDS_A_READ * chunks
        assertTrue(after <= ceiling, "$after searches for $tilesAfter tiles, at most $ceiling: the first page, then ${MediaReads.UNASKED_READS} reads by itself")
        assertTrue(after < SEARCHES_A_WINDOW / 2, "$after of the $SEARCHES_A_WINDOW searches one account has in a quarter of an hour")
        assertTrue(before >= 2 * after, "it read on until the screen was full: $before searches for $tilesBefore tiles before, $after for $tilesAfter now")
    }

    @Test
    fun aMediaTabLeftOpenOverAFeedOfWordsStopsAfterTwoReads() {
        val (before, _) = searchesLeftOpen(mediaEvery = Int.MAX_VALUE, asBefore())
        val (after, tiles) = searchesLeftOpen(mediaEvery = Int.MAX_VALUE, MediaReads())
        assertEquals(0, tiles)
        val ceiling = chunks + MediaReads.RESTS_AFTER * ROUNDS_A_READ * chunks
        assertTrue(after <= ceiling, "$after searches, at most $ceiling")
        assertTrue(before > after, "$before searches before, $after now")
    }

    @Test
    fun aMediaTabWhoseFirstPageFillsTheScreenReadsNothingMore() {
        val (searches, tiles) = searchesLeftOpen(mediaEvery = 1, MediaReads())
        assertTrue(tiles >= FILLS)
        assertEquals(chunks, searches, "nothing is read while the grid's end is out of sight")
    }

    @Test
    fun theReaderGoingOnReadsTheRestSoNoPostIsLost() {
        val x = CountingX(mediaEvery = 30)
        withFeed(x) { vm ->
            val reads = MediaReads()
            var now = vm.leftOpen(reads)
            var presses = 0
            while (now.run.shown.canLoadMore && presses < 200) {
                // "Show more", or a scroll: the grid reads on for the reader.
                reads.goOn()
                now = vm.leftOpen(reads, fills = Int.MAX_VALUE)
                presses++
            }
            assertEquals(chunks * PAGES * 20, now.run.shown.threads.size, "every post of every page is in the feed in the end")
            assertEquals(chunks * PAGES, x.searches.get(), "and each page was read once")
        }
    }

    @Test
    fun aRateLimitStopsTheGridAndSaysWhenItEnds() {
        val resetsAt = System.currentTimeMillis() + 600_000
        val x = CountingX(mediaEvery = 30, limitAfter = chunks, resetsAt = resetsAt)
        withFeed(x) { vm ->
            val rested = vm.leftOpen(MediaReads())
            assertEquals(Problem.RateLimitedUntil(resetsAt), rested.run.moreProblem, "the foot counts down to X's reset")
            val asked = x.searches.get()
            assertEquals(2 * chunks, asked, "each chunk met the limit once")
            assertEquals(rested.run.shown.threads.size, vm.leftOpen(MediaReads()).run.shown.threads.size)
            assertEquals(asked, x.searches.get(), "and the grid asks no more while the foot says why")
        }
    }

    private companion object {
        const val MEMBERS = 40
        const val PAGES = 40

        /** The newest post's id; the rest count down from it. */
        const val NEWEST = 1_000_000L

        /** Tiles that put the grid's end out of sight: a screen of them and the rows read ahead. */
        const val FILLS = 27

        /** The searches a chunk gets in one read of this feed: its pages interleave, so a page of twenty takes at most two rounds. */
        const val ROUNDS_A_READ = 2

        const val SEARCHES_A_WINDOW = 50
    }
}
