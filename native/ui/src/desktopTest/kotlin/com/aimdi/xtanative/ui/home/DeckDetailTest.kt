package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import com.aimdi.xtanative.ui.feed.FeedTrail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The Deck's detail column: a post opened from a column's feed walking on through it in its own place. */
class DeckDetailTest {
    private fun trail(ids: List<String>, reached: MutableList<String> = mutableListOf()) =
        FeedTrail(MutableStateFlow(ids), { ids }, reached = { reached += it })

    @Test
    fun aStepTakesTheShownPostsPlaceAndTellsTheFeed() {
        val reached = mutableListOf<String>()
        val feed = trail(listOf("1", "2", "3"), reached)
        val detail = DeckDetail()
        detail.show(DeckPage.Profile("someone", null))
        detail.show(DeckPage.Post("2", feed))
        detail.step("3")
        assertEquals(listOf(DeckPage.Profile("someone", null), DeckPage.Post("3", feed)), detail.pages.toList(), "stepped in place, not stacked")
        assertEquals(listOf("3"), reached, "the column is told, so it shows the post")
        detail.back()
        assertEquals(listOf<DeckPage>(DeckPage.Profile("someone", null)), detail.pages.toList(), "back leads to what was open before the steps")
    }

    @Test
    fun aPostFromNoFeedOrAProfileDoesNotStep() {
        val detail = DeckDetail()
        detail.show(DeckPage.Post("9"))
        detail.step("10")
        assertEquals(listOf<DeckPage>(DeckPage.Post("9")), detail.pages.toList(), "a reply or a quote opened in the detail has no trail")
        detail.show(DeckPage.Profile("someone", null))
        detail.step("10")
        assertEquals(DeckPage.Profile("someone", null), detail.pages.last())
        DeckDetail().step("1")
    }

    @Test
    fun aStepToThePostShownChangesNothing() {
        val reached = mutableListOf<String>()
        val feed = trail(listOf("1", "2"), reached)
        val detail = DeckDetail()
        detail.show(DeckPage.Post("1", feed))
        detail.step("1")
        assertEquals(listOf<DeckPage>(DeckPage.Post("1", feed)), detail.pages.toList())
        assertEquals(emptyList(), reached, "a double tap that lands on the same post tells the feed nothing more")
    }

    @Test
    fun theColumnReadIsTheDetailOnceOpenedUntilThePointerGoesElsewhere() {
        val actions = DesktopActions()
        val column = LazyListState()
        actions.addList(column, "x")
        var detailOpen = false
        actions.takeColumns(Any()) { listOf("x") + listOfNotNull("detail".takeIf { detailOpen }) }
        actions.point(column, Offset(100f, 300f))
        assertEquals("x", actions.readColumn())
        detailOpen = true
        actions.readOpened("detail")
        assertEquals("detail", actions.readColumn(), "read before the post's list is shown, so ← and → step at once")
        val post = LazyListState()
        actions.addList(post, "detail")
        actions.point(column, Offset(120f, 300f))
        assertEquals("x", actions.readColumn(), "the pointer over a column: the arrows leave the detail alone")
        actions.point(post, Offset(700f, 300f))
        assertEquals("detail", actions.readColumn())
        actions.stepColumn(-1)
        assertEquals("x", actions.readColumn(), "Ctrl+← chose the column")
        actions.stepColumn(1)
        assertEquals("detail", actions.readColumn())
        actions.removeList(post)
        detailOpen = false
        assertSame(column, actions.readList())
        assertEquals("x", actions.readColumn(), "the detail closed counts as read no more")
    }

    @Test
    fun aPageWithoutColumnsReadsNone() {
        val actions = DesktopActions()
        actions.addList(LazyListState())
        assertNull(actions.readColumn())
    }

    @Test
    fun aPageReplacedOrGoneBackFromLetsGoAndThoseBelowStay() {
        val shown = mapOf(1 to "1:A", 2 to "2:B", 3 to "3:C")
        // Back from C to B: only C is gone.
        assertEquals(listOf("3:C"), DetailPages.gone(shown, 2, "2:B"))
        // A step at 2 replacing B, with C gone back from before.
        assertEquals(listOf("2:B", "3:C"), DetailPages.gone(shown, 2, "2:D"))
        // The same page shown again lets nothing go.
        assertEquals(emptyList(), DetailPages.gone(mapOf(1 to "1:A"), 1, "1:A"))
    }
}
