package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A plugin's page answering the reading keys itself ([answersOwnKeys]) beside the app's lists: the Deck's columns, Home's pin. */
class OwnKeysTest {
    private class Place(column: Any?) {
        var focused = false
        val keys = OwnKeys(column, holds = { focused }, enter = { focused = true; true })
    }

    private fun deck(): Triple<DesktopActions, LazyListState, Place> {
        val actions = DesktopActions()
        val xColumn = LazyListState()
        actions.addList(xColumn, "x")
        val plugin = Place("pixiv")
        actions.addOwnKeys(plugin.keys)
        actions.takeColumns(Any()) { listOf("x", "pixiv") }
        return Triple(actions, xColumn, plugin)
    }

    @Test
    fun thePointerOverAPluginsPageSendsTheKeysThereAndNeverToTheColumnItWasOverBefore() {
        val (actions, xColumn, plugin) = deck()
        actions.point(xColumn, Offset(100f, 300f))
        assertSame(xColumn, actions.readList())
        assertNull(actions.ownKeysPlace())
        actions.pointOwnKeys(plugin.keys, Offset(700f, 300f))
        assertSame(plugin.keys, actions.ownKeysPlace())
        assertNull(actions.readList(), "a key the plugin leaves unused moves no other column")
        // Back over the X column: j and k move it again, even with the focus still in the plugin's grid.
        plugin.focused = true
        actions.point(xColumn, Offset(120f, 300f))
        assertNull(actions.ownKeysPlace())
        assertSame(xColumn, actions.readList())
    }

    @Test
    fun aMoveAListInsideThePageHadFirstLeavesTheKeysToThatList() {
        val (actions, _, plugin) = deck()
        val inside = LazyListState()
        actions.addList(inside, "pixiv")
        // The list inside had the move at the Initial pass; the page hears the same move after it.
        actions.point(inside, Offset(700f, 300f))
        actions.pointOwnKeys(plugin.keys, Offset(700f, 300f))
        assertNull(actions.ownKeysPlace())
        assertSame(inside, actions.readList())
    }

    @Test
    fun aChosenPluginColumnTakesTheKeysUnlessItShowsAListOfTheApps() {
        val (actions, xColumn, plugin) = deck()
        actions.point(xColumn, Offset(100f, 300f))
        assertTrue(actions.stepColumn(1))
        assertSame(plugin.keys, actions.ownKeysPlace())
        assertNull(actions.readList())
        val inside = LazyListState()
        actions.addList(inside, "pixiv")
        assertNull(actions.ownKeysPlace())
        assertSame(inside, actions.readList())
    }

    @Test
    fun ctrlArrowsStepFromThePluginsColumnThePointerIsOver() {
        val (actions, xColumn, plugin) = deck()
        actions.pointOwnKeys(plugin.keys, Offset(700f, 300f))
        assertTrue(actions.stepColumn(-1))
        assertSame(xColumn, actions.readList())
        assertNull(actions.ownKeysPlace())
    }

    @Test
    fun withNothingPointedThePageHoldingTheFocusTakesTheKeys() {
        val (actions, xColumn, plugin) = deck()
        assertNull(actions.ownKeysPlace())
        assertSame(xColumn, actions.readList())
        plugin.focused = true
        assertSame(plugin.keys, actions.ownKeysPlace())
        assertNull(actions.readList())
        actions.removeOwnKeys(plugin.keys)
        assertNull(actions.ownKeysPlace())
        assertSame(xColumn, actions.readList())
    }

    @Test
    fun onlyTheReadingKeysGoToThePageFirst() {
        listOf(
            DeskAction.NEXT_ITEM, DeskAction.PREVIOUS_ITEM, DeskAction.LINE_DOWN, DeskAction.SCREEN_UP, DeskAction.TO_TOP,
            DeskAction.TO_END, DeskAction.NEXT_PAGE, DeskAction.OPEN_POST, DeskAction.POST_MENU,
        ).forEach { assertTrue(DesktopKeys.ownKeysFirst(it), it.name) }
        listOf(
            DeskAction.BACK, DeskAction.REFRESH, DeskAction.NEXT_COLUMN, DeskAction.FIND, DeskAction.SHOW_KEYS, DeskAction.LEAVE_APP, DeskAction.NONE,
        ).forEach { assertFalse(DesktopKeys.ownKeysFirst(it), it.name) }
    }
}
