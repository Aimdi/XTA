package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.model.XMedia
import java.io.InterruptedIOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class EnteUploaderTest {
    private val photos = listOf(
        XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/1.jpg", null, null),
        XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/2.jpg", null, null),
    )

    private class MemoryLog(initial: Set<String> = emptySet()) : EnteUploadLog {
        val seen = initial.toMutableSet()
        override suspend fun pending(ids: Set<String>): Set<String> = ids - seen
        override suspend fun record(mediaId: String, assetId: String?) {
            seen += mediaId
        }
    }

    @Test
    fun skipsAlreadyLoggedFilesUnlessSkipLogIsTrue(): Unit = runBlocking {
        val log = MemoryLog(setOf("https://pbs.twimg.com/media/1.jpg"))
        val http = FakeEnte { json(fixture("upload_created.json"), 201) }
        val uploader = EnteUploader(http, log)

        val report = uploader.upload(photos, "http://ente.local:3080", "key")
        assertEquals(EnteUploadStatus.DONE, report.status)
        assertEquals(1, report.uploaded)
        assertEquals(1, http.downloaded.size)

        // Manual re-upload skips device log
        val manual = uploader.upload(photos, "http://ente.local:3080", "key", skipLog = true)
        assertEquals(EnteUploadStatus.DONE, manual.status)
        assertEquals(2, manual.uploaded)
    }

    @Test
    fun stopsEarlyOnUnauthorizedSoRemainingFilesAreNotFetched(): Unit = runBlocking {
        val http = FakeEnte { json(fixture("error.json"), 401) }
        val report = EnteUploader(http, MemoryLog()).upload(photos, "http://ente.local:3080", "bad-key")
        assertEquals(EnteUploadStatus.FAILED, report.status)
        assertEquals(EnteProblem.UNAUTHORIZED, report.problem)
        assertEquals(2, report.failures)
        assertEquals(1, http.downloaded.size, "second photo is not fetched after 401")
    }

    @Test
    fun continuesToNextFileAfterSingleFileTimeout(): Unit = runBlocking {
        var calls = 0
        val http = FakeEnte {
            calls++
            if (calls == 1) throw InterruptedIOException("timeout")
            json(fixture("upload_created.json"), 201)
        }
        val report = EnteUploader(http, MemoryLog()).upload(photos, "http://ente.local:3080", "key")
        assertEquals(EnteUploadStatus.DONE, report.status)
        assertEquals(1, report.uploaded)
        assertEquals(1, report.failures)
        assertEquals(2, http.downloaded.size)
    }
}
