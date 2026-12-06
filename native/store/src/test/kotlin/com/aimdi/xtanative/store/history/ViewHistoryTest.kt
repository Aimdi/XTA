package com.aimdi.xtanative.store.history

import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.StepIo
import com.aimdi.xtanative.store.cancelWhileWriting
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class ViewHistoryTest {
    private val root: File = Files.createTempDirectory("history").toFile()

    private fun post(id: String, at: Long, text: String = "post $id") = HistoryEntry(HistoryKind.POST, id, "Ann", "ann", text, at)

    @Test
    fun anOpenedPostOrProfileGoesFirstOnceAndIsKeptForTheNextLaunch(): Unit = runBlocking {
        val history = ViewHistory(StoreDir(root))
        history.record(post("1", 1))
        history.record(HistoryEntry(HistoryKind.PROFILE, "Jack", "Jack", "Jack", at = 2))
        history.record(post("1", 3))
        history.record(HistoryEntry(HistoryKind.PROFILE, "jack", "Jack", "jack", at = 4))
        assertEquals(listOf("profile:jack", "post:1"), history.entries.first().map { it.key }, "opened again, it moves up; a handle's case is the same account")
        assertEquals(listOf(4L, 3L), ViewHistory(StoreDir(root)).load().map { it.at })
        val file = File(root, ViewHistory.FILE).toPath()
        runCatching { Files.getPosixFilePermissions(file) }.getOrNull()?.let { perms ->
            assertFalse(PosixFilePermission.OTHERS_READ in perms || PosixFilePermission.GROUP_READ in perms, "only its owner reads it")
        }
    }

    @Test
    fun itKeepsTheNewestFiveHundredAndTheStartOfLongText() {
        val all = (1..HistoryRules.CAP + 20).fold(emptyList<HistoryEntry>()) { entries, n -> HistoryRules.recorded(entries, post("$n", n.toLong())) }
        assertEquals(HistoryRules.CAP, all.size)
        assertEquals("520", all.first().target)
        assertEquals("21", all.last().target)
        assertEquals(HistoryRules.TEXT_CHARS, HistoryRules.recorded(emptyList(), post("x", 0, "a".repeat(1_000))).single().text.length)
    }

    @Test
    fun oneIsRemovedOrAllClearedWithTheFile(): Unit = runBlocking {
        val history = ViewHistory(StoreDir(root))
        history.record(post("1", 1))
        history.record(post("2", 2))
        history.remove("post:1")
        assertEquals(listOf("2"), history.load().map { it.target })
        history.clear()
        assertTrue(history.load().isEmpty())
        assertFalse(File(root, ViewHistory.FILE).exists())
    }

    @Test
    fun theSearchFindsANameAHandleOrText() {
        val entry = post("1", 0, "Compose on the desktop")
        assertTrue(entry.matches("desktop"))
        assertTrue(entry.matches("ANN"))
        assertTrue(entry.matches(" "))
        assertFalse(entry.matches("kotlin"))
    }

    private fun asides(): List<String> =
        root.listFiles { f -> f.name.startsWith(ViewHistory.FILE + ".unreadable-") }.orEmpty().map { it.readText() }

    @Test
    fun anUnreadableFileIsSetAsideAndTheHistoryStartsAfresh(): Unit = runBlocking {
        File(root, ViewHistory.FILE).writeText("{broken")
        assertTrue(ViewHistory(StoreDir(root)).load().isEmpty())
        assertEquals(listOf("{broken"), asides())
        assertEquals(emptyList(), ViewHistory.decode("""{"v":1,"entries":[{"kind":"other","target":"x"},{"kind":"post"}]}"""))
    }

    @Test
    fun aTruncatedEmptyOrGarbageFileIsKeptAsideEachUnderItsOwnName(): Unit = runBlocking {
        val history = ViewHistory(StoreDir(root))
        history.record(post("1", 1))
        history.record(post("2", 2))
        val whole = File(root, ViewHistory.FILE).readText()
        val damaged = listOf(whole.dropLast(7), "", String(ByteArray(64) { (it * 53).toByte() }, Charsets.ISO_8859_1))
        damaged.forEach { text ->
            File(root, ViewHistory.FILE).writeText(text, Charsets.ISO_8859_1)
            val afterCrash = ViewHistory(StoreDir(root))
            assertTrue(afterCrash.entries.first().isEmpty(), "the screen shows an empty history rather than failing")
            afterCrash.record(post("3", 3))
        }
        assertEquals(damaged.size, root.listFiles { f -> f.name.startsWith(ViewHistory.FILE + ".unreadable-") }.orEmpty().size, "a later damaged file never replaces the copy of an earlier one")
        assertTrue(whole.dropLast(7) in asides())

        ViewHistory(StoreDir(root)).clear()
        assertEquals(emptyList(), asides(), "clearing the history clears its copies too")
    }

    @Test
    fun rowsOfTheWrongKindAreSkippedAndTheRestRead() {
        val text = """{"v":1,"entries":[7,"x",null,{"kind":"post","target":12},{"kind":"post","target":"5","name":3,"at":"9","extra":{"from":"a newer build"}}]}"""
        val read = ViewHistory.decode(text)!!.single()
        assertEquals("5", read.target)
        assertEquals("", read.name)
        assertEquals(9L, read.at)
    }

    @Test
    fun aFileThatCannotBeOpenedIsNeitherShownAsAFailureNorWrittenOver(): Unit = runBlocking {
        val history = ViewHistory(StoreDir(root))
        history.record(post("1", 1))
        val file = File(root, ViewHistory.FILE)
        val before = file.readText()
        Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            if (file.canRead()) return@runBlocking // run as root: nothing to test
            val shut = ViewHistory(StoreDir(root))
            assertTrue(shut.entries.first().isEmpty())
            shut.record(post("2", 2))
            shut.remove("post:1")
        } finally {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
        assertEquals(before, file.readText())
    }

    @Test
    fun aClearWhoseScreenClosesOnTheWayStaysClearedAndTheNextOpenDoesNotBringItBack(): Unit = runBlocking {
        val io = StepIo()
        val history = ViewHistory(StoreDir(root, io))
        history.record(post("1", 1))
        val file = File(root, ViewHistory.FILE)
        cancelWhileWriting(io, { !file.exists() }) { history.clear() }
        assertEquals(emptyList(), history.load())
        history.record(post("2", 2))
        assertEquals(listOf("post:2"), ViewHistory(StoreDir(root)).load().map { it.key })
    }
}
