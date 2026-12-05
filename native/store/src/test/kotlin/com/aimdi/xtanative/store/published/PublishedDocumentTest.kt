package com.aimdi.xtanative.store.published

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.store.StoreDir
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/** The rules of XTA's PluginRepairsRegistry tests: the kept copy first, a read a day, nothing lost on a failure. */
class PublishedDocumentTest {
    private val dir = StoreDir(Files.createTempDirectory("published").toFile())
    private var now = 1_800_000_000_000L
    private val asked = mutableListOf<String>()

    private fun file(vararg repairs: Pair<String, String>) =
        """{"format": 1, "repairs": {${repairs.joinToString { (k, v) -> "\"$k\": \"$v\"" }}}}"""

    private fun registry(answer: () -> XResponse) = RepairsRegistry(
        PublishedDocument(
            XHttp { url, _, _ -> asked += url.toString(); answer() },
            PublishedDocument.REPAIRS_URL,
            dir.file("published/repairs.json"),
            clock = { now },
        ),
    )

    @Test
    fun theCopyLastReadIsInForceBeforeAnyRead() = runBlocking {
        registry { XResponse(200, file("tiktok.aid" to "2000")) }.refresh()
        val later = registry { error("not asked") }

        assertEquals(1, later.applyKept())
        assertEquals(mapOf("tiktok.aid" to "2000"), later.published.value)
    }

    @Test
    fun theFileIsReadAtMostOnceADayAndKept() = runBlocking {
        val repairs = registry { XResponse(200, file("pixiv.app_version" to "6.1.0")) }

        assertEquals(1, repairs.refresh())
        now += 3 * 60 * 60 * 1000L
        assertNull(repairs.refresh())
        assertEquals(listOf(PublishedDocument.REPAIRS_URL.toString()), asked)
        assertEquals(mapOf("pixiv.app_version" to "6.1.0"), repairs.published.value)

        now += PublishedDocument.DAY_MILLIS
        assertEquals(1, repairs.refresh())
        assertEquals(2, asked.size)
    }

    @Test
    fun aPageThatIsNotTheFileKeepsTheCopyAndIsAskedAgain() = runBlocking {
        registry { XResponse(200, file("tiktok.aid" to "2000")) }.refresh()
        now += PublishedDocument.DAY_MILLIS
        val portal = registry { XResponse(200, "<html><body>Sign in to the hotel Wi-Fi</body></html>") }
        portal.applyKept()

        assertNull(portal.refresh())
        assertEquals(mapOf("tiktok.aid" to "2000"), portal.published.value)
        assertEquals(mapOf("tiktok.aid" to "2000"), registry { error("not asked") }.also { it.applyKept() }.published.value)

        now += 60_000
        assertEquals(1, registry { XResponse(200, file("tiktok.aid" to "2001")) }.refresh(), "not taken as read today")
    }

    @Test
    fun whatIsInForceStaysWhenTheFileCannotBeRead() = runBlocking {
        registry { XResponse(200, file("tiktok.aid" to "2000")) }.refresh()
        now += PublishedDocument.DAY_MILLIS
        val refused = registry { XResponse(503, "") }
        refused.applyKept()

        assertNull(refused.refresh())
        assertEquals(mapOf("tiktok.aid" to "2000"), refused.published.value)

        val offline = registry { throw IOException("no connection") }
        offline.applyKept()
        assertNull(offline.refresh())
        assertEquals(mapOf("tiktok.aid" to "2000"), offline.published.value)
    }

    @Test
    fun aDamagedCopyIsNoCopyAndTheFileIsReadAgain() = runBlocking {
        val kept = File(dir.root, "published/repairs.json").apply { parentFile.mkdirs() }
        listOf("""{"readAt":1,"body":"{\"form""", "", "\u0000\u00ff garbage", """{"readAt":"soon","body":7}""").forEach { damaged ->
            kept.writeText(damaged)
            val repairs = registry { XResponse(200, file("tiktok.aid" to "2000")) }
            assertEquals(0, repairs.applyKept())
            assertEquals(1, repairs.refresh())
        }
    }

    @Test
    fun aCopyThatCannotBeWrittenStillPutsTheFileInForce() = runBlocking {
        // A folder where the copy goes: nothing can be written there, as on a full disk.
        File(dir.root, "published/repairs.json/taken").apply { mkdirs() }
        val repairs = registry { XResponse(200, file("tiktok.aid" to "2000")) }
        assertEquals(0, repairs.applyKept())
        assertEquals(1, repairs.refresh())
        assertEquals(mapOf("tiktok.aid" to "2000"), repairs.published.value)
    }

    @Test
    fun aCopyThatCannotBeOpenedIsNoCopy() = runBlocking {
        registry { XResponse(200, file("tiktok.aid" to "2000")) }.refresh()
        val kept = File(dir.root, "published/repairs.json")
        Files.setPosixFilePermissions(kept.toPath(), PosixFilePermissions.fromString("---------"))
        try {
            if (kept.canRead()) return@runBlocking // run as root: nothing to test
            assertEquals(0, registry { error("not asked") }.applyKept())
        } finally {
            Files.setPosixFilePermissions(kept.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
    }
}
