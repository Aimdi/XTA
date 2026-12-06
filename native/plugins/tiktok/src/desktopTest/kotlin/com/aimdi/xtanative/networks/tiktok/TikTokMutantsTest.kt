package com.aimdi.xtanative.networks.tiktok

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking

/**
 * TikTok's answers reshaped one field at a time ([JsonMutants]): the web
 * API's JSON and the JSON its pages carry for the web app. A field removed,
 * null or of another type reads as what is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 */
class TikTokMutantsTest {
    private val rehydration = Regex("""<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    private fun fixture(name: String) = javaClass.getResource("/tiktok/$name")!!.readText()

    private fun client(body: String) = TikTokClient(XHttp { _, _, _ -> XResponse(200, body) }, TikTokSession(deviceId = "7300000000000000000"))

    private fun reads(json: String, read: suspend TikTokClient.() -> Unit) =
        JsonMutants.assertReads(json) { body -> runBlocking { client(body).read() } }

    /** [read] on [name] with the web app's JSON it carries reshaped. */
    private fun pageReads(name: String, read: suspend TikTokClient.() -> Unit) {
        val page = fixture(name)
        val json = assertNotNull(rehydration.find(page)?.groupValues?.get(1), "$name carries the web app's JSON")
        JsonMutants.assertReads(json) { mutant -> runBlocking { client(page.replace(json, mutant)).read() } }
    }

    @Test
    fun aCreatorListReshapedNeverCrashes() {
        reads(fixture("item_list.json")) { creatorItems("MS4wLjABAAAAv7iSuuXDJGDvJkmH_vz1qkDZYo1apxgzaxdBSeIuPiM") }
    }

    @Test
    fun suggestionsAndDiscoverReshapedNeverCrash() {
        reads(fixture("suggest_preview.json")) { suggestQueries("cats") }
        reads(fixture("suggest_guide.json")) { trendingQueries() }
        reads(fixture("discover.json")) { discoverUsers() }
    }

    @Test
    fun pagesReshapedNeverCrash() {
        pageReads("profile.html") { profile("tiktok") }
        pageReads("video.html") { video("7300000000000000001", "tiktok") }
    }
}
