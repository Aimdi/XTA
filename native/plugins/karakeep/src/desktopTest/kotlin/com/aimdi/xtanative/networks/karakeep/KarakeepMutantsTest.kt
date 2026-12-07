package com.aimdi.xtanative.networks.karakeep

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/**
 * The reader's Karakeep answers reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type reads as what is
 * left, or fails as a [NetworkRequestException] or a
 * [NotKarakeepException], never a crash.
 */
class KarakeepMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is NetworkRequestException || it is NotKarakeepException }

    private fun fixture(name: String) = javaClass.getResource("/karakeep/$name")!!.readText()

    /** A Karakeep that answers every request with [body] and [code], typed as JSON. */
    private class Answering(private val body: String, private val code: Int) : XHttp {
        private fun answer() = XResponse(code, body, mapOf("content-type" to listOf("application/json; charset=utf-8")))

        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = answer()

        override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String) = answer()
    }

    private val server = KarakeepServer.of("k.example.com", "k")!!

    private fun reads(name: String, code: Int = 200, read: suspend KarakeepClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name), typed) { body -> runBlocking { KarakeepClient(Answering(body, code)).read() } }

    @Test
    fun aSavedBookmarkReshapedNeverCrashes() {
        reads("bookmark_created.json", 201) { saveLink(server, "https://x.com/jack/status/20", "Jack") }
        reads("bookmark_existing.json") { saveLink(server, "https://example.com") }
    }

    @Test
    fun theBookmarksProbeReshapedNeverCrashes() {
        reads("bookmarks.json") { verify(server) }
    }
}
