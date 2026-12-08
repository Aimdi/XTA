package com.aimdi.xtanative.core.feed

import com.aimdi.xtanative.core.feed.Posts.ids
import com.aimdi.xtanative.core.feed.Posts.page
import com.aimdi.xtanative.core.feed.Posts.post
import com.aimdi.xtanative.core.feed.Posts.thread
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** The merged timeline's loads stopped halfway, partial answers and the retry count. */
class MergedTimelineTest {
    private class Source(val key: String, var answer: suspend (String?) -> XTimelinePage) {
        val reads = ArrayList<String?>()
        val timeline = TimelineSource(key) { cursor -> synchronized(reads) { reads += cursor }; answer(cursor) }
    }

    @Test
    fun theRetryCountKeepsSourcesThatFailedInAnEarlierLoad() = runBlocking {
        val a = Source("a") { cursor -> if (cursor == null) page(thread(100), thread(90), next = "a2") else page(thread(80), next = "a3") }
        val b = Source("b") { throw IOException("offline") }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline))
        timeline.first()
        assertEquals(1, timeline.progress.value.failed)
        timeline.more()
        assertEquals(1, timeline.progress.value.failed, "a later page that read only a still leaves b to retry")
        assertTrue(timeline.progress.value.canRetry)
    }

    @Test
    fun aFirstPageStoppedHalfwayReadsOnlyTheSourcesThatHadNotAnswered() = runBlocking {
        val bAsked = CompletableDeferred<Unit>()
        val never = CompletableDeferred<XTimelinePage>()
        val a = Source("a") { page(thread(100, by = "a"), next = null) }
        val b = Source("b") { bAsked.complete(Unit); never.await() }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline))
        val load = launch { timeline.first() }
        bAsked.await()
        while (synchronized(a.reads) { a.reads.isEmpty() }) kotlinx.coroutines.yield()
        load.cancelAndJoin()

        b.answer = { page(thread(95, by = "b"), next = null) }
        val resumed = timeline.resumeFirst()!!
        assertEquals(listOf("100", "95"), ids(resumed.threads), "what a brought before stays")
        assertEquals(1, a.reads.size, "a is not asked again")
        assertEquals(2, b.reads.size)
        assertNull(timeline.resumeFirst(), "once ended there is nothing to resume")
    }

    @Test
    fun aFirstPageStoppedLongAgoIsReadAgainFromTheTop() = runBlocking {
        var now = 0L
        val asked = CompletableDeferred<Unit>()
        val never = CompletableDeferred<XTimelinePage>()
        val a = Source("a") { asked.complete(Unit); never.await() }
        val timeline = MergedTimeline(listOf(a.timeline), clock = { now })
        val load = launch { timeline.first() }
        asked.await()
        load.cancelAndJoin()
        now += RESUME_MILLIS
        assertNull(timeline.resumeFirst())
    }

    @Test
    fun aFailureInAStoppedLoadIsKeptForTheResumedOne() = runBlocking {
        val bAsked = CompletableDeferred<Unit>()
        val never = CompletableDeferred<XTimelinePage>()
        val failure = IOException("offline")
        val a = Source("a") { throw failure }
        val b = Source("b") { bAsked.complete(Unit); never.await() }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline))
        val load = launch { timeline.first() }
        bAsked.await()
        while (synchronized(a.reads) { a.reads.isEmpty() }) kotlinx.coroutines.yield()
        load.cancelAndJoin()

        b.answer = { page(thread(95, by = "b"), next = null) }
        val resumed = timeline.resumeFirst()!!
        assertSame(failure, resumed.failures.single())
        assertEquals(1, a.reads.size)
        assertEquals(1, timeline.progress.value.failed)
    }

    @Test
    fun aPartialAnswerIsShownAndItsSourceStaysFailed() = runBlocking {
        val cause = IOException("half")
        val a = Source("a") { page(thread(100, by = "a"), next = null) }
        val b = Source("b") { throw PartialReadException(listOf(thread(99, by = "b")), cause) }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline))
        val first = timeline.first()
        assertEquals(listOf("100", "99"), ids(first.threads))
        assertIs<IOException>(first.failures.single())
        assertTrue(timeline.state().chunks[1].failed)
        assertEquals(1, timeline.progress.value.failed)
    }

    @Test
    fun anEmptyPageWithAFreshCursorIsSteppedPastInsteadOfEndingTheSource() = runBlocking {
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> page(thread(100), next = "c2")
                "c2" -> XTimelinePage(emptyList(), bottomCursor = "c3", topCursor = null)
                "c3" -> page(thread(80), next = "c4")
                else -> page()
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline), pageSize = 1)
        assertEquals(listOf("100"), ids(timeline.first().threads))
        val next = timeline.more()
        assertEquals(listOf("80"), ids(next.threads))
        assertTrue(next.hasMore)
        assertEquals(listOf(null, "c2", "c3"), a.reads)
    }

    @Test
    fun aRepeatedCursorEndsTheSource() = runBlocking {
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> page(thread(100), next = "same")
                else -> page(thread(100), next = "same")
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline), pageSize = 1)
        timeline.first()
        val next = timeline.more()
        assertEquals(false, next.hasMore)
        assertEquals(listOf(null, "same"), a.reads)
    }

    @Test
    fun aFreshReplyToAnOldConversationDoesNotDragDownPageWatermarks() = runBlocking {
        val freshReply = XThread("10", listOf(post(200, by = "a")))
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> page(thread(210, by = "a"), freshReply, thread(190, by = "a"), next = "a2")
                "a2" -> page(thread(180, by = "a"), thread(170, by = "a"), next = null)
                else -> page()
            }
        }
        val b = Source("b") { cursor ->
            when (cursor) {
                null -> page(thread(205, by = "b"), thread(160, by = "b"), next = "b2")
                "b2" -> page(thread(140, by = "b"), next = null)
                else -> page()
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline), concurrency = 1, pageSize = 2)
        assertEquals(listOf("210", "205", "10", "190"), ids(timeline.first().threads))
        assertEquals(190L, timeline.state().chunks[0].oldest, "watermark uses post id 200 rather than conversation id 10")
        val more = timeline.more()
        assertEquals(listOf("180", "170", "160"), ids(more.threads), "a is read before b so 180 and 170 appear above 160")
        assertEquals(listOf(null, "a2"), a.reads)
        assertEquals(listOf<String?>(null), b.reads)

        val pinnedAndMonotonic = Source("p") { cursor ->
            when (cursor) {
                null -> XTimelinePage(listOf(thread(5), thread(190)), bottomCursor = "p2", topCursor = null, pinnedIds = setOf("5"))
                "p2" -> page(thread(200), next = "p3")
                else -> page()
            }
        }
        val monoTimeline = MergedTimeline(listOf(pinnedAndMonotonic.timeline), pageSize = 1)
        monoTimeline.first()
        assertEquals(190L, monoTimeline.state().chunks.single().oldest, "pinned thread 5 is ignored for watermark")
        monoTimeline.more()
        assertEquals(190L, monoTimeline.state().chunks.single().oldest, "watermark moves monotonically downward")

        val newerSource = Source("n") { cursor ->
            when (cursor) {
                null -> page(thread(210), XThread("10", listOf(post(200))), thread(190), next = "n2")
                "n2" -> page(thread(180), thread(140), next = "n3")
                else -> page()
            }
        }
        val newerTimeline = MergedTimeline(listOf(newerSource.timeline))
        val fresh = newerTimeline.newer(than = 150)
        assertTrue(fresh.bridged)
        assertEquals(listOf("210", "10", "190", "180"), ids(fresh.threads))
        assertEquals(listOf(null, "n2"), newerSource.reads, "newer() advances past page 1 instead of stopping on conversation id 10")
    }

    @Test
    fun newerStopsCleanlyWhenTheCursorRepeats() = runBlocking {
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> page(thread(200), next = "same")
                else -> page(thread(190), next = "same")
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline))
        val fresh = timeline.newer(than = 100)
        assertTrue(fresh.bridged)
        assertEquals(listOf("200", "190"), ids(fresh.threads))
        assertEquals(listOf(null, "same"), a.reads)
    }

    @Test
    fun newerStepsPastAnEmptyFilteredPageWithAFreshCursor() = runBlocking {
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> XTimelinePage(emptyList(), bottomCursor = "c2", topCursor = null)
                "c2" -> page(thread(180), thread(140), next = "c3")
                else -> page()
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline))
        val fresh = timeline.newer(than = 150)
        assertTrue(fresh.bridged)
        assertEquals(listOf("180"), ids(fresh.threads))
        assertEquals(listOf(null, "c2"), a.reads)
    }

    @Test
    fun tryingAgainReadsOnInTheOtherSourcesWhenTheFailedOneFailsAgain() = runBlocking {
        val a = Source("a") { cursor -> if (cursor == null) page(thread(100), thread(96), next = "a2") else throw IllegalStateException("X keeps failing this page") }
        // b's next five pages hold nothing the feed wants; the sixth does.
        val b = Source("b") { cursor ->
            when (cursor) {
                null -> page(thread(105, by = "b"), thread(95, by = "x"), next = "b2")
                "b7" -> page(thread(60, by = "b"), next = null)
                else -> cursor.removePrefix("b").toInt().let { page(thread(90L - it, by = "x"), next = "b${it + 1}") }
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline), wanted = { it.posts.first().author.id != "x" })
        assertEquals(listOf("105", "100", "96"), ids(timeline.first().threads))

        val failed = timeline.more()
        assertTrue(failed.threads.isEmpty())
        assertEquals(1, failed.failures.size)
        assertTrue(failed.hasMore, "b can still read on")

        val again = timeline.moreAfterFailure()
        assertEquals(listOf("60"), ids(again.threads), "a failing again does not hold b back")
        assertTrue(again.failures.isNotEmpty(), "a's failure is still said")
        assertEquals(listOf(null, "a2", "a2"), a.reads, "a was read again from where it failed")
    }

    @Test
    fun tryingAgainSaysTheFailureWhenNothingElseCanReadOn() = runBlocking {
        val a = Source("a") { cursor -> if (cursor == null) page(thread(100), next = "a2") else throw IOException("offline") }
        val timeline = MergedTimeline(listOf(a.timeline))
        timeline.first()
        assertTrue(timeline.more().threads.isEmpty())
        val again = timeline.moreAfterFailure()
        assertTrue(again.threads.isEmpty())
        assertIs<IOException>(again.failures.single())
        assertEquals(listOf(null, "a2", "a2"), a.reads)

        a.answer = { page(thread(80), next = null) }
        assertEquals(listOf("80"), ids(timeline.moreAfterFailure().threads), "once X answers, the page it failed on is read")
        assertEquals("a2", a.reads.last())
    }

    @Test
    fun aReadOfTheNewerPostsKeepsTheCountOfSourcesThatFailedFurtherDown() = runBlocking {
        val a = Source("a") { cursor -> if (cursor == null) page(thread(100), next = "a2") else throw IOException("offline") }
        val timeline = MergedTimeline(listOf(a.timeline))
        timeline.first()
        timeline.more()
        assertEquals(1, timeline.progress.value.failed)
        assertTrue(timeline.newer(than = 100).failures.isEmpty())
        assertEquals(1, timeline.progress.value.failed, "a's page further down is still to retry")
    }

    @Test
    fun aFeedThatEndsWhileASourceIsStillFailedSaysSo() = runBlocking<Unit> {
        val a = Source("a") { cursor -> if (cursor == null) page(thread(100), thread(96), next = "a2") else throw IOException("offline") }
        val b = Source("b") { cursor ->
            when (cursor) {
                null -> page(thread(105, by = "b"), thread(95, by = "b"), next = "b2")
                "b2" -> page(thread(80, by = "b"), next = "b3")
                else -> page(thread(70, by = "b"), next = null)
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline), pageSize = 1)
        timeline.first()
        val next = timeline.more()
        assertEquals(listOf("95"), ids(next.threads), "reads only blocking source a, unlocking b's buffered 95 without wasting a read on b")
        assertTrue(next.hasMore)
        val second = timeline.more()
        assertEquals(listOf("80"), ids(second.threads))
        assertTrue(second.hasMore)
        val last = timeline.more()
        assertEquals(listOf("70"), ids(last.threads))
        assertFalse(last.hasMore)
        assertIs<IOException>(last.failures.single(), "the feed stops for want of a, not because it ran out")
    }

    @Test
    fun moreReadsOnlySourcesBlockingBufferedPostsInsteadOfWastingFullConcurrency() = runBlocking {
        // Source a is hyperactive (oldest=1000); b, c, d already reached 500 with plenty of buffered posts between 990 and 900.
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> page(thread(1010, by = "a"), thread(1000, by = "a"), next = "a2")
                "a2" -> page(thread(960, by = "a"), thread(900, by = "a"), next = "a3")
                else -> page()
            }
        }
        val b = Source("b") { cursor ->
            when (cursor) {
                null -> page(thread(995, by = "b"), thread(980, by = "b"), thread(500, by = "b"), next = "b2")
                else -> page(thread(400, by = "b"), next = null)
            }
        }
        val c = Source("c") { cursor ->
            when (cursor) {
                null -> page(thread(990, by = "c"), thread(975, by = "c"), thread(500, by = "c"), next = "c2")
                else -> page(thread(400, by = "c"), next = null)
            }
        }
        val d = Source("d") { cursor ->
            when (cursor) {
                null -> page(thread(985, by = "d"), thread(970, by = "d"), thread(500, by = "d"), next = "d2")
                else -> page(thread(400, by = "d"), next = null)
            }
        }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline, c.timeline, d.timeline), concurrency = 4, pageSize = 4)
        assertEquals(listOf("1010", "1000"), ids(timeline.first().threads))

        val more = timeline.more()
        assertEquals(listOf("995", "990", "985", "980", "975", "970", "960", "900"), ids(more.threads))
        assertEquals(listOf(null, "a2"), a.reads, "only the blocking busy source a was advanced")
        assertEquals(listOf<String?>(null), b.reads, "slower source b was not wasted")
        assertEquals(listOf<String?>(null), c.reads, "slower source c was not wasted")
        assertEquals(listOf<String?>(null), d.reads, "slower source d was not wasted")
    }

    @Test
    fun aPinnedOnlyFirstPageDoesNotDeadlockDrain() = runBlocking {
        val a = Source("a") { cursor ->
            when (cursor) {
                null -> XTimelinePage(listOf(thread(5, by = "a")), bottomCursor = "a2", topCursor = null, pinnedIds = setOf("5"))
                "a2" -> page(thread(90, by = "a"), next = "a3")
                else -> page()
            }
        }
        val b = Source("b") { page(thread(100, by = "b"), next = "b2") }
        val timeline = MergedTimeline(listOf(a.timeline, b.timeline), pageSize = 2)
        val first = timeline.first()
        assertEquals(listOf("100"), ids(first.threads), "stepping past the pinned-only page sets a's watermark and unblocks b")
        assertEquals(90L, timeline.state().chunks[0].oldest)
        assertEquals(listOf(null, "a2"), a.reads)
    }

    @Test
    fun newerRecoversASourceWhoseInitialPageFailedWithoutClippingAtAnotherSourcesMax() = runBlocking {
        val a = Source("a") { page(thread(200, by = "a"), next = "a2") }
        var bFails = true
        val b = Source("b") {
            if (bFails) throw IOException("offline")
            page(thread(150, by = "b"), next = "b2")
        }
        val firstTimeline = MergedTimeline(listOf(a.timeline, b.timeline))
        val first = firstTimeline.first()
        assertEquals(listOf("200"), ids(first.threads))
        val savedState = firstTimeline.state()

        bFails = false
        val reopened = MergedTimeline(listOf(a.timeline, b.timeline))
        assertTrue(reopened.restore(savedState, ids(first.threads)))
        val fresh = reopened.newer(than = 200, pagesPerChunk = 1)
        assertEquals(listOf("150"), ids(fresh.threads), "failed chunk b's post 150 is recovered instead of clipped at a's 200")
        assertTrue(fresh.failures.isEmpty())
        assertFalse(reopened.state().chunks[1].failed)
        assertEquals("b2", reopened.state().chunks[1].cursor)
    }
}
