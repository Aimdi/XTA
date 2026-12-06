package com.aimdi.xtanative.networks.hackernews

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * Every read of the client on its fixtures reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type answers what is
 * left, or fails as a [com.aimdi.xtanative.networks.NetworkRequestException],
 * never a crash.
 */
class HnMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/hackernews/$name")!!.readText()

    private fun reads(name: String, read: suspend HackerNewsClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { HackerNewsClient(XHttp { _, _, _ -> XResponse(200, body) }).read() } }

    @Test
    fun anAlgoliaPageReshapedNeverCrashes() {
        reads("front_page.json") { feed(HnFeed.TOP) }
        reads("front_page.json") { search("dropbox") }
    }

    @Test
    fun aThreadReshapedNeverCrashes() {
        reads("thread.json") { thread(10) }
    }

    @Test
    fun aUserReshapedNeverCrashes() {
        reads("user_pg.json") { user("pg") }
    }

    @Test
    fun aBestStoryReshapedNeverCrashes() {
        JsonMutants.assertReads(fixture("item_1.json")) { body ->
            val http = XHttp { url, _, _ -> XResponse(200, if (url.encodedPath.endsWith("beststories.json")) "[1]" else body) }
            runBlocking { HackerNewsClient(http).feed(HnFeed.BEST) }
        }
    }
}
