package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.feed.FeedSettings
import com.aimdi.xtanative.core.feed.FeedSort
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.data.SessionStore
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.AccountPrefs
import com.aimdi.xtanative.store.settings.HomePrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.SettingsStore
import java.io.File
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** XTA's home feed accounts sheet (lib/home/home_filter_sheet.dart, home_account_filter.dart, home_group_filter.dart). */
class HomeFilterTest {
    private val accounts = listOf(XAccount("1", "one", emptyMap()), XAccount("2", "two", emptyMap()))
    private val groups = listOf(FollowGroup("g1", "One", listOf("10")), FollowGroup("g2", "Two", listOf("20")))

    @Test
    fun theDraftTogglesOnlyAndResets() {
        val draft = HomeFilterDraft().toggled(groups = false, "1", on = false).toggled(groups = true, "g2", on = false)
        assertEquals(setOf("1"), draft.accountsOff)
        assertEquals(setOf("g2"), draft.groupsOff)
        assertEquals(setOf("1"), draft.only(groups = false, "2", listOf("1", "2")).accountsOff)
        assertEquals(setOf("g1"), draft.only(groups = true, "g2", listOf("g1", "g2")).groupsOff)
        assertEquals(1, draft.active(groups = false, listOf("1", "2")))
        assertEquals(HomeFilterDraft(), HomeFilterDraft.NONE_OFF)
        assertEquals(emptySet(), draft.toggled(groups = false, "1", on = true).accountsOff)
    }

    @Test
    fun allAccountsOffCannotBeApplied() {
        val ids = accounts.map { it.id }
        assertTrue(HomeFilterDraft().keepsAnAccount(ids))
        assertFalse(HomeFilterDraft().selecting(groups = false, ids.toSet()).keepsAnAccount(ids))
        assertTrue(HomeFilterDraft(accountsOff = setOf("1")).keepsAnAccount(ids))
        assertTrue(HomeFilterDraft(accountsOff = setOf("1")).keepsAnAccount(emptyList()))
    }

    @Test
    fun theFilterIsKeptInTheSettingsAndTheSession() {
        val session = Session(accounts = accounts, groups = groups, offFollowing = setOf("g1"))
        val draft = HomeFilterDraft(accountsOff = setOf("2"), groupsOff = setOf("g2"))
        val settings = HomeFilter.applied(Settings(), draft)
        assertEquals(listOf("2"), settings[AccountPrefs.disabledAccountIds])
        assertEquals(listOf("g2"), settings[HomePrefs.followingHiddenGroupIds])
        assertEquals(setOf("g2"), HomeFilter.applied(session, draft).offFollowing)
        assertEquals(draft, HomeFilter.draftOf(HomeFilter.applied(session, draft), settings))
    }

    @Test
    fun theButtonCountsWhatIsOffAndStillThere() {
        val draft = HomeFilterDraft(accountsOff = setOf("2", "gone"), groupsOff = setOf("g1", "old"))
        assertEquals(2, HomeFilter.turnedOff(draft, accounts, groups))
        assertEquals(0, HomeFilter.turnedOff(HomeFilterDraft(), accounts, groups))
    }

    @Test
    fun onlyFeedsThatKeepAPositionLightUp() {
        val session = Session(
            groups = groups,
            feeds = mapOf("g1" to FeedSettings(sort = FeedSort.POPULAR), "g2" to FeedSettings(catchUp = true)),
        )
        assertTrue(HomeUnread.tracks(session, HomeTab.Following, readingPosition = true))
        assertFalse(HomeUnread.tracks(session, HomeTab.Following, readingPosition = false))
        assertFalse(HomeUnread.tracks(session, HomeTab.Group("g1", "One"), readingPosition = true))
        assertTrue(HomeUnread.tracks(session, HomeTab.Group("g2", "Two"), readingPosition = false))
        assertTrue(HomeUnread.tracks(session, HomeTab.ForYou, readingPosition = true), "For you keeps its place as XTA's does")
        assertFalse(HomeUnread.tracks(session, HomeTab.ForYou, readingPosition = false))
        assertFalse(HomeUnread.tracks(session, HomeTab.Network("reddit"), readingPosition = true))
        assertEquals(listOf("following", "for_you", "group:g1", "group:g2"), HomeUnread.feeds(session).map { it.key })
        assertEquals("for_you", HomeUnread.feedKey(HomeTab.ForYou))
    }

    @Test
    fun anApplyCancelledAsHomeClosesLandsInTheSettingsAndTheSessionBoth() {
        // A write the disk ends before the apply waits for it comes back without a step of its own, and the
        // apply can then end within one step, Home never closing on it: such a try proves nothing and is made again.
        val closed = (1..TRIES).any { applyClosingHome() }
        assertTrue(closed, "Home closed while the filter was being applied")
    }

    /** Applies the filter and closes Home as soon as the settings are on the disk; false when it ended before that. */
    private fun applyClosingHome(): Boolean {
        val folder = Files.createTempDirectory("home-filter").toFile()
        try {
            val settings = SettingsStore(StoreDir(folder))
            val sessions = SessionStore(File(folder, "session.json"), Session(accounts = accounts, groups = groups))
            runBlocking { settings.load() }
            val settingsFile = File(folder, "settings.json")
            val steps = Steps()
            val home = CoroutineScope(steps).launch { HomeFilter.apply(settings, sessions, HomeFilterDraft(accountsOff = setOf("2"), groupsOff = setOf("g2"))) }
            // Home closes as soon as the settings are on the disk: the step that comes back from that write is run cancelled.
            var closed = false
            val until = System.currentTimeMillis() + 10_000
            while (!home.isCompleted && System.currentTimeMillis() < until) {
                val step = steps.next() ?: continue
                if (!closed && settingsFile.isFile && "home.feed_disabled_account_ids" in settingsFile.readText()) {
                    home.cancel()
                    closed = true
                }
                step.run()
            }
            assertTrue(home.isCompleted, "the apply ended")
            runBlocking {
                assertEquals(listOf("2"), settings.load()[AccountPrefs.disabledAccountIds])
                assertEquals(setOf("g2"), sessions.load().offFollowing, "the session too, never the settings alone")
                assertEquals(setOf("g2"), SessionStore(File(folder, "session.json")).load().offFollowing, "on the disk")
            }
            return closed
        } finally {
            folder.deleteRecursively()
        }
    }

    private companion object {
        const val TRIES = 5
    }
}

/** A dispatcher whose steps run only when the test takes them. */
private class Steps : CoroutineDispatcher() {
    private val queue = LinkedBlockingQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) = queue.put(block)

    fun next(): Runnable? = queue.poll(10, TimeUnit.MILLISECONDS)
}
