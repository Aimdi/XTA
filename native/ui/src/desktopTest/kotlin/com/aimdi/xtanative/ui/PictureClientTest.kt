package com.aimdi.xtanative.ui

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import okhttp3.Request

class PictureClientTest {
    /** E-Hentai's `fullimg`, asked for with the reader's cookies, sends the picture on to an image server a volunteer runs. */
    @Test
    fun aPictureRedirectedToAnotherSiteArrivesWithoutTheSitesCookies() {
        val seen = mutableListOf<String?>()
        val imageServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestHeaders.getFirst("Cookie")
                exchange.sendResponseHeaders(200, 2)
                exchange.responseBody.use { it.write("ok".toByteArray()) }
            }
            start()
        }
        val site = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestHeaders.getFirst("Cookie")
                // Another host name for the same machine: to the client, another site.
                exchange.responseHeaders.add("Location", "http://localhost:${imageServer.address.port}/om/1/picture.jpg")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            start()
        }
        try {
            val request = Request.Builder().url("http://127.0.0.1:${site.address.port}/fullimg/1/1/key/picture.jpg")
                .header("Cookie", "ipb_member_id=1; ipb_pass_hash=secret")
                .build()
            val code = pictureClient.newCall(request).execute().use { it.code }
            assertEquals(200, code)
            assertEquals(listOf("ipb_member_id=1; ipb_pass_hash=secret", null), seen, "the site has them; the server it sent the picture on to does not")
        } finally {
            site.stop(0)
            imageServer.stop(0)
        }
    }
}
