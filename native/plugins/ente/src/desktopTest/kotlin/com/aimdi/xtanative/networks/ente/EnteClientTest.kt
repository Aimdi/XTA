package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class EnteClientTest {
    @Test
    fun verifiesHealthyMcpEnteServerAndSendsApiKeyHeader(): Unit = runBlocking {
        val http = FakeEnte { json(fixture("health_ok.json")) }
        EnteClient(http).verify(server())
        assertEquals("/api/v1/health", http.sent.single().url.encodedPath)
        assertEquals("secret-key", http.sent.single().headers["x-api-key"])
    }

    @Test
    fun rejectsHtmlPagesAndNonEnteJsonAsBadServer(): Unit = runBlocking {
        val html = FakeEnte { XResponse(200, "<html>router login</html>") }
        assertEquals(EnteProblem.BAD_SERVER, EnteProblem.of(assertFailsWith<NotEnteException> { EnteClient(html).verify(server()) }))

        val otherApp = FakeEnte { json("""{"status":"ok","service":"something-else"}""") }
        assertEquals(EnteProblem.BAD_SERVER, EnteProblem.of(assertFailsWith<NotEnteException> { EnteClient(otherApp).verify(server()) }))
    }

    @Test
    fun treatsRateLimit429WithEmptyBodyAsServerErrorNotBadServer(): Unit = runBlocking {
        val resting = FakeEnte { XResponse(429, "", mapOf("x-xta-resting" to listOf("1"))) }
        val failure = assertFailsWith<NetworkRequestException> { EnteClient(resting).verify(server()) }
        assertEquals(429, failure.code)
        assertEquals(EnteProblem.SERVER, EnteProblem.of(failure))
    }

    @Test
    fun mapsAuthNotFoundServerAndNetworkFailures(): Unit = runBlocking {
        val unauth = FakeEnte { json(fixture("error.json"), 401) }
        assertEquals(EnteProblem.UNAUTHORIZED, EnteProblem.of(assertFailsWith<NetworkRequestException> { EnteClient(unauth).verify(server()) }))

        val missing = FakeEnte { json("{}", 404) }
        assertEquals(EnteProblem.BAD_SERVER, EnteProblem.of(assertFailsWith<NetworkRequestException> { EnteClient(missing).verify(server()) }))

        val broken = FakeEnte { json("""{"error":"boom"}""", 502) }
        assertEquals(EnteProblem.SERVER, EnteProblem.of(assertFailsWith<NetworkRequestException> { EnteClient(broken).verify(server()) }))

        val offline = FakeEnte { throw IOException("unreachable") }
        assertEquals(EnteProblem.NETWORK, EnteProblem.of(assertFailsWith<IOException> { EnteClient(offline).verify(server()) }))
    }

    @Test
    fun uploadsMultipartWithAlbumAndDistinguishesCreatedFromDuplicate(): Unit = runBlocking {
        val createdHttp = FakeEnte { json(fixture("upload_created.json"), 201) }
        val created = EnteClient(createdHttp).upload(server(), byteArrayOf(1, 2, 3), "photo.jpg", "m1", Instant.EPOCH, albumName = "Art")
        assertEquals(EnteUploadResult(EnteUploadOutcome.CREATED, "1001"), created)
        val bodyText = createdHttp.sent.single().body.decodeToString()
        assertTrue("name=\"album\"\r\n\r\nArt" in bodyText)
        assertTrue("name=\"file\"; filename=\"photo.jpg\"" in bodyText)

        val dupHttp = FakeEnte { json(fixture("upload_duplicate.json"), 200) }
        val dup = EnteClient(dupHttp).upload(server(), byteArrayOf(1, 2, 3), "photo.jpg", "m1", Instant.EPOCH)
        assertEquals(EnteUploadResult(EnteUploadOutcome.DUPLICATE, "1001"), dup)
    }

    @Test
    fun ensuresAndAddsToAlbum(): Unit = runBlocking {
        val http = FakeEnte { req ->
            when (req.url.encodedPath) {
                "/api/v1/albums" -> json(fixture("album_created.json"), 201)
                "/api/v1/albums/101/files" -> json(fixture("album_files.json"), 200)
                else -> json("{}", 404)
            }
        }
        val client = EnteClient(http)
        assertEquals("101", client.ensureAlbum(server(), "Art"))
        assertTrue(client.addToAlbum(server(), "101", listOf("1001")))
    }
}
