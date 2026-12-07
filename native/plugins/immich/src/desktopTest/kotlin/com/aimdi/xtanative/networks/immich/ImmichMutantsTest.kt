package com.aimdi.xtanative.networks.immich

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.plugins.immich.ImmichDeviceLog
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * The reader's Immich answers reshaped one field at a time ([JsonMutants]):
 * a field removed, null or of another type reads as what is left, or fails
 * as a [NetworkRequestException] or a [NotImmichException], never a crash.
 * The device's own log of what it sent reads whatever is left of it.
 */
class ImmichMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is NetworkRequestException || it is NotImmichException }

    private fun reads(name: String, code: Int = 200, read: suspend ImmichClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name), typed) { body -> runBlocking { ImmichClient(FakeImmich { json(body, code) }).read() } }

    @Test
    fun anUploadsAnswerReshapedNeverCrashes() {
        val upload: suspend ImmichClient.() -> Unit = { upload(server(), byteArrayOf(1, 2, 3), "photo.jpg", "media-1", Instant.EPOCH) }
        reads("asset_created.json", 201, upload)
        reads("asset_duplicate.json", read = upload)
    }

    @Test
    fun theAlbumListReshapedNeverCrashes() {
        reads("albums.json") { ensureAlbum(server(), "art") }
        reads("albums.json") { ensureAlbum(server(), "New") }
    }

    @Test
    fun aMadeAlbumReshapedNeverCrashes() {
        JsonMutants.assertReads(fixture("album_created.json"), typed) { body ->
            val http = FakeImmich { if (it.method == "GET") json("[]") else json(body, 201) }
            runBlocking { ImmichClient(http).ensureAlbum(server(), "New") }
        }
    }

    @Test
    fun theProbeReshapedNeverCrashes() {
        reads("users_me.json") { verify(server()) }
    }

    @Test
    fun theDeviceLogReshapedNeverCrashes() {
        val log = ImmichDeviceLog.encode(mapOf("media-1" to "f5a3c9e2-7b1d-4e8f-a0c6-3d9b2e4f6a18", "media-2" to null))
        JsonMutants.assertReads(log, { false }) { ImmichDeviceLog.decode(it) }
    }
}
