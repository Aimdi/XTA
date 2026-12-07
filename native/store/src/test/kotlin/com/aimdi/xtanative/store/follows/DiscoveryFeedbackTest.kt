package com.aimdi.xtanative.store.follows

import com.aimdi.xtanative.store.StoreDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** A group's Discover feedback survives a damaged file: what it held is copied aside before the next judgement is written. */
class DiscoveryFeedbackTest {
    private val root: File = Files.createTempDirectory("discovery").toFile()
    private val store = DiscoveryFeedbackStore(StoreDir(root))
    private val file = File(root, "discovery/g1.json")

    private fun asides(): List<String> =
        file.parentFile.listFiles { f -> f.name.startsWith("g1.json.unreadable-") }.orEmpty().sortedBy { it.name.substringAfterLast('-').toLong() }.map { it.readText() }

    @Test
    fun feedbackIsKeptForTheNextLaunch() = runBlocking {
        store.set("g1", mapOf("a" to Judgement(Judgement.MORE, listOf("kotlin")), "b" to Judgement(Judgement.HIDE, emptyList())))
        assertEquals(mapOf("a" to Judgement(Judgement.MORE, listOf("kotlin")), "b" to Judgement(Judgement.HIDE, emptyList())), DiscoveryFeedbackStore(StoreDir(root)).of("g1"))
        assertTrue(asides().isEmpty(), "a file that reads is replaced without a copy")
    }

    @Test
    fun aTruncatedEmptyGarbageOrNewerFileIsCopiedAsideBeforeTheNextJudgementReplacesIt() = runBlocking {
        store.set("g1", (1..20).associate { "account$it" to Judgement(Judgement.LESS, listOf("term$it")) })
        val whole = file.readText()
        val damaged = listOf(whole.take(whole.length / 2), "", String(ByteArray(200) { (it * 41).toByte() }, Charsets.ISO_8859_1), """{"v":2,"accounts":{}}""")
        damaged.forEach { text ->
            file.writeText(text, Charsets.ISO_8859_1)
            val feedback = DiscoveryFeedbackStore(StoreDir(root)).of("g1")
            assertEquals(emptyMap(), feedback, "a file that cannot be read gives no feedback, rather than failing the screen")
            store.set("g1", feedback + ("new" to Judgement(Judgement.MORE, emptyList())))
        }
        assertEquals(damaged.size, asides().size, "each damaged file keeps a copy of its own")
        assertEquals(whole.take(whole.length / 2), asides().first())
        assertEquals(setOf("new"), store.of("g1").keys)
    }

    @Test
    fun entriesOfTheWrongKindAreSkippedAndTheRestRead() = runBlocking {
        file.parentFile.mkdirs()
        file.writeText("""{"v":1,"newer":[1],"accounts":{"a":{"action":1,"terms":["x",2,null]},"b":{"action":"more"},"c":7,"d":{"action":-1,"terms":"y"}}}""")
        assertEquals(mapOf("a" to Judgement(1, listOf("x")), "d" to Judgement(-1, emptyList())), store.of("g1"))
        store.set("g1", store.of("g1"))
        assertTrue(asides().isEmpty(), "a file this build reads is no damaged file")
    }

    @Test
    fun aFileThatCannotBeOpenedIsNotWrittenOver() = runBlocking {
        store.set("g1", mapOf("a" to Judgement(Judgement.MORE, emptyList())))
        val before = file.readText()
        Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            if (file.canRead()) return@runBlocking // run as root: nothing to test
            assertEquals(emptyMap(), store.of("g1"))
            store.set("g1", mapOf("b" to Judgement(Judgement.LESS, emptyList())))
        } finally {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
        assertEquals(before, file.readText())
    }
}
