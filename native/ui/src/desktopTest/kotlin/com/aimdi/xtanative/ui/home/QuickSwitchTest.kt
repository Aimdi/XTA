package com.aimdi.xtanative.ui.home

import androidx.compose.ui.text.TextRange
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.backup.WebDavResult
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.settings_import_unsupported
import com.aimdi.xtanative.ui.generated.resources.settings_sync_conflict
import com.aimdi.xtanative.ui.generated.resources.settings_sync_insecure
import com.aimdi.xtanative.ui.generated.resources.settings_sync_network_error
import com.aimdi.xtanative.ui.generated.resources.settings_sync_not_configured
import com.aimdi.xtanative.ui.generated.resources.settings_sync_not_found
import com.aimdi.xtanative.ui.generated.resources.settings_sync_server_error
import com.aimdi.xtanative.ui.generated.resources.settings_sync_unauthorized
import com.aimdi.xtanative.ui.generated.resources.settings_sync_unsafe
import com.aimdi.xtanative.ui.generated.resources.settings_sync_uploaded
import com.aimdi.xtanative.ui.generated.resources.settings_unable_to_import
import com.aimdi.xtanative.ui.settings.BackupRead
import com.aimdi.xtanative.ui.settings.SettingsSection
import com.aimdi.xtanative.ui.settings.SmartSyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The quick switcher's filter and its keys. */
class QuickSwitchTest {
    private fun place(title: String, kind: QuickKind = QuickKind.SCREEN) = QuickTarget(title, title, kind, QuickGo.Route(title.lowercase()))

    private val places = listOf(
        place("Subscriptions"),
        place("Saved"),
        place("Café group", QuickKind.GROUP),
        place("News of the day", QuickKind.GROUP),
        place("General", QuickKind.SETTINGS),
        place("Daily news", QuickKind.ANTENNA),
    )

    private fun titles(query: String) = QuickSwitch.matching(places, query).map { it.title }

    @Test
    fun aBlankQueryListsEveryPlaceInOrder() {
        assertEquals(places.map { it.title }, titles(""))
        assertEquals(places.map { it.title }, titles("   "))
        assertEquals(2, QuickSwitch.matching(places, "", limit = 2).size)
    }

    @Test
    fun everyWordMustBeThereWhateverItsCaseAndAccents() {
        assertEquals(listOf("Café group"), titles("CAFE"))
        assertEquals(listOf("News of the day", "Daily news"), titles("news"))
        assertEquals(listOf("News of the day"), titles("day news"))
        assertEquals(emptyList(), titles("zzz"))
    }

    @Test
    fun aTitleStartingWithTheQueryComesFirstThenAWordStartingWithIt() {
        // Both start with "s"; the other two only hold one.
        assertEquals(listOf("Subscriptions", "Saved", "News of the day", "Daily news"), titles("s"))
        // A word of "Daily news" starts with "news": after the title that does.
        assertEquals(listOf("News of the day", "Daily news"), titles("new"))
        assertEquals(listOf("General", "Café group"), titles("g"))
        assertEquals(listOf("Daily news"), titles("dai"))
    }

    @Test
    fun theArrowsGoRoundAndPagesStopAtTheEnds() {
        assertEquals(1, QuickSwitch.moved(0, 3, 1))
        assertEquals(0, QuickSwitch.moved(2, 3, 1))
        assertEquals(2, QuickSwitch.moved(0, 3, -1))
        assertEquals(0, QuickSwitch.moved(0, 0, 1))
        assertEquals(2, QuickSwitch.paged(0, 3, 8))
        assertEquals(0, QuickSwitch.paged(2, 3, -8))
        assertEquals(0, QuickSwitch.paged(0, 0, 8))
    }

    @Test
    fun theLabelFindsEveryPlaceOfItsKindAfterThoseNamedSo() {
        val labelled = listOf(
            QuickTarget("g1", "Café", QuickKind.GROUP, QuickGo.Route("group/1"), label = "Groups"),
            QuickTarget("s", "Groups", QuickKind.SETTINGS, QuickGo.Route("settings/groups"), label = "Settings"),
            QuickTarget("a", "News", QuickKind.ANTENNA, QuickGo.Route("antenna/1"), label = "Antennas"),
        )
        assertEquals(listOf("Groups", "Café"), QuickSwitch.matching(labelled, "group").map { it.title })
        assertEquals(listOf("News"), QuickSwitch.matching(labelled, "antennas").map { it.title })
    }

    @Test
    fun theListMovesOnlyAsFarAsTheChosenRowNeeds() {
        // Rows 3 to 9 in view.
        assertEquals(null, QuickSwitch.scrolledTo(5, first = 3, last = 9))
        assertEquals(2, QuickSwitch.scrolledTo(2, first = 3, last = 9))
        assertEquals(4, QuickSwitch.scrolledTo(10, first = 3, last = 9), "row 10 ends the view")
        assertEquals(0, QuickSwitch.scrolledTo(0, first = 8, last = 14), "round to the top")
        assertEquals(10, QuickSwitch.scrolledTo(16, first = 0, last = 6), "round to the end")
    }

