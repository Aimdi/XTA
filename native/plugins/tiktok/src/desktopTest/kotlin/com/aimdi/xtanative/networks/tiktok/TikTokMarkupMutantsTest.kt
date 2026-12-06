package com.aimdi.xtanative.networks.tiktok

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.jsoup.parser.Parser

/**
 * TikTok's profile and video pages as the site might send them broken
 * ([MarkupMutants]): an element removed, renamed, doubled or nested
 * thousands deep, the web app's script without its id or cut short, the
 * page cut short. The client reads what is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash or
 * a read without end. ([TikTokMutantsTest] reshapes the JSON the pages
 * carry.)
 */
class TikTokMarkupMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/tiktok/$name")!!.readText()

    private fun client(body: String) = TikTokClient(XHttp { _, _, _ -> XResponse(200, body) }, TikTokSession(deviceId = "7300000000000000000"))

    @Test
    fun pagesReshapedNeverCrash() {
        MarkupMutants.assertReads(fixture("profile.html"), Parser::htmlParser) { page ->
            TikTokParser.profileHtml(page)
            runBlocking { client(page).profile("tiktok") }
        }
        MarkupMutants.assertReads(fixture("video.html"), Parser::htmlParser) { page ->
            TikTokParser.videoHtml(page)
            runBlocking { client(page).video("7300000000000000001", "tiktok") }
        }
    }
}
