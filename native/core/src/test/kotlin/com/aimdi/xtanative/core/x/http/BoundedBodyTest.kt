package com.aimdi.xtanative.core.x.http

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer

class BoundedBodyTest {
    /** Zeros without end, counting what was read. */
    private class Endless : Source {
        var read = 0L

        override fun read(sink: Buffer, byteCount: Long): Long {
            sink.write(ByteArray(byteCount.toInt()))
            read += byteCount
            return byteCount
        }

        override fun timeout() = Timeout.NONE

        override fun close() = Unit
    }

    /** A body that must not be read at all. */
    private object Untouchable : Source {
        override fun read(sink: Buffer, byteCount: Long): Long = error("read although its length was announced too long")

        override fun timeout() = Timeout.NONE

        override fun close() = Unit
    }

    @Test
    fun aBodyAtTheLimitIsReadInTheCharsetItNames() {
        val latin = "café".toByteArray(Charsets.ISO_8859_1)
        val body = Buffer().write(latin).asResponseBody("text/plain; charset=ISO-8859-1".toMediaType(), -1)
        assertEquals("café", body.textUpTo(latin.size.toLong()))
    }

    @Test
    fun aBodyOneByteOverTheLimitFails() {
        val body = Buffer().writeUtf8("12345").asResponseBody(null, -1)
        assertEquals(4, assertFailsWith<ResponseTooLargeException> { body.textUpTo(4) }.limit)
    }

    @Test
    fun aBodyThatAnnouncesMoreThanTheLimitIsRefusedUnread() {
        val body = Untouchable.buffer().asResponseBody(null, 1_001)
        assertFailsWith<ResponseTooLargeException> { body.textUpTo(1_000) }
    }

    @Test
    fun anEndlessBodyIsGivenUpJustPastTheLimit() {
        val endless = Endless()
        assertFailsWith<ResponseTooLargeException> { endless.buffer().asResponseBody(null, -1).textUpTo(100_000) }
        assertTrue(endless.read <= 100_000 + 2 * 8_192, "read ${endless.read} bytes")
    }

    @Test
    fun okHttpXHttpGivesUpAnEndlessAnswerOnceAndDoesNotAskAgain() = runBlocking {
        val asked = AtomicInteger()
        val endless = Endless()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            asked.incrementAndGet()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(endless.buffer().asResponseBody("application/json".toMediaType(), -1))
                .build()
        }.build()
        assertFailsWith<ResponseTooLargeException> { OkHttpXHttp(client).get("https://feeds.example/endless".toHttpUrl(), emptyMap(), followRedirects = true) }
        assertEquals(1, asked.get(), "a server that sent too much once is not asked again")
        assertTrue(endless.read <= OkHttpXHttp.MAX_BODY_BYTES + 2 * 8_192, "read ${endless.read} bytes")
    }

    @Test
    fun okHttpXHttpRefusesAnAnswerAnnouncedTooLongWithoutReadingIt() = runBlocking {
        val asked = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                asked.incrementAndGet()
                exchange.sendResponseHeaders(200, OkHttpXHttp.MAX_BODY_BYTES + 1)
                // The headers and a first few bytes go out; the rest never comes.
                runCatching {
                    exchange.responseBody.write(ByteArray(16))
                    exchange.responseBody.flush()
                }
                runCatching { exchange.close() }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${server.address.port}/huge".toHttpUrl()
            assertFailsWith<ResponseTooLargeException> { OkHttpXHttp().get(url, emptyMap(), followRedirects = false) }
            assertEquals(1, asked.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun okHttpXHttpStillReadsAnOrdinaryAnswer() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val answer = """{"ok":"ü"}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
                exchange.sendResponseHeaders(200, answer.size.toLong())
                exchange.responseBody.use { it.write(answer) }
            }
            start()
        }
        try {
            val answer = OkHttpXHttp().get("http://127.0.0.1:${server.address.port}/".toHttpUrl(), emptyMap(), followRedirects = false)
            assertEquals(200, answer.code)
            assertEquals("""{"ok":"ü"}""", answer.body)
        } finally {
            server.stop(0)
        }
    }
}
