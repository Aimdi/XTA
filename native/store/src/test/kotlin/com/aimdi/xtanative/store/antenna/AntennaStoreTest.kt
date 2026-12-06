package com.aimdi.xtanative.store.antenna

import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.StepIo
import com.aimdi.xtanative.store.cancelWhileWriting
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class AntennaStoreTest {
    private val root: File = Files.createTempDirectory("antennas").toFile()
    private var now = 1_000L
    private var ids = 0

    private fun store() = AntennaStore(StoreDir(root), clock = { now }, newId = { "id${++ids}" })

    @Test
    fun aSavedAntennaIsListedNewestFirstAndKeptForTheNextLaunch() = runBlocking {
        val store = store()
        val tech = store.save("  Tech ", listOf("flutter", " dart lang "), listOf("job"), AntennaScope.FOLLOWING)!!
        now = 2_000
        store.save("News", listOf("news"))
        assertEquals(Antenna("id1", "Tech", listOf("flutter", "dart lang"), listOf("job"), AntennaScope.FOLLOWING, 1_000), tech)
        assertEquals(listOf("News", "Tech"), store().load().map { it.name })
        assertEquals(listOf("News", "Tech"), store.antennas.first().map { it.name })
    }

    @Test
    fun theEditorsRuleHoldsNoNameOrNoTermIsNoAntenna() = runBlocking {
        val store = store()
        assertNull(store.save(" ", listOf("flutter")))
        assertNull(store.save("Tech", listOf(" ", "")))
        assertEquals(emptyList(), store.load())
    }

    @Test
    fun anEditKeepsWhenTheAntennaWasMade() = runBlocking {
        val store = store()
        val tech = store.save("Tech", listOf("flutter"))!!
        now = 5_000
        val edited = store.save("Tech news", listOf("flutter", "kotlin"), scope = AntennaScope.SEARCH, id = tech.id)!!
        assertEquals(1_000, edited.createdAt)
        assertEquals(listOf(edited), store().load())
    }

    @Test
    fun deletingAndRestoringReplaceByIdAsXtasImportDoes() = runBlocking {
        val store = store()
        val tech = store.save("Tech", listOf("flutter"))!!
        store.save("News", listOf("news"))
        store.delete(tech.id)
        assertEquals(listOf("News"), store.load().map { it.name })
        store.merge(listOf(Antenna("id2", "News again", listOf("press"), createdAt = 3_000), Antenna("old", "Old", listOf("x"), createdAt = 10)))
        assertEquals(listOf("News again", "Old"), store().load().map { it.name })
    }

    @Test
    fun aFileThatCannotBeReadIsKeptAsideBeforeAnythingReplacesIt() = runBlocking {
        File(root, "antennas.json").writeText("""{"v": 9}""")
        val store = store()
        assertEquals(emptyList(), store.load())
        store.save("Tech", listOf("flutter"))
        assertEquals(listOf("""{"v": 9}"""), asides())
        assertEquals(listOf("Tech"), store().load().map { it.name })
    }

    private fun asides(): List<String> =
        root.listFiles { f -> f.name.startsWith("antennas.json.unreadable-") }.orEmpty().sortedBy { it.name.substringAfterLast('-').toLong() }.map { it.readText() }

    @Test
    fun aSecondDamagedFileNeverReplacesTheCopyOfTheFirst() = runBlocking {
        store().save("Tech", listOf("flutter"))
        store().save("News", listOf("news"))
        val file = File(root, "antennas.json")
        val whole = file.readText()
        file.writeText(whole.take(whole.length - 10))
        assertEquals(emptyList(), store().load(), "a truncated file reads as none, and the screen still opens")
        store().save("After the crash", listOf("x"))
        file.writeText("")
        assertEquals(emptyList(), store().load())
        file.writeBytes(ByteArray(300) { (it * 31).toByte() })
        assertEquals(emptyList(), store().load())
        assertTrue(listOf(whole.take(whole.length - 10), "", String(file.readBytes())) == asides(), "each copy keeps a name of its own")
    }

    @Test
    fun rowsOfTheWrongKindAreSkippedAndTheRestRead() = runBlocking {
        File(root, "antennas.json").writeText(
            """{"v":1,"newer":true,"antennas":[5,{"id":7,"name":"x"},{"id":"a","name":3,"include":["one",2,null],"exclude":"no","scope":9,"createdAt":"12"}]}""",
        )
        val read = store().load().single()
        assertEquals(Antenna("a", "", listOf("one"), emptyList(), AntennaScope.of(null), 12), read)
    }

    @Test
    fun aFileThatCannotBeOpenedIsNotWrittenOverAndNothingThrows() = runBlocking {
        store().save("Tech", listOf("flutter"))
        val file = File(root, "antennas.json")
        val before = file.readText()
        Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            if (file.canRead()) return@runBlocking // run as root: nothing to test
            val shut = store()
            assertNull(shut.save("News", listOf("news")), "the editor stays open")
            assertFalse(shut.delete("id1"))
        } finally {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
        assertEquals(before, file.readText())
    }

    @Test
    fun anUnreadableFileMarksStoreUnreadableAndClearsOnMerge() = runBlocking {
        File(root, "antennas.json").writeText("""{"v": 9}""")
        val dir = StoreDir(root)
        val store = AntennaStore(dir, clock = { now }, newId = { "id${++ids}" })
        assertEquals(emptyList(), store.load())
        assertTrue("antennas.json" in dir.unreadable.value)

        store.save("Tech", listOf("flutter"))
        assertTrue("antennas.json" in dir.unreadable.value, "normal save keeps unreadable flag until explicit restore")

        store.merge(listOf(Antenna("r1", "Restored", listOf("kotlin"), createdAt = 2_000)))
        assertFalse("antennas.json" in dir.unreadable.value, "merge clears unreadable flag")
        assertEquals(listOf("Restored", "Tech"), store().load().map { it.name })
    }

    @Test
    fun anAntennaSavedAsItsEditorClosesIsListedAndNotWrittenOverByTheNext() = runBlocking {
        val io = StepIo()
        val store = AntennaStore(StoreDir(root, io), clock = { now }, newId = { "id${++ids}" })
        store.save("Tech", listOf("dart"))
        val file = File(root, AntennaStore.FILE)
        now = 2_000
        cancelWhileWriting(io, { "News" in file.readText() }) { store.save("News", listOf("news")) }
        assertEquals(listOf("News", "Tech"), store.load().map { it.name }, "listed as the disk holds it")
        now = 3_000
        store.save("Sport", listOf("goal"))
        assertEquals(listOf("Sport", "News", "Tech"), store().load().map { it.name })
    }
}
