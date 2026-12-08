package com.aimdi.xtanative.ui.group

import com.aimdi.xtanative.core.feed.FeedProgress
import com.aimdi.xtanative.core.feed.FeedState
import com.aimdi.xtanative.core.x.XNoWorkingAccountException
import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.data.Problem
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The word over a feed some of whose X sources failed: what it names, what it offers, and when it goes. */
class PartialReadTest {
    private val someFailed = FeedProgress(answered = 3, total = 3, failed = 1)

    @Test
    fun aLoadsFailuresAreNamedAndSaidAfresh() {
        assertEquals(PartialRead(Problem.Offline), PartialRead.after(listOf(IOException("gone"))))
        assertEquals(PartialRead(), PartialRead.after(emptyList()), "a retry that brought them all leaves nothing to say")
        assertFalse(PartialRead.after(listOf(IOException("again"))).dismissed, "a retry that failed again says so, though the first word was closed")
    }

    @Test
    fun aLaterPageKeepsTheWordUnlessItFailedItself() {
        val closed = PartialRead(Problem.Offline, dismissed = true)
        assertEquals(closed, closed.afterMore(emptyList()))
        assertEquals(PartialRead(Problem.NoWorkingAccount), closed.afterMore(listOf(XNoWorkingAccountException())))
    }

    @Test
    fun closedItNoLongerShows() {
        val run = FeedRun(partial = PartialRead(Problem.Offline))
        assertTrue(GroupFeedRules.offersRetryPill(someFailed, run))
        assertFalse(GroupFeedRules.offersRetryPill(someFailed, run.copy(partial = run.partial.closed())))
    }

    @Test
    fun itDoesNotFloatOverPostsTheReaderScrolledTo() {
        assertFalse(GroupFeedRules.offersRetryPill(someFailed, FeedRun(), atTop = false))
    }

    @Test
    fun scrollingOnTakesItAwayOnceItWasSeen() {
        val said = PartialRead(Problem.Offline)
        assertTrue(said.afterLeavingTop(offered = true).dismissed, "seen at the top, it does not wait there for the reader's return")
        assertFalse(said.afterLeavingTop(offered = false).dismissed, "one that came while they read further down is still to be seen")
    }

    @Test
    fun aRetryIsOfferedOnlyWhereItCanHelp() {
        assertEquals(PartialAction.RETRY, PartialAction.of(null))
        assertEquals(PartialAction.RETRY, PartialAction.of(Problem.Offline))
        assertEquals(PartialAction.RETRY, PartialAction.of(Problem.of(XRateLimitedException(5L))), "its button waits for the reset")
        assertEquals(PartialAction.SIGN_IN, PartialAction.of(Problem.NoWorkingAccount))
        assertEquals(PartialAction.SIGN_IN, PartialAction.of(Problem.Refused(401)))
        assertEquals(PartialAction.EXPLAIN, PartialAction.of(Problem.Refused(401), canSignIn = false))
        assertEquals(PartialAction.EXPLAIN, PartialAction.of(Problem.EndpointRefused))
        assertEquals(PartialAction.EXPLAIN, PartialAction.of(Problem.Refused(403)))
    }

    @Test
    fun aFeedKeptForTheVisitKeepsWhatWasSaid() {
        val closed = PartialRead(Problem.Offline, dismissed = true)
        val kept = KeptFeed("key", FeedState(emptyList()), FeedShown(), savedAt = null, partial = closed)
        assertFalse(GroupFeedRules.offersRetryPill(someFailed, FeedRun(partial = kept.partial)), "a word the reader closed does not come back with the feed")
        assertEquals(PartialRead(), KeptFeed("key", FeedState(emptyList()), FeedShown(), savedAt = null).partial)
    }
}
