package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.feed.ContentFilter
import com.aimdi.xtanative.core.feed.FeedKeys
import com.aimdi.xtanative.core.feed.FeedRules
import com.aimdi.xtanative.core.feed.FeedSettings
import com.aimdi.xtanative.core.feed.FeedSort
import com.aimdi.xtanative.core.feed.KeywordAction
import com.aimdi.xtanative.core.feed.MutedKeyword
import com.aimdi.xtanative.core.feed.ReadPosition
import com.aimdi.xtanative.core.session.DeckColumnOptions
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.store.backup.BackupDocument
import com.aimdi.xtanative.store.backup.ExportChoice
import com.aimdi.xtanative.store.backup.ReadPositionRow
import com.aimdi.xtanative.ui.group.ReadMarks
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

/**
 * What the session holds beyond XTA's rows (each feed's own choices, the
 * deck's columns' own choices, the groups' order) through an export and a
 * restore; a file from before it carried them; one from a newer build; and
 * read marks a restore must not take back.
 */
class BackupSessionChoicesTest {
    private val dir: File = Files.createTempDirectory("session-choices").toFile()
    private val now = Instant.parse("2026-11-06T10:00:00Z")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun graph(name: String) = AppGraph(File(dir, name), flowOf(true), "test")

    private suspend fun exported(graph: AppGraph): BackupDocument =
        BackupDocument.parse(DeviceBackup(graph) { now }.export(ExportChoice.everything(includeAccounts = false)))!!

    private val rules = FeedRules(
        contentFilter = ContentFilter.SFW,
        minLikes = 10,
        minReposts = 2,
        mutedKeywords = listOf(MutedKeyword("spoiler", Instant.parse("2027-01-01T00:00:00Z"), KeywordAction.FOLD), MutedKeyword("ad")),
    )

    private val made = Session(
        groups = listOf(
            FollowGroup("g1", "One", emptyList(), createdAt = 1, position = 1),
            FollowGroup("g2", "Two", emptyList(), createdAt = 2, position = 0),
        ),
        deck = listOf("g2", "g1"),
        deckOptions = mapOf("g1" to DeckColumnOptions(width = "wide", hideReposts = true, unreadCount = true)),
    )
        .withSettings("g1", FeedSettings(includeReplies = false, sort = FeedSort.CUSTOM, rules = rules, catchUp = true))
        .withSettings(FeedKeys.FOLLOWING, FeedSettings(includeReposts = false, sort = FeedSort.POPULAR))

    @Test
    fun eachFeedsChoicesTheDecksColumnsAndTheGroupsOrderGoOutAndComeBack(): Unit = runBlocking {
        val mine = graph("mine")
        mine.sessions.update { made }
        val out = exported(mine)
        assertEquals(listOf(1, 0), out.groups!!.map { it.position })

        val other = graph("other")
        DeviceBackup(other) { now }.restore(out, includeReadPositions = false)
        val again = other.sessions.state.value!!
        assertEquals(made.feeds, again.feeds)
        assertEquals(made.deck, again.deck)
        assertEquals(made.deckOptions, again.deckOptions)
        assertEquals(made.groups.map { it.id to it.position }, again.groups.map { it.id to it.position })
        assertFalse(other.settings.load().values.keys.any { it.startsWith(BackupRestore.FEED_SETTINGS_PREFIX) || it == BackupRestore.DECK_OPTIONS }, "the session keeps them, not the settings")
        val held = { settings: Map<String, *>? -> settings!!.filterKeys(BackupRestore::heldBySession) }
        assertEquals(held(out.settings), held(exported(other).settings), "and they go out again as they came")
    }

    @Test
    fun aFeedPutBackToItsDefaultsElsewhereComesBackSo(): Unit = runBlocking {
        val reset = graph("reset")
        reset.sessions.update { made.withSettings("g1", FeedSettings()).copy(deckOptions = emptyMap()) }
        val out = exported(reset)

        val mine = graph("mine")
        mine.sessions.update { made }
        DeviceBackup(mine) { now }.restore(out, includeReadPositions = false)
        val again = mine.sessions.state.value!!
        assertEquals(FeedSettings(), again.settingsOf("g1"))
        assertTrue(again.deckOptions.isEmpty())
    }

