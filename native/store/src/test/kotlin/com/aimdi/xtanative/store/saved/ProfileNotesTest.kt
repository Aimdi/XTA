package com.aimdi.xtanative.store.saved

import com.aimdi.xtanative.store.backup.FeedFilterRow
import com.aimdi.xtanative.store.backup.ProfileNoteRow
import com.aimdi.xtanative.store.StepIo
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.cancelWhileWriting
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class ProfileNotesTest {
    private val dir = tempStore()
    private var time = 1_000L

    @Test
    fun aNoteIsKeptTrimmedAndABlankOneRemovesIt(): Unit = runBlocking {
        val notes = ProfileNotesStore(dir) { time++ }
        notes.set("42", "  met at a conference \n")
        assertEquals(ProfileNote("42", "met at a conference", 1_000), notes.of("42"))
        assertEquals("met at a conference", ProfileNotesStore(dir).of("42")?.note, "kept for the next launch")

        notes.set("42", "met at a conference")
        assertEquals(1_000, notes.of("42")?.updatedAt, "the same note is not saved again")

        notes.set("42", "   ")
        assertNull(notes.of("42"))
        assertNull(ProfileNotesStore(dir).of("42"))
    }

    @Test
    fun theBackupCarriesXtasRowsBothWays(): Unit = runBlocking {
        val notes = ProfileNotesStore(dir) { time }
        notes.replace(listOf(ProfileNoteRow("1", "friend", "2025-03-01T10:00:00.000Z"), ProfileNoteRow("2", "  ", null)))
        assertEquals(listOf("1"), notes.content().map { it.profileId }, "a blank note is no note")
        assertEquals(java.time.Instant.parse("2025-03-01T10:00:00Z").toEpochMilli(), notes.of("1")?.updatedAt)
        assertEquals("2025-03-01T10:00:00Z", notes.content().single().updatedAt)
    }

    @Test
    fun aNoteOrFilterWrittenWhileARestoreMergesStays() {
        val notes = ProfileNotesStore(dir) { time }
        raced({ hold -> notes.restore { rows -> hold(); rows + ProfileNoteRow("1", "restored", null) } }) { notes.set("2", "meanwhile") }
        timed { assertEquals(setOf("1", "2"), notes.content().map { it.profileId }.toSet()) }

        val filters = ProfileFiltersStore(dir)
        raced({ hold -> filters.restore { (reposts, replies) -> hold(); reposts + FeedFilterRow("1", "ann") to replies } }) {
            filters.setRepliesHidden("2", "Maya", true)
        }
        timed { assertEquals(listOf(FeedFilterRow("1", "ann")) to listOf(FeedFilterRow("2", "maya")), filters.content()) }
    }

    @Test
    fun hiddenRepostsAndRepliesAreKeptByIdAndMatchedByLowerCaseHandle(): Unit = runBlocking {
        val filters = ProfileFiltersStore(dir)
        filters.setRepostsHidden("1", "Tommy", true)
        filters.setRepliesHidden("2", "Maya", true)
        val read = ProfileFiltersStore(dir).filters()
        assertTrue(read.repostsHidden("1"))
        assertFalse(read.repliesHidden("1"))
        assertEquals(setOf("tommy"), read.hiddenRepostHandles)
        assertEquals(setOf("maya"), read.hiddenReplyHandles)

        filters.setRepostsHidden("1", "Tommy", false)
        assertFalse(filters.filters().repostsHidden("1"))
        assertEquals(emptyList<FeedFilterRow>() to listOf(FeedFilterRow("2", "maya")), filters.content())

        filters.replace(listOf(FeedFilterRow("3", "Ann")), emptyList())
        assertEquals(setOf("ann"), filters.filters().hiddenRepostHandles)
        assertTrue(filters.filters().hiddenReplies.isEmpty())
    }

    @Test
    fun aNoteSavedAsItsScreenClosesIsShownAsWrittenAndNotWrittenOverByTheNext(): Unit = runBlocking {
        val io = StepIo()
        val notes = ProfileNotesStore(StoreDir(dir.root, io)) { time++ }
        notes.set("1", "first")
        val file = File(dir.root, "saved/profile-notes.json")
        cancelWhileWriting(io, { "second" in file.readText() }) { notes.set("2", "second") }
        assertEquals("second", notes.of("2")?.note, "shown as the disk holds it")
        notes.set("3", "third")
        val kept = ProfileNotesStore(dir)
        assertEquals(listOf("first", "second", "third"), listOf("1", "2", "3").map { kept.of(it)?.note })
    }
}
