package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.plugins.ente.EnteDeviceLog
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * Every MCP_Ente API response fixture reshaped one field at a time
 * ([JsonMutants]): missing, null, or differently-typed fields either read what
 * remains or fail with a typed [NetworkRequestException] or [NotEnteException],
 * never an uncaught crash. The device upload log is mutated too.
 */
class EnteMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is NetworkRequestException || it is NotEnteException }

    private fun reads(name: String, code: Int = 200, read: suspend EnteClient.() -> Unit) {
        JsonMutants.assertReads(fixture(name), typed) { body ->
            runBlocking { EnteClient(FakeEnte { json(body, code) }).read() }
        }
    }

    @Test
    fun healthResponseReshapedNeverCrashes() {
        reads("health_ok.json") { verify(server()) }
    }

    @Test
    fun uploadResponsesReshapedNeverCrashes() {
        val send: suspend EnteClient.() -> Unit = { upload(server(), byteArrayOf(1, 2, 3), "photo.jpg", "media-1", Instant.EPOCH, "Art") }
        reads("upload_created.json", 201, send)
        reads("upload_duplicate.json", 200, send)
    }

    @Test
    fun albumResponseReshapedNeverCrashes() {
        reads("album_created.json", 201) { ensureAlbum(server(), "Art") }
        reads("album_files.json", 200) { addToAlbum(server(), "101", listOf("1001")) }
    }

    @Test
    fun errorResponseReshapedAlwaysReportsTypedUnauthorized(): Unit = runBlocking {
        JsonMutants.assertReads(fixture("error.json"), { false }) { body ->
            val failure = kotlin.test.assertFailsWith<NetworkRequestException> {
                runBlocking { EnteClient(FakeEnte { json(body, 401) }).verify(server()) }
            }
            kotlin.test.assertEquals(EnteProblem.UNAUTHORIZED, EnteProblem.of(failure))
        }
    }

    @Test
    fun deviceLogReshapedNeverCrashes() {
        val log = EnteDeviceLog.encode(mapOf("media-1" to "1001", "media-2" to null))
        JsonMutants.assertReads(log, { false }) { EnteDeviceLog.decode(it) }
    }
}
