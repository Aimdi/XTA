package com.aimdi.xtanative.networks.ente

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl

class OkHttpEnteHttpTest {
    @Test
    fun downloadsAndSendsBinaryRequestsOverLoopback(): Unit = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val payload = byteArrayOf(10, 20, 30, 40)
        var receivedMethod = ""
        var receivedKey = ""
        var receivedBody = ByteArray(0)

        server.createContext("/media") { ex ->
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.createContext("/api/v1/upload") { ex ->
            receivedMethod = ex.requestMethod
            receivedKey = ex.requestHeaders.getFirst("x-api-key").orEmpty()
            receivedBody = ex.requestBody.readBytes()
            val reply = """{"status":"created","id":"77"}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(201, reply.size.toLong())
            ex.responseBody.use { it.write(reply) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val http = OkHttpEnteHttp()
            val downloaded = http.download("$base/media".toHttpUrl())
            assertEquals(200, downloaded.code)
            assertContentEquals(payload, downloaded.bytes)

            val response = http.send("POST", "$base/api/v1/upload".toHttpUrl(), mapOf("x-api-key" to "k"), payload, "application/octet-stream")
            assertEquals(201, response.code)
            assertEquals("POST", receivedMethod)
            assertEquals("k", receivedKey)
            assertContentEquals(payload, receivedBody)
        } finally {
            server.stop(0)
        }
    }
}
