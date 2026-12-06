package com.aimdi.xtanative.core.x.http

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl

class CredentialGuardTest {
    @Test
    fun aHopStaysOnTheSiteWithinItsDomainAndNeverDownToHttp() {
        assertTrue(CredentialGuard.sameSite("x.com", true, "x.com", true))
        assertTrue(CredentialGuard.sameSite("x.com", true, "api.x.com", true))
        assertTrue(CredentialGuard.sameSite("api.x.com", true, "x.com", true))
        assertFalse(CredentialGuard.sameSite("x.com", true, "elsewhere.example", true))
        assertFalse(CredentialGuard.sameSite("x.com", true, "x.com", false), "https down to http")
        assertFalse(CredentialGuard.sameSite("x.com", true, "evilx.com", true))
        assertFalse(CredentialGuard.sameSite("192.168.1.10", false, "10.9.1.10", false), "an address has no domain above it")
        assertTrue(CredentialGuard.sameSite("192.168.1.10", false, "192.168.1.10", false))
    }

    @Test
    fun aRedirectToAnotherHostArrivesWithoutTheCookie() = runBlocking {
        val seen = mutableListOf<String?>()
        val keys = mutableListOf<String?>()
        val elsewhere = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestHeaders.getFirst("Cookie")
                keys += exchange.requestHeaders.getFirst("x-api-key")
                exchange.sendResponseHeaders(200, 2)
                exchange.responseBody.use { it.write("ok".toByteArray()) }
            }
            start()
        }
        val site = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestHeaders.getFirst("Cookie")
                keys += exchange.requestHeaders.getFirst("x-api-key")
                // Another host name for the same machine: to the client, another site.
                exchange.responseHeaders.add("Location", "http://localhost:${elsewhere.address.port}/landed")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            start()
        }
        try {
            val answer = OkHttpXHttp().get("http://127.0.0.1:${site.address.port}/start".toHttpUrl(), mapOf("Cookie" to "auth_token=secret", "x-api-key" to "immich-key"), followRedirects = true)
            assertEquals(200, answer.code)
            assertEquals(listOf("auth_token=secret", null), seen, "the site it was sent to has it; the one it was sent on to does not")
            assertEquals(listOf("immich-key", null), keys, "nor a server's API key (Immich's)")
        } finally {
            site.stop(0)
            elsewhere.stop(0)
        }
    }
}
