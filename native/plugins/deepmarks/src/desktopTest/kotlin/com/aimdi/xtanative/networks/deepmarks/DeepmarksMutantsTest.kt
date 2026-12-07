package com.aimdi.xtanative.networks.deepmarks

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/**
 * The reader's Deepmarks answers reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type reads as what is
 * left, or fails as a [com.aimdi.xtanative.networks.NetworkRequestException],
 * never a crash.
 */
class DeepmarksMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/deepmarks/$name")!!.readText()

    /** A Deepmarks that answers every request with [body], typed as JSON. */
    private class Answering(private val body: String) : XHttp {
        private fun answer() = XResponse(200, body, mapOf("content-type" to listOf("application/json")))

        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = answer()

        override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String) = answer()
    }

    private val account = DeepmarksAccount.of("", "dmk_live_x")!!

    private val event = Nostr.signWebBookmark(
        secretKeyHex = "67dea2ed018072d675f5415ecfaed7d2597555e202d85b3d65ea4e58d2d92ffa",
        url = "https://x.com/jack/status/20",
        title = "Jack (@jack): just setting up my twttr",
        now = Instant.parse("2026-07-25T00:00:00Z"),
    )

    private fun reads(name: String, read: suspend DeepmarksClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { DeepmarksClient(Answering(body)).read() } }

    @Test
    fun aPublishedBookmarkReshapedNeverCrashes() {
        reads("publish.json") { publishBookmark(account, event).reachedNoRelay }
        reads("publish_no_relay.json") { publishBookmark(account, event).reachedNoRelay }
    }

    @Test
    fun theBookmarksProbeReshapedNeverCrashes() {
        reads("bookmarks.json") { verify(account) }
    }
}