    @Test
    fun aPlaceListedTwiceShowsOnce() {
        val twice = listOf(place("Saved"), place("Saved"), place("General"))
        assertEquals(listOf("Saved", "General"), QuickSwitch.distinct(twice).map { it.title })
    }

    @Test
    fun ctrlPAndCtrlKOpenTheSwitcherAndCtrlLStillSearches() {
        fun action(key: DeskKey, focusInside: Boolean = false, open: Boolean = false) =
            DesktopKeys.action(key, alt = false, ctrl = true, focusInside = focusInside, canGoBack = true, somethingOpen = open)
        assertEquals(DeskAction.QUICK_SWITCH, action(DeskKey.P))
        assertEquals(DeskAction.QUICK_SWITCH, action(DeskKey.K))
        assertEquals(DeskAction.QUICK_SWITCH, action(DeskKey.K, focusInside = true), "from a field too, as the search's keys")
        assertEquals(DeskAction.FIND, action(DeskKey.L))
        assertEquals(DeskAction.NONE, action(DeskKey.P, open = true), "not over a sheet")
        assertEquals(DeskAction.COMMAND_PALETTE, DesktopKeys.action(DeskKey.P, alt = false, ctrl = true, focusInside = false, canGoBack = true, shift = true))
        assertEquals(DeskAction.COMMAND_PALETTE, DesktopKeys.action(DeskKey.P, alt = false, ctrl = true, focusInside = true, canGoBack = true, shift = true), "from a field too")
        assertEquals(DeskAction.NONE, DesktopKeys.action(DeskKey.P, alt = false, ctrl = true, focusInside = false, canGoBack = true, somethingOpen = true, shift = true), "not over a sheet")
    }

    @Test
    fun modePrefixesNarrowToCommandsOrAccounts() {
        val mixed = listOf(
            place("Saved"),
            QuickTarget("act:sync", "Sync now", QuickKind.ACTION, QuickGo.Action(QuickAction.SYNC_NOW), keywords = "nextcloud webdav"),
            QuickTarget("act:theme", "Switch theme", QuickKind.ACTION, QuickGo.Action(QuickAction.CYCLE_THEME), subtitle = "Lights out"),
            QuickTarget("follow:1", "Ada Lovelace", QuickKind.ACCOUNT, QuickGo.Route("profile/ada"), subtitle = "@ada"),
            QuickTarget("follow:2", "Grace Hopper", QuickKind.ACCOUNT, QuickGo.Route("profile/grace"), subtitle = "@grace"),
        )
        assertEquals(QuickMode.ALL, QuickSwitch.modeOf("sync"))
        assertEquals(QuickMode.COMMANDS, QuickSwitch.modeOf("> sync"))
        assertEquals(QuickMode.ACCOUNTS, QuickSwitch.modeOf("@ada"))

        // Blank query in ALL mode omits followed accounts so they don't drown out screens and commands.
        assertEquals(listOf("Saved", "Sync now", "Switch theme"), QuickSwitch.matching(mixed, "").map { it.title })
        // Typing a query searches accounts and keywords too.
        assertEquals(listOf("Ada Lovelace"), QuickSwitch.matching(mixed, "ada").map { it.title })
        assertEquals(listOf("Sync now"), QuickSwitch.matching(mixed, "nextcloud").map { it.title })
        // Prefix `>` restricts to actions; `@` restricts to followed accounts.
        assertEquals(listOf("Sync now", "Switch theme"), QuickSwitch.matching(mixed, ">").map { it.title })
        assertEquals(listOf("Switch theme"), QuickSwitch.matching(mixed, "> lights").map { it.title })
        assertEquals(listOf("Ada Lovelace", "Grace Hopper"), QuickSwitch.matching(mixed, "@").map { it.title })
        assertEquals(listOf("Grace Hopper"), QuickSwitch.matching(mixed, "@gra").map { it.title })
    }

    @Test
    fun recentPicksFloatToTheTopOnBlankQueryAndStayBounded() {
        val targets = listOf(
            place("Saved"),
            QuickTarget("act:sync", "Sync now", QuickKind.ACTION, QuickGo.Action(QuickAction.SYNC_NOW)),
            QuickTarget("follow:1", "Ada Lovelace", QuickKind.ACCOUNT, QuickGo.Route("profile/ada"), subtitle = "@ada"),
        )
        var recents = emptyList<String>()
        recents = QuickSwitch.recordRecent(recents, "act:sync")
        recents = QuickSwitch.recordRecent(recents, "follow:1")
        recents = QuickSwitch.recordRecent(recents, "act:sync")
        assertEquals(listOf("act:sync", "follow:1"), recents)
        // Recent account still appears in recents on blank query.
        assertEquals(listOf("Sync now", "Ada Lovelace", "Saved"), QuickSwitch.matching(targets, "", recents).map { it.title })

        val capped = (1..10).fold(emptyList<String>()) { acc, i -> QuickSwitch.recordRecent(acc, "id:$i") }
        assertEquals(QuickSwitch.MAX_RECENTS, capped.size)
        assertEquals("id:10", capped.first())
        assertEquals(capped, (1..10).fold(emptyList<String>()) { acc, i -> QuickSwitchRequest.recordRecent(acc, "id:$i") })
    }

