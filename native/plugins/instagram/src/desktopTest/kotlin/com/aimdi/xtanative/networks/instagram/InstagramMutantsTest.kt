package com.aimdi.xtanative.networks.instagram

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * Instagram's answers reshaped one field at a time ([JsonMutants]): a field
 * removed, null or of another type reads as what is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 */
class InstagramMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/instagram/$name")!!.readText()

    private fun reads(name: String, read: suspend InstagramClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { InstagramClient(XHttp { _, _, _ -> XResponse(200, body) }).read() } }

    @Test
    fun aWebProfileReshapedNeverCrashes() {
        reads("web_profile_info.json") { profile("instagram") }
        reads("web_profile_info.json") { profileMedia("instagram") }
    }

    @Test
    fun aUserFeedReshapedNeverCrashes() {
        reads("feed_user.json") { userFeed("25025320", "QWE") }
    }

    @Test
    fun aSearchReshapedNeverCrashes() {
        reads("topsearch.json") { searchUsers("instagram") }
    }

    @Test
    fun exploreReshapedNeverCrashes() {
        reads("explore_grid.json") { exploreFeed() }
    }
}
