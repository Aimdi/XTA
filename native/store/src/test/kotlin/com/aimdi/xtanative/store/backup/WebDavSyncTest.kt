package com.aimdi.xtanative.store.backup

import com.aimdi.xtanative.core.x.http.ResponseTooLargeException
import com.aimdi.xtanative.store.StoreDir
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer

/** A WebDAV server in memory: documents by path, each with a strong ETag, and the conditional writes a real one honours. */
private class FakeDav(var etags: Boolean = true, var reachable: Boolean = true) : WebDavHttp {
    val files = HashMap<String, String>()
    val folders = HashSet<String>()
    // Written on the upload's thread, read on the test's.
    val requests: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
    val threads: MutableSet<Thread> = java.util.Collections.synchronizedSet(HashSet())

    /** While set, a PUT to the document waits for it, as a slow upload does. */
    @Volatile
    var mainPutGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Completed once a PUT to the document waits at [mainPutGate]. */
    val mainPutWaiting = kotlinx.coroutines.CompletableDeferred<Unit>()

    /** How a PUT to the document fails, when it should. */
    var mainPut: PutFailure? = null

    /** While set, every GET goes unanswered, as when the link drops for a moment. */
    var getsLost = false
    private val revisions = HashMap<String, Int>()
    private var revision = 0

    override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: String?): WebDavResponse {
        if (!reachable) throw IOException("offline")
        requests += "$method ${url.encodedPath}"
        threads += Thread.currentThread()
        if (headers["authorization"] != "Basic dXNlcjpwYXNz") return WebDavResponse(401)
        val path = url.encodedPath
        return when (method) {
            "GET" -> if (getsLost) throw IOException("reset") else files[path]?.let { WebDavResponse(200, it, tag(path)) } ?: WebDavResponse(404)
            "PUT" -> when (mainPut.also { if (path == "/xta/backup.json") mainPutGate?.let { mainPutWaiting.complete(Unit); it.await() } }.takeIf { path == "/xta/backup.json" }) {
                PutFailure.REFUSED -> WebDavResponse(507)
                PutFailure.LOST -> throw IOException("reset")
                PutFailure.ANSWER_LOST -> put(path, headers, body.orEmpty()).let { throw IOException("reset after write") }
                PutFailure.ANSWER_AND_CHECK_LOST -> put(path, headers, body.orEmpty()).let {
                    getsLost = true
                    throw IOException("reset after write")
                }
                null -> put(path, headers, body.orEmpty())
            }
            "MKCOL" -> WebDavResponse(if (folders.add(path)) 201 else 405)
            "DELETE" -> WebDavResponse(if (files.remove(path) != null) 204 else 404)
            else -> WebDavResponse(405)
        }
    }

    private fun put(path: String, headers: Map<String, String>, body: String): WebDavResponse {
        val parent = path.substringBeforeLast('/')
        if (parent.endsWith(".versions") && parent !in folders) return WebDavResponse(409)
        headers["if-none-match"]?.let { if (path in files) return WebDavResponse(412) }
        headers["if-match"]?.let { if (tag(path) != it) return WebDavResponse(412) }
        files[path] = body
        revisions[path] = ++revision
        return WebDavResponse(201, etag = tag(path))
    }

    private fun tag(path: String): String? = if (etags && path in files) "\"${revisions[path]}\"" else null
}

private enum class PutFailure { REFUSED, LOST, ANSWER_LOST, ANSWER_AND_CHECK_LOST }

private class MemoryBaselines : WebDavBaselines {
    val kept = HashMap<String, String>()
    override suspend fun read(key: String) = kept[key]
    override suspend fun write(key: String, etag: String) {
        kept[key] = etag
    }
}

class WebDavSyncTest {
    private val config = WebDavConfig("https://dav.example/xta/backup.json", "user", "pass")
    private val now = Instant.parse("2026-11-03T10:00:00.123456Z")

    @Test
    fun onlyACompleteHttpsAddressIsTried(): Unit = runBlocking {
        val sync = WebDavSync(FakeDav(), MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.NOT_CONFIGURED, sync.upload(config.copy(password = ""), "{}").outcome)
        assertEquals(WebDavOutcome.INSECURE_URL, sync.upload(config.copy(url = "http://dav.example/b.json"), "{}").outcome)
        assertEquals(WebDavOutcome.UNAUTHORIZED, sync.download(config.copy(password = "wrong")).outcome)
        assertEquals(WebDavOutcome.NOT_FOUND, sync.download(config).outcome)
    }