    @Test
    fun paletteQueryPlacesCaretAtEndForInitialQueryAndModeChips() {
        val commands = paletteQuery("> ")
        assertEquals("> ", commands.text)
        assertEquals(TextRange(2), commands.selection)

        val cleared = paletteQuery("")
        assertEquals("", cleared.text)
        assertEquals(TextRange(0), cleared.selection)

        val toCommands = paletteQueryWithMode("sync", QuickMode.COMMANDS)
        assertEquals("> sync", toCommands.text)
        assertEquals(TextRange(6), toCommands.selection)

        val toAccounts = paletteQueryWithMode("> ada", QuickMode.ACCOUNTS)
        assertEquals("@ada", toAccounts.text)
        assertEquals(TextRange(4), toAccounts.selection)

        val toAll = paletteQueryWithMode("@ada", QuickMode.ALL)
        assertEquals("ada", toAll.text)
        assertEquals(TextRange(3), toAll.selection)
    }

    @Test
    fun syncTargetsAndFailureMessagesAreLocalizedAndRequireHttps() {
        assertTrue(SettingsSection.SYNC in QUICK_SETTINGS_SECTIONS)
        assertEquals(SettingsSection.entries.toSet(), QUICK_SETTINGS_SECTIONS.toSet())

        assertFalse(isSyncConfigured(WebDavConfig("", "u", "p")))
        assertFalse(isSyncConfigured(WebDavConfig("http://cloud.example/dav/xta.json", "u", "p")))
        assertFalse(isSyncConfigured(WebDavConfig("https://cloud.example/dav/xta.json", "u", "")))
        assertTrue(isSyncConfigured(WebDavConfig("https://cloud.example/dav/xta.json", "u", "p")))

        assertEquals(
            Res.string.settings_unable_to_import,
            syncFailureResource(SmartSyncResult.Failed(WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Invalid remote backup"), BackupRead.NotABackup)),
        )
        assertNull(
            syncFailureDetail(SmartSyncResult.Failed(WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Invalid remote backup"), BackupRead.NotABackup)),
        )
        assertEquals(
            Res.string.settings_import_unsupported,
            syncFailureResource(SmartSyncResult.Failed(WebDavResult(WebDavOutcome.SERVER_ERROR), BackupRead.Unsupported)),
        )
        val expectedOutcomes = mapOf(
            WebDavOutcome.SUCCESS to Res.string.settings_sync_uploaded,
            WebDavOutcome.NOT_CONFIGURED to Res.string.settings_sync_not_configured,
            WebDavOutcome.INSECURE_URL to Res.string.settings_sync_insecure,
            WebDavOutcome.UNAUTHORIZED to Res.string.settings_sync_unauthorized,
            WebDavOutcome.NOT_FOUND to Res.string.settings_sync_not_found,
            WebDavOutcome.SERVER_ERROR to Res.string.settings_sync_server_error,
            WebDavOutcome.NETWORK_ERROR to Res.string.settings_sync_network_error,
            WebDavOutcome.CONFLICT to Res.string.settings_sync_conflict,
            WebDavOutcome.UNSAFE_SERVER to Res.string.settings_sync_unsafe,
        )
        expectedOutcomes.forEach { (outcome, resource) ->
            val failed = SmartSyncResult.Failed(WebDavResult(outcome, detail = "HTTP 500"))
            assertEquals(resource, syncFailureResource(failed))
            if (outcome == WebDavOutcome.SUCCESS) {
                assertNull(syncFailureDetail(failed))
            } else {
                assertEquals("HTTP 500", syncFailureDetail(failed))
            }
        }
    }

    @Test
    fun parameterizedRoutesCompareConcretePathsBeforePushing() {
        assertTrue(isSameQuickRoute("settings/{section}", mapOf("section" to "sync"), "settings/sync"))
        assertFalse(isSameQuickRoute("settings/{section}", mapOf("section" to "general"), "settings/sync"))

        assertTrue(isSameQuickRoute("group/{id}", mapOf("id" to "work 1"), "group/work%201"))
        assertFalse(isSameQuickRoute("group/{id}", mapOf("id" to "1"), "group/2"))

        assertTrue(isSameQuickRoute("profile/{screenName}?id={id}", mapOf("screenName" to "ada", "id" to "1"), "profile/ada?id=1"))
        assertTrue(isSameQuickRoute("profile/{screenName}?id={id}", mapOf("screenName" to "ada", "id" to "1"), "profile/ada?tab=media"))
        assertFalse(isSameQuickRoute("profile/{screenName}?id={id}", mapOf("screenName" to "ada", "id" to "1"), "profile/grace?id=2"))

        assertTrue(isSameQuickRoute("deck", emptyMap(), "deck"))
        assertFalse(isSameQuickRoute("post/{id}", emptyMap(), "post/42"))
        assertFalse(isSameQuickRoute(null, emptyMap(), "settings/sync"))
    }
}
