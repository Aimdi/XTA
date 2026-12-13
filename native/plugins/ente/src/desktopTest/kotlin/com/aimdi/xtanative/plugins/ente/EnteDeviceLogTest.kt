package com.aimdi.xtanative.plugins.ente

import com.aimdi.xtanative.store.StoreDir
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class EnteDeviceLogTest {
    private fun tempDir() = StoreDir(Files.createTempDirectory("ente-log-test").toFile())

    @Test
    fun persistsUploadedIdsAcrossRestarts(): Unit = runBlocking {
        val dir = tempDir()
        val first = EnteDeviceLog(dir.file("uploads.json"))
        assertEquals(setOf("a", "b"), first.pending(setOf("a", "b")))
        first.record("a", "1001")
        assertEquals(1, first.count())

        val reopened = EnteDeviceLog(dir.file("uploads.json"))
        assertEquals(setOf("b"), reopened.pending(setOf("a", "b")))
        assertEquals(1, reopened.count())
    }

    @Test
    fun decodesNullAndCorruptedJsonAsEmpty() {
        assertEquals(emptyMap(), EnteDeviceLog.decode(null))
        assertEquals(emptyMap(), EnteDeviceLog.decode("not json"))
        assertEquals(emptyMap(), EnteDeviceLog.decode("{}"))
    }
}