    @Test
    fun theFirstUploadCreatesTheDocumentAndTheNextKeepsTheOneItReplaces(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"subscriptions":[]}""").outcome)
        val first = server.files["/xta/backup.json"]!!
        assertTrue(first.contains("\"_xtaWebDavHistory\":[]"))

        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"subscriptions":[1]}""").outcome)
        val versions = WebDavSync.versionsIn(server.files["/xta/backup.json"])
        assertEquals(1, versions.size)
        assertEquals("2026-11-03T10:00:00.123Z", versions.single().at)
        assertTrue(versions.single().file.startsWith("${now.epochSecond}123456-"))
        assertEquals(first, server.files["/xta/backup.json.versions/" + versions.single().file])
        assertTrue("MKCOL /xta/backup.json.versions" in server.requests)

        val version = sync.downloadVersion(config, versions.single())
        assertEquals(first, version.body)
    }

    @Test
    fun aDocumentChangedElsewhereIsNeverOverwritten(): Unit = runBlocking {
        val server = FakeDav()
        val mine = WebDavSync(server, MemoryBaselines()) { now }
        val theirs = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, mine.upload(config, "{}").outcome)
        assertEquals(WebDavOutcome.CONFLICT, theirs.upload(config, """{"other":true}""").outcome)
        // Restoring it first is what lets the other device upload.
        theirs.acknowledge(config, theirs.download(config))
        assertEquals(WebDavOutcome.SUCCESS, theirs.upload(config, """{"other":true}""").outcome)
        assertEquals(WebDavOutcome.CONFLICT, mine.upload(config, "{}").outcome)
    }

    @Test
    fun aReplacementThatFailedLeavesNoKeptCopyBehind(): Unit = runBlocking {
        for (failure in listOf(PutFailure.REFUSED, PutFailure.LOST)) {
            val server = FakeDav()
            val sync = WebDavSync(server, MemoryBaselines()) { now }
            assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, "{}").outcome)
            server.mainPut = failure
            assertTrue(!sync.upload(config, """{"next":1}""").isSuccess)
            assertEquals(listOf("/xta/backup.json"), server.files.keys.toList(), "$failure")
            server.mainPut = null
            assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"next":2}""").outcome)
        }
    }

    /** Unanswered and not seen since, the document may have been replaced: the kept copy is then the only one of what it replaced. */
    @Test
    fun aReplacementThatMayHaveLandedKeepsItsCopy(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, "{}").outcome)
        server.mainPut = PutFailure.ANSWER_AND_CHECK_LOST
        assertEquals(WebDavOutcome.NETWORK_ERROR, sync.upload(config, """{"next":1}""").outcome)
        val copy = server.files.keys.single { it != "/xta/backup.json" }
        assertTrue(copy.startsWith("/xta/backup.json.versions/"))
        assertTrue(server.files["/xta/backup.json"]!!.contains("\"next\":1"), "the replacement landed")
    }

    @Test
    fun aReplacementWhoseAnswerWasLostStillCountsAndKeepsItsCopy(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, "{}").outcome)
        server.mainPut = PutFailure.ANSWER_LOST
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"next":1}""").outcome)
        val versions = WebDavSync.versionsIn(server.files["/xta/backup.json"])
        assertTrue(server.files.containsKey("/xta/backup.json.versions/" + versions.single().file))
        server.mainPut = null
        // The baseline moved with it, so the next upload is no conflict.
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"next":2}""").outcome)
    }

    @Test
    fun anUploadLeftWhileItRunsStillKeepsItsBaseline(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, "{}").outcome)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        server.mainPutGate = gate
        val leaving = launch { sync.upload(config, """{"next":1}""") }
        // Signalled, not polled: a count read across threads may never be seen to change.
        server.mainPutWaiting.await()
        leaving.cancel()
        gate.complete(Unit)
        leaving.join()
        server.mainPutGate = null
        assertTrue(server.files["/xta/backup.json"]!!.contains("\"next\":1"))
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"next":2}""").outcome)
    }

    @Test
    fun anUploadIsWorkedOffTheCallersThread(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, """{"notes":["${"a".repeat(1000)}"]}""").outcome)
        assertTrue(Thread.currentThread() !in server.threads)
    }

    @Test
    fun aLongTransferIsNotCutOffWhileItMoves() {
        val client = OkHttpWebDav(okhttp3.OkHttpClient()).client
        assertEquals(0, client.callTimeoutMillis)
        assertTrue(client.readTimeoutMillis > 0 && client.writeTimeoutMillis > 0)
    }

    @Test
    fun aServerWithoutValidatorsIsNotTrusted(): Unit = runBlocking {
        val server = FakeDav(etags = false)
        val sync = WebDavSync(server, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.UNSAFE_SERVER, sync.upload(config, "{}").outcome)
    }

    @Test
    fun noAnswerIsANetworkError(): Unit = runBlocking {
        val sync = WebDavSync(FakeDav(reachable = false), MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.NETWORK_ERROR, sync.download(config).outcome)
        assertEquals(WebDavOutcome.NETWORK_ERROR, sync.upload(config, "{}").outcome)
    }

    @Test
    fun onlyStrongValidatorsCount() {
        assertEquals("\"abc\"", WebDavSync.strongEtag("\"abc\""))
        assertNull(WebDavSync.strongEtag("W/\"abc\""))
        assertEquals(WebDavOutcome.CONFLICT, WebDavSync.outcomeOf(412))
        assertEquals(WebDavOutcome.NOT_FOUND, WebDavSync.outcomeOf(409))
    }

    @Test
    fun baselinesAreKeptOnTheDevice(): Unit = runBlocking {
        val dir = Files.createTempDirectory("dav").toFile()
        try {
            StoredWebDavBaselines(StoreDir(dir)).write("k", "\"1\"")
            assertEquals("\"1\"", StoredWebDavBaselines(StoreDir(dir)).read("k"))
            assertNull(StoredWebDavBaselines(StoreDir(dir)).read("other"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun nextcloudFolderAndRootUrlsResolveToDefaultBackupFile() {
        val folder = WebDavConfig("https://cloud.example.com/remote.php/dav/files/alice/", "alice", "app-pass")
        assertEquals("https://cloud.example.com/remote.php/dav/files/alice/xta-backup.json", folder.address.toString())
        assertTrue(folder.resolvesFolderToDefaultFile)

        val bareRoot = WebDavConfig("https://cloud.example.com/remote.php/dav/files/alice", "alice", "app-pass")
        assertEquals("https://cloud.example.com/remote.php/dav/files/alice/xta-backup.json", bareRoot.address.toString())
        assertTrue(bareRoot.resolvesFolderToDefaultFile)

        val legacyRoot = WebDavConfig("https://cloud.example.com/nextcloud/remote.php/webdav", "alice", "app-pass")
        assertEquals("https://cloud.example.com/nextcloud/remote.php/webdav/xta-backup.json", legacyRoot.address.toString())

        val subFolder = WebDavConfig("https://cloud.example.com/remote.php/dav/files/alice/XTA/", "alice", "app-pass")
        assertEquals("https://cloud.example.com/remote.php/dav/files/alice/XTA/xta-backup.json", subFolder.address.toString())

        val explicit = WebDavConfig("https://dav.example/xta/backup.json", "user", "pass")
        assertEquals("https://dav.example/xta/backup.json", explicit.address.toString())
        assertFalse(explicit.resolvesFolderToDefaultFile)
    }

    @Test
    fun nextcloudSuggestionBuildsFullWebDavPath() {
        assertEquals(
            "https://cloud.example.com/remote.php/dav/files/alice/XTA/xta-backup.json",
            WebDavConfig.nextcloudSuggestion("https://cloud.example.com", "alice"),
        )
        assertEquals(
            "https://example.com/nextcloud/remote.php/dav/files/alice/XTA/xta-backup.json",
            WebDavConfig.nextcloudSuggestion("example.com/nextcloud/", " alice "),
        )
        assertNull(WebDavConfig.nextcloudSuggestion("https://cloud.example.com/remote.php/dav/files/alice/XTA/xta-backup.json", "alice"))
        assertNull(WebDavConfig.nextcloudSuggestion("https://dav.example/xta/backup.json", "user"))
        assertNull(WebDavConfig.nextcloudSuggestion("https://cloud.example.com", "   "))
    }

    @Test
    fun nestedNextcloudFoldersAreCreatedRecursivelyWithoutTouchingDavRoot(): Unit = runBlocking {
        val created = HashSet<String>()
        val files = HashMap<String, String>()
        val requests = ArrayList<String>()
        val davRoot = "/remote.php/dav/files/alice"
        val http = WebDavHttp { method, url, headers, body ->
            val path = url.encodedPath
            requests += "$method $path"
            when (method) {
                "GET" -> files[path]?.let { WebDavResponse(200, it, "\"1\"") } ?: WebDavResponse(404)
                "MKCOL" -> {
                    val parent = path.substringBeforeLast('/')
                    if (parent != davRoot && parent !in created) WebDavResponse(409)
                    else {
                        created += path
                        WebDavResponse(201)
                    }
                }
                "PUT" -> {
                    val parent = path.substringBeforeLast('/')
                    if (parent != davRoot && parent !in created) WebDavResponse(409)
                    else {
                        files[path] = body.orEmpty()
                        WebDavResponse(201, etag = "\"1\"")
                    }
                }
                else -> WebDavResponse(405)
            }
        }
        val nested = WebDavConfig("https://cloud.example.com/remote.php/dav/files/alice/Backups/XTA/xta-backup.json", "alice", "app-pass")
        val sync = WebDavSync(http, MemoryBaselines()) { now }
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(nested, """{"subscriptions":[]}""").outcome)
        assertTrue("MKCOL /remote.php/dav/files/alice/Backups" in requests)
        assertTrue("MKCOL /remote.php/dav/files/alice/Backups/XTA" in requests)
        assertFalse("MKCOL /remote.php/dav/files/alice" in requests)
        assertTrue(files.containsKey("/remote.php/dav/files/alice/Backups/XTA/xta-backup.json"))
    }

    @Test
    fun testConnectionDistinguishesReadyExistingHtmlAndUnauthorized(): Unit = runBlocking {
        val server = FakeDav()
        val sync = WebDavSync(server, MemoryBaselines()) { now }

        val ready = sync.testConnection(config)
        assertTrue(ready.isSuccess)
        assertFalse(ready.remoteFound)

        val unauth = sync.testConnection(config.copy(password = "bad"))
        assertEquals(WebDavOutcome.UNAUTHORIZED, unauth.result.outcome)

        val backupBody = BackupDocument(exportedAt = "2026-11-03T10:00:00.000Z", subscriptions = emptyList()).encode()
        assertEquals(WebDavOutcome.SUCCESS, sync.upload(config, backupBody).outcome)
        val found = sync.testConnection(config)
        assertTrue(found.isSuccess)
        assertTrue(found.remoteFound)
        assertEquals(Instant.parse("2026-11-03T10:00:00.000Z"), found.remoteExportedAt)

        // HTML web page instead of XTA backup JSON
        server.files["/xta/backup.json"] = "<html><body>Nextcloud login</body></html>"
        val html = sync.testConnection(config)
        assertFalse(html.isSuccess)
        assertTrue(html.notBackupDocument)
    }

    @Test
    fun forceUploadOverwritesConflictWhileArchivingServerCopy(): Unit = runBlocking {
        val server = FakeDav()
        val deviceA = WebDavSync(server, MemoryBaselines()) { now }
        val deviceB = WebDavSync(server, MemoryBaselines()) { now }

        assertEquals(WebDavOutcome.SUCCESS, deviceA.upload(config, """{"subscriptions":["a"]}""").outcome)
        val fromA = server.files["/xta/backup.json"]!!
        assertEquals(WebDavOutcome.CONFLICT, deviceB.upload(config, """{"subscriptions":["b"]}""").outcome)

        assertEquals(WebDavOutcome.SUCCESS, deviceB.upload(config, """{"subscriptions":["b"]}""", force = true).outcome)
        val versions = WebDavSync.versionsIn(server.files["/xta/backup.json"])
        assertEquals(1, versions.size)
        assertEquals(fromA, server.files["/xta/backup.json.versions/" + versions.single().file])
    }

    @Test
    fun contentFingerprintIgnoresVolatileMetadataAndKeyOrder() {
        val a = """{"exportedAt":"2026-11-01T00:00:00Z","appVersion":"1.0.27","_xtaWebDavHistory":[],"settings":{"sync.webdav.last_sync_at":"2026-11-01T00:00:00Z","theme.true_black":true},"subscriptions":["x"]}"""
        val b = """{"subscriptions":["x"],"settings":{"theme.true_black":true,"sync.webdav.last_sync_at":"2026-11-29T12:00:00Z"},"appVersion":"1.0.28","exportedAt":"2026-11-29T12:00:00Z"}"""
        val c = """{"subscriptions":["x","y"],"settings":{"theme.true_black":true}}"""
        assertEquals(WebDavSync.contentFingerprint(a), WebDavSync.contentFingerprint(b))
        assertNotEquals(WebDavSync.contentFingerprint(a), WebDavSync.contentFingerprint(c))
    }

    @Test
    fun contentFingerprintIgnoresAutoRefreshedCacheAndTimestampKeys() {
        val base = """{"settings":{"theme.true_black":true,"sync.webdav.last_sync_at":"2026-11-01T00:00:00Z","api.endpoint_registry.cache":"{\"v\":1}","api.endpoint_registry.fetched_at":"2026-11-01T00:00:00Z","plugin.catalogue.cache":"[]","plugin.catalogue.fetched_at":"2026-11-01T00:00:00Z","plugin.repairs.kept":"{}","plugin.repairs.read_at":"2026-11-01T00:00:00Z"}}"""
        val refreshed = """{"settings":{"theme.true_black":true,"sync.webdav.last_sync_at":"2026-12-01T00:00:00Z","api.endpoint_registry.cache":"{\"v\":2}","api.endpoint_registry.fetched_at":"2026-12-01T00:00:00Z","plugin.catalogue.cache":"[1]","plugin.catalogue.fetched_at":"2026-12-01T00:00:00Z","plugin.repairs.kept":"{\"x\":1}","plugin.repairs.read_at":"2026-12-01T00:00:00Z"}}"""
        val realChange = """{"settings":{"theme.true_black":false}}"""
        assertEquals(WebDavSync.contentFingerprint(base), WebDavSync.contentFingerprint(refreshed))
        assertNotEquals(WebDavSync.contentFingerprint(base), WebDavSync.contentFingerprint(realChange))
    }

    @Test
    fun uploadReturnsDownloadFailureInsteadOfUnsafeServerWhenPutOmitsEtag(): Unit = runBlocking {
        // Transient network failure during ETag verification GET -> NETWORK_ERROR, not UNSAFE_SERVER
        var getCount = 0
        val networkDrop = WebDavHttp { method, _, _, _ ->
            when (method) {
                "GET" -> if (++getCount == 1) WebDavResponse(404) else throw IOException("reset")
                "PUT" -> WebDavResponse(201, etag = null)
                else -> WebDavResponse(405)
            }
        }
        assertEquals(
            WebDavOutcome.NETWORK_ERROR,
            WebDavSync(networkDrop, MemoryBaselines()) { now }.upload(config, "{}").outcome,
        )

        // Server 503 during ETag verification GET -> SERVER_ERROR, not UNSAFE_SERVER
        getCount = 0
        val serverError = WebDavHttp { method, _, _, _ ->
            when (method) {
                "GET" -> if (++getCount == 1) WebDavResponse(404) else WebDavResponse(503)
                "PUT" -> WebDavResponse(201, etag = null)
                else -> WebDavResponse(405)
            }
        }
        val failed = WebDavSync(serverError, MemoryBaselines()) { now }.upload(config, "{}")
        assertEquals(WebDavOutcome.SERVER_ERROR, failed.outcome)
        assertEquals("HTTP 503", failed.detail)

        // Successful GET that still omits a strong ETag -> UNSAFE_SERVER
        getCount = 0
        val missingEtag = WebDavHttp { method, _, _, _ ->
            when (method) {
                "GET" -> if (++getCount == 1) WebDavResponse(404) else WebDavResponse(200, "{}", etag = null)
                "PUT" -> WebDavResponse(201, etag = null)
                else -> WebDavResponse(405)
            }
        }
        assertEquals(
            WebDavOutcome.UNSAFE_SERVER,
            WebDavSync(missingEtag, MemoryBaselines()) { now }.upload(config, "{}").outcome,
        )
    }

    @Test
    fun okHttpWebDavDisablesSslDowngradeRedirects(): Unit = runBlocking {
        assertFalse(OkHttpWebDav(OkHttpClient()).client.followSslRedirects)

        val tempDir = Files.createTempDirectory("dav-tls").toFile()
        val keystoreFile = File(tempDir, "test.p12")
        val pass = "testpass".toCharArray()
        val httpHit = AtomicBoolean(false)
        val httpTarget = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                httpHit.set(true)
                exchange.sendResponseHeaders(200, 2)
                exchange.responseBody.use { it.write("ok".toByteArray()) }
            }
            start()
        }
        var httpsServer: HttpsServer? = null
        try {
            val keytool = File(System.getProperty("java.home"), "bin/keytool").path
            val exit = ProcessBuilder(
                keytool, "-genkeypair", "-alias", "dav", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", keystoreFile.path,
                "-storepass", String(pass), "-dname", "CN=127.0.0.1", "-ext", "SAN=IP:127.0.0.1",
            ).redirectErrorStream(true).start().waitFor()
            assertEquals(0, exit, "ephemeral keystore generation failed")

            val keyStore = KeyStore.getInstance("PKCS12").apply {
                keystoreFile.inputStream().use { load(it, pass) }
            }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keyStore, pass) }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keyStore) }
            val trustManager = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
            val sslContext = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, tmf.trustManagers, null) }

            httpsServer = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                httpsConfigurator = HttpsConfigurator(sslContext)
                createContext("/") { exchange ->
                    exchange.responseHeaders.add("Location", "http://127.0.0.1:${httpTarget.address.port}/downgraded")
                    exchange.sendResponseHeaders(307, -1)
                    exchange.close()
                }
                start()
            }

            val tlsClient = OkHttpClient.Builder()
                .sslSocketFactory(sslContext.socketFactory, trustManager)
                .hostnameVerifier { host, _ -> host == "127.0.0.1" }
                .build()
            val dav = OkHttpWebDav(tlsClient)
            assertFalse(dav.client.followSslRedirects)

            val response = dav.send(
                "PUT",
                "https://127.0.0.1:${httpsServer.address.port}/xta-backup.json".toHttpUrl(),
                mapOf("authorization" to "Basic dXNlcjpwYXNz", "content-type" to "application/json"),
                """{"accounts":["secret"]}""",
            )
            assertEquals(307, response.code)
            assertFalse(httpHit.get(), "HTTPS->HTTP 307 redirect must never be followed")
        } finally {
            httpsServer?.stop(0)
            httpTarget.stop(0)
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun okHttpWebDavRequestsIdentityEncodingAndUsesOcEtagFallback(): Unit = runBlocking {
        var seenAcceptEncoding: String? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            seenAcceptEncoding = chain.request().header("Accept-Encoding")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("ETag", "W/\"weak-by-proxy\"")
                .header("OC-ETag", "\"strong-nextcloud\"")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        val response = OkHttpWebDav(client).send("GET", "https://cloud.example.com/remote.php/dav/files/alice/xta-backup.json".toHttpUrl(), emptyMap(), null)
        assertEquals("identity", seenAcceptEncoding)
        assertEquals("\"strong-nextcloud\"", response.etag)
    }

    @Test
    fun okHttpWebDavRefusesAnAnswerLongerThanABackupWithoutReadingIt(): Unit = runBlocking {
        val unread = object : okio.Source {
            override fun read(sink: okio.Buffer, byteCount: Long): Long = error("read although announced too long")

            override fun timeout() = okio.Timeout.NONE

            override fun close() = Unit
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(unread.buffer().asResponseBody("application/json".toMediaType(), OkHttpWebDav.MAX_BODY_BYTES + 1))
                .build()
        }.build()
        assertFailsWith<ResponseTooLargeException> {
            OkHttpWebDav(client).send("GET", "https://cloud.example.com/remote.php/dav/files/alice/xta-backup.json".toHttpUrl(), emptyMap(), null)
        }
    }

    @Test
    fun syncStateStorePersistsAutoSyncAndLastStatus(): Unit = runBlocking {
        val dir = Files.createTempDirectory("dav-state").toFile()
        try {
            val first = WebDavSyncStateStore(StoreDir(dir))
            first.update {
                var next = it.copy(
                    autoSync = true,
                    lastSyncedHash = "abc123",
                    lastAction = WebDavSyncAction.MERGED,
                    lastSuccessAt = "2026-11-29T19:00:00.000Z",
                    lastBytes = 4096L,
                    lastSubscriptions = 12,
                    lastGroups = 3,
                    lastSavedPosts = 8,
                )
                repeat(8) { i ->
                    next = next.withHistoryEntry(
                        WebDavSyncLogEntry(
                            at = "2026-11-29T19:0$i:00.000Z",
                            action = if (i == 0) WebDavSyncAction.FAILED else WebDavSyncAction.UPLOADED,
                            error = if (i == 0) WebDavOutcome.NETWORK_ERROR else null,
                            bytes = if (i == 0) null else 1000L + i,
                        ),
                    )
                }
                next
            }
            val reloaded = WebDavSyncStateStore(StoreDir(dir)).load()
            assertTrue(reloaded.autoSync)
            assertEquals("abc123", reloaded.lastSyncedHash)
            assertEquals(WebDavSyncAction.MERGED, reloaded.lastAction)
            assertEquals("2026-11-29T19:00:00.000Z", reloaded.lastSuccessAt)
            assertEquals(4096L, reloaded.lastBytes)
            assertEquals(12, reloaded.lastSubscriptions)
            assertEquals(3, reloaded.lastGroups)
            assertEquals(8, reloaded.lastSavedPosts)
            assertEquals(WebDavSyncState.MAX_HISTORY, reloaded.history.size)
            assertEquals("2026-11-29T19:07:00.000Z", reloaded.history.first().at)
            assertNotNull(reloaded.lastSyncedHash)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aDamagedSyncStateReadsAsNoSyncYetAndFieldsOfTheWrongKindAreLeftOut(): Unit = runBlocking {
        val dir = Files.createTempDirectory("dav-state").toFile()
        val file = File(dir, "sync/webdav-state.json").apply { parentFile.mkdirs() }
        listOf("""{"autoSync":true,"lastSyncedHash":"ab""", "", "\u0000\u0001\u00fe", "[1,2]").forEach { damaged ->
            file.writeText(damaged)
            assertEquals(WebDavSyncState(), WebDavSyncStateStore(StoreDir(dir)).load())
        }
        file.writeText("""{"autoSync":"yes","lastSyncedHash":5,"lastBytes":"many","lastAction":"MERGED","history":[3,{"at":"t","action":"NEWER"},{"at":"t","action":"UPLOADED","bytes":"x"}],"newer":{}}""")
        val read = WebDavSyncStateStore(StoreDir(dir)).load()
        assertFalse(read.autoSync)
        assertNull(read.lastSyncedHash)
        assertNull(read.lastBytes)
        assertEquals(WebDavSyncAction.MERGED, read.lastAction)
        assertEquals(listOf(WebDavSyncLogEntry("t", WebDavSyncAction.UPLOADED)), read.history)
        dir.deleteRecursively()
    }

    @Test
    fun aSyncStateThatCannotBeOpenedIsNotWrittenOver(): Unit = runBlocking {
        val dir = Files.createTempDirectory("dav-state").toFile()
        WebDavSyncStateStore(StoreDir(dir)).update { it.copy(autoSync = true, lastSyncedHash = "kept") }
        val file = File(dir, "sync/webdav-state.json")
        val before = file.readText()
        Files.setPosixFilePermissions(file.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("---------"))
        try {
            if (file.canRead()) return@runBlocking // run as root: nothing to test
            val shut = WebDavSyncStateStore(StoreDir(dir))
            assertEquals(WebDavSyncState(), shut.load())
            shut.update { it.copy(lastAction = WebDavSyncAction.FAILED) }
        } finally {
            Files.setPosixFilePermissions(file.toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))
        }
        assertEquals(before, file.readText())
        dir.deleteRecursively()
    }
}