    @Test
    fun aFileFromBeforeTheseChoicesLeavesTheDevicesOwnAndAFreshDeviceItsDefaults(): Unit = runBlocking {
        val mine = graph("mine")
        mine.sessions.update { made }
        val older = exported(mine).let { out ->
            out.copy(
                settings = out.settings!!.filterKeys { !it.startsWith(BackupRestore.FEED_SETTINGS_PREFIX) && it != BackupRestore.DECK_OPTIONS },
                groups = out.groups!!.map { it.copy(position = null) },
            )
        }
        assertFalse(older.encode().contains("\"position\""), "a group without a place is written as XTA writes it")

        DeviceBackup(mine) { now }.restore(older, includeReadPositions = false)
        val kept = mine.sessions.state.value!!
        assertEquals(made.feeds, kept.feeds)
        assertEquals(made.deckOptions, kept.deckOptions)
        assertEquals(made.groups.map { it.position }, kept.groups.map { it.position })

        val fresh = graph("fresh")
        DeviceBackup(fresh) { now }.restore(older, includeReadPositions = false)
        val restored = fresh.sessions.state.value!!
        assertEquals(mapOf("g1" to FeedSettings(catchUp = true)), restored.feeds, "only XTA's catch-up key, the rest their defaults")
        assertTrue(restored.deckOptions.isEmpty())
        assertEquals(listOf(null, null), restored.groups.map { it.position })
    }

    @Test
    fun aNewerBuildsSettingsAndSectionsAreReadPastAndItsSettingsGoOutAgain(): Unit = runBlocking {
        val mine = graph("mine")
        mine.sessions.update { made }
        val out = exported(mine)
        val laterSettings = mapOf("later.choice" to JsonPrimitive("kept"), BackupRestore.FEED_SETTINGS_PREFIX + "g1" to JsonPrimitive("not json"))
        val newer = out.copy(settings = out.settings!! + laterSettings).encode().replaceFirst("{", """{"aSectionFromLater":[{"x":1}],""")
        val read = BackupRead.of(newer) as BackupRead.Ready

        val other = graph("other")
        assertTrue(DeviceBackup(other) { now }.restore(read.document, includeReadPositions = false).isEmpty())
        assertEquals(FeedSettings(catchUp = true), other.sessions.state.value!!.settingsOf("g1"), "choices it cannot read change nothing; XTA's catch-up key still does")
        assertEquals(made.settingsOf(FeedKeys.FOLLOWING), other.sessions.state.value!!.settingsOf(FeedKeys.FOLLOWING))
        assertEquals(JsonPrimitive("kept"), exported(other).settings!!["later.choice"])
    }

    @Test
    fun aRestoreMovesAReadMarkOnAndNeverBack(): Unit = runBlocking {
        val earlier = ReadPosition("1900000000000000001", Instant.parse("2026-11-01T00:00:00Z"))
        val later = ReadPosition("1900000000000000002", Instant.parse("2026-11-02T00:00:00Z"))
        val mine = graph("mine")
        val marks = ReadMarks(mine.feedCache(ReadMarks.key(FeedKeys.FOLLOWING)))
        marks.record(BackupRestore.markedThread(later), 0)
        val backup = DeviceBackup(mine) { now }

        backup.restore(BackupDocument(readPositions = listOf(rowOf(earlier))), includeReadPositions = true)
        assertEquals(later, marks.position(), "a backup's older mark leaves the one read since")

        marks.record(BackupRestore.markedThread(earlier), 0)
        backup.restore(BackupDocument(readPositions = listOf(rowOf(later))), includeReadPositions = true)
        assertEquals(later, marks.position(), "a later one moves it on")
    }

    @Test
    fun aMarkMovesOnOnlyToALaterPostOrWhereTimesAreNotKnown() {
        val at = { id: String, time: String? -> ReadPosition(id, time?.let(Instant::parse)) }
        assertTrue(BackupRestore.movesOn(null, at("1", null)))
        assertTrue(BackupRestore.movesOn(at("a", "2026-01-01T00:00:00Z"), at("b", "2026-01-02T00:00:00Z")))
        assertFalse(BackupRestore.movesOn(at("b", "2026-01-02T00:00:00Z"), at("a", "2026-01-01T00:00:00Z")))
        assertFalse(BackupRestore.movesOn(at("b", "2026-01-02T00:00:00Z"), at("b", "2026-01-02T00:00:00Z")))
        assertTrue(BackupRestore.movesOn(at("x", null), at("y", "2026-01-01T00:00:00Z")), "a mark that tells no time gives way, as XTA's import has it")
        assertFalse(BackupRestore.movesOn(at("1900000000000000002", null), at("1900000000000000001", null)), "an X id tells its time")
    }

    private fun rowOf(position: ReadPosition) =
        ReadPositionRow(FeedKeys.LEGACY_FOLLOWING, position.threadId, position.createdAt?.toString())
}
