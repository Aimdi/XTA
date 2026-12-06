package com.aimdi.xtanative.networks.ehviewer

import com.aimdi.xtanative.networks.Page
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** XTA's EhFeedStore, which the home tabs and every search read their lists through. */
class EhFeedTest {
    private fun gallery(gid: Long) = EhGallery(gid = gid, token = "t$gid", title = "G$gid")

    private val EhFeed.gids get() = state.value.galleries.map { it.gid }

    @Test
    fun refreshReadsTheFirstPageAndLoadMoreFollowsEachNextLinkToTheLast() = runBlocking<Unit> {
        val asked = mutableListOf<String?>()
        val feed = EhFeed { next ->
            asked += next
            when (next) {
                null -> Page(listOf(gallery(1), gallery(2)), "https://e-hentai.org/?next=2")
                else -> Page(listOf(gallery(3)), null)
            }
        }

        feed.refresh()
        assertEquals(listOf(1L, 2L), feed.gids)
        assertTrue(feed.state.value.hasMore)

        feed.loadMore()
        assertEquals(listOf(1L, 2L, 3L), feed.gids)
        assertFalse(feed.state.value.hasMore)

        feed.loadMore()
        assertEquals(listOf(null, "https://e-hentai.org/?next=2"), asked, "nothing is read past the last page")
    }

    @Test
    fun aFailedLoadMoreKeepsWhatIsShownAndIsTriedAgain() = runBlocking<Unit> {
        var failing = true
        val feed = EhFeed { next ->
            when {
                next == null -> Page(listOf(gallery(1)), "n2")
                failing -> throw IOException("dropped")
                else -> Page(listOf(gallery(2)), null)
            }
        }
        feed.refresh()

        feed.loadMore()
        assertEquals(listOf(1L), feed.gids)
        assertFalse(feed.state.value.loadingMore)
        assertNull(feed.state.value.error)

        failing = false
        feed.loadMore()
        assertEquals(listOf(1L, 2L), feed.gids)
    }

    @Test
    fun aFailedRefreshKeepsItsErrorUntilOneSucceeds() = runBlocking<Unit> {
        var failing = true
        val feed = EhFeed { if (failing) throw EhException(EhErrorKind.BANNED, "banned") else Page(listOf(gallery(1)), null) }

        feed.refresh()
        assertEquals(EhErrorKind.BANNED, EhErrorKind.of(assertIs<EhException>(feed.state.value.error)))
        assertFalse(feed.state.value.loading)
        feed.loadMore()
        assertTrue(feed.gids.isEmpty(), "without a first page there is no next one")

        failing = false
        feed.refresh()
        assertNull(feed.state.value.error)
        assertEquals(listOf(1L), feed.gids)
    }

    /** A read that waits for its answer, each one kept in [answers] in the order asked. */
    private fun waiting(answers: MutableList<CompletableDeferred<Page<EhGallery>>>) =
        EhFeed { CompletableDeferred<Page<EhGallery>>().also { answers += it }.await() }

    @Test
    fun aRefreshOvertakenByANewerOneChangesNothingWhenItAnswersLate() = runBlocking<Unit> {
        val answers = mutableListOf<CompletableDeferred<Page<EhGallery>>>()
        val feed = waiting(answers)
        val older = launch(start = CoroutineStart.UNDISPATCHED) { feed.refresh() }
        val newer = launch(start = CoroutineStart.UNDISPATCHED) { feed.refresh() }

        answers[1].complete(Page(listOf(gallery(2)), null))
        newer.join()
        answers[0].complete(Page(listOf(gallery(1)), "n2"))
        older.join()

        assertEquals(listOf(2L), feed.gids, "the toplist shows the window chosen last")
        assertFalse(feed.state.value.hasMore)
        assertFalse(feed.state.value.loading)
    }

    @Test
    fun aRefreshCancelledWhileANewerOneReadsLeavesItLoading() = runBlocking<Unit> {
        val answers = mutableListOf<CompletableDeferred<Page<EhGallery>>>()
        val feed = waiting(answers)
        val older = launch(start = CoroutineStart.UNDISPATCHED) { feed.refresh() }
        val newer = launch(start = CoroutineStart.UNDISPATCHED) { feed.refresh() }

        older.cancel()
        older.join()
        assertTrue(feed.state.value.loading, "the newer read is still on its way")

        answers[1].complete(Page(listOf(gallery(2)), null))
        newer.join()
        assertEquals(listOf(2L), feed.gids)
        assertFalse(feed.state.value.loading)
    }

    @Test
    fun aNextPageAskedForBeforeTheListWasReadAgainIsNotAddedToIt() = runBlocking<Unit> {
        var first = 1L
        val more = CompletableDeferred<Page<EhGallery>>()
        val feed = EhFeed { next -> if (next == null) Page(listOf(gallery(first)), "n2") else more.await() }
        feed.refresh()
        val loading = launch(start = CoroutineStart.UNDISPATCHED) { feed.loadMore() }

        first = 5
        feed.refresh()
        more.complete(Page(listOf(gallery(2)), null))
        loading.join()

        assertEquals(listOf(5L), feed.gids)
        assertTrue(feed.state.value.hasMore, "the list read again keeps its own next page")
        assertFalse(feed.state.value.loadingMore)
    }
}
