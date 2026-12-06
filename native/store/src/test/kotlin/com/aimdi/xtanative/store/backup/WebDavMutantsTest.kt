package com.aimdi.xtanative.store.backup

import com.aimdi.xtanative.store.Mutated
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/**
 * What a WebDAV server hands back during a sync is whatever is on it: every
 * mutant of the document a sync keeps there is probed, its versions listed
 * and fetched, and replaced by the next upload as a sync does it, without a
 * crash and without a failure that the server never gave.
 */
class WebDavMutantsTest {
    private val config = WebDavConfig("https://dav.example/xta/xta-backup.json", "user", "pass")
    private val local = BackupDocument(exportedAt = "2026-11-02T00:00:00.000Z", subscriptions = listOf(UserSubscriptionRow("1", "a", "A"))).encode()

    /** What an earlier sync left on the server: XTA's export with the versions it kept. */
    private val synced = BackupDocument.parse(resource("/backup/xta_full.json"))!!.copy(
        webDavHistory = listOf(
            WebDavVersion("1754300000000000-" + "a".repeat(64) + ".json", "2026-08-04T09:30:00.000Z"),
            WebDavVersion("1754200000000000-" + "b".repeat(64) + ".json", "2026-08-03T09:30:00.000Z"),
        ),
    ).encode()

    @Test
    fun everyMutantOfTheServersDocumentIsProbedAndReplacedAsASyncDoes() = Mutated.assertNoCrashes(
        Mutated.run("server's document", synced, cap = Mutated.ON_DISK) { remote ->
            runBlocking {
                val server = OneDocument(remote)
                val sync = WebDavSync(server, Baselines(WebDavSync.baselineKey(config), "\"1\""))
                sync.testConnection(config)
                WebDavSync.versionsIn(sync.download(config).body).forEach { sync.downloadVersion(config, it) }
                val sent = sync.upload(config, local)
                check(sent.isSuccess) { "the upload over it ended ${sent.outcome}, which the server never answered" }
                BackupDocument.parse(server.document)!!.webDavHistory!!.forEach { XtaTime.parse(it.at) }
            }
        },
    )

    /** One document on a server that keeps every version asked of it, with a strong ETag that changes on each write. */
    private class OneDocument(var document: String) : WebDavHttp {
        private var revision = 1

        override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: String?): WebDavResponse {
            val main = url.encodedPath == "/xta/xta-backup.json"
            return when (method) {
                "GET" -> if (main) WebDavResponse(200, document, "\"$revision\"") else WebDavResponse(200, document, "\"v\"")
                "PUT" -> if (main) {
                    document = body.orEmpty()
                    WebDavResponse(201, etag = "\"${++revision}\"")
                } else {
                    WebDavResponse(201, etag = "\"v\"")
                }
                "DELETE" -> WebDavResponse(204)
                else -> WebDavResponse(405)
            }
        }
    }

    private class Baselines(key: String, etag: String) : WebDavBaselines {
        private val kept = mutableMapOf(key to etag)

        override suspend fun read(key: String): String? = kept[key]

        override suspend fun write(key: String, etag: String) {
            kept[key] = etag
        }
    }

    private fun resource(path: String): String = checkNotNull(javaClass.getResource(path)) { path }.readText().trim()
}
