package com.aimdi.xtanative.store.backup

import com.aimdi.xtanative.core.net.AppProxy
import com.aimdi.xtanative.core.x.http.textUpTo
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.DataPrefs
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Where the reader's backup document lives on their WebDAV server, and how to sign in. */
data class WebDavConfig(val url: String, val username: String, val password: String) {
    val normalizedUsername: String get() = username.trim()

    val isComplete: Boolean get() = url.isNotBlank() && normalizedUsername.isNotEmpty() && password.isNotEmpty()

    /** The document's address: https only, since the payload can carry X sessions. Folder and Nextcloud root URLs resolve to [DEFAULT_FILE]. */
    val address: HttpUrl?
        get() {
            val trimmed = url.trim()
            val raw = trimmed.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host.isNotEmpty() } ?: return null
            if (!isFolderUrl(trimmed, raw)) return raw
            return raw.newBuilder().encodedPath(raw.encodedPath.trimEnd('/') + "/" + DEFAULT_FILE).build()
        }

    /** Whether [address] appended [DEFAULT_FILE] to a folder or Nextcloud DAV root URL. */
    val resolvesFolderToDefaultFile: Boolean
        get() {
            val trimmed = url.trim()
            val raw = trimmed.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host.isNotEmpty() } ?: return false
            return isFolderUrl(trimmed, raw)
        }

    val authHeaders: Map<String, String>
        get() = mapOf(
            "authorization" to "Basic " + Base64.getEncoder().encodeToString("$normalizedUsername:$password".toByteArray(Charsets.UTF_8)),
        )

    companion object {
        const val DEFAULT_FILE = "xta-backup.json"
        const val DEFAULT_NEXTCLOUD_FOLDER = "XTA"

        private val NEXTCLOUD_FILES_ROOT = Regex("^(?:/[^/]+)*/remote\\.php/dav/files/[^/]+$")
        private val NEXTCLOUD_WEBDAV_ROOT = Regex("^(?:/[^/]+)*/remote\\.php/webdav$")

        internal fun isFolderUrl(trimmed: String, raw: HttpUrl): Boolean {
            val path = raw.encodedPath
            if (trimmed.endsWith("/") || path == "/") return true
            return NEXTCLOUD_FILES_ROOT.matches(path) || NEXTCLOUD_WEBDAV_ROOT.matches(path)
        }

        /**
         * Suggests a full Nextcloud WebDAV document URL when [url] looks like a Nextcloud server
         * address (rather than an explicit `.json` document or already a `/remote.php/dav/...` path).
         */
        fun nextcloudSuggestion(url: String, username: String, folder: String = DEFAULT_NEXTCLOUD_FOLDER): String? {
            val user = username.trim()
            val trimmed = url.trim()
            if (user.isEmpty() || trimmed.isEmpty()) return null
            val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val parsed = candidate.toHttpUrlOrNull()?.takeIf { it.isHttps && it.host.isNotEmpty() } ?: return null
            val path = parsed.encodedPath
            if (path.contains("/remote.php/dav/", ignoreCase = true) || path.contains("/remote.php/webdav", ignoreCase = true)) return null
            if (path.endsWith(".json", ignoreCase = true)) return null
            val baseSegments = parsed.pathSegments.filter { it.isNotEmpty() }
            return parsed.newBuilder()
                .encodedPath("/")
                .apply {
                    baseSegments.forEach { addPathSegment(it) }
                    addPathSegment("remote.php")
                    addPathSegment("dav")
                    addPathSegment("files")
                    addPathSegment(user)
                    if (folder.isNotBlank()) addPathSegment(folder)
                    addPathSegment(DEFAULT_FILE)
                }
                .build()
                .toString()
        }
    }
}

enum class WebDavOutcome { SUCCESS, NOT_CONFIGURED, INSECURE_URL, UNAUTHORIZED, NOT_FOUND, SERVER_ERROR, NETWORK_ERROR, CONFLICT, UNSAFE_SERVER }

/**
 * Whether a PUT that ended so may have been stored all the same: no answer
 * came, or a server error did, which a proxy in front gives (502, 504)
 * after the server behind it kept the document.
 */
internal val WebDavOutcome.mayHaveLanded: Boolean get() = this == WebDavOutcome.NETWORK_ERROR || this == WebDavOutcome.SERVER_ERROR

data class WebDavResult(val outcome: WebDavOutcome, val body: String? = null, val detail: String? = null, val etag: String? = null) {
    val isSuccess: Boolean get() = outcome == WebDavOutcome.SUCCESS
}

/** Result of probing a WebDAV / Nextcloud endpoint without modifying remote data. */
data class WebDavProbe(
    val result: WebDavResult,
    val remoteFound: Boolean = false,
    val remoteExportedAt: Instant? = null,
    val versionCount: Int = 0,
    val resolvedUrl: String? = null,
    val notBackupDocument: Boolean = false,
) {
    val isSuccess: Boolean get() = result.isSuccess && !notBackupDocument
}

/** One answer of the server; [etag] as it sent it. */
data class WebDavResponse(val code: Int, val body: String = "", val etag: String? = null)

/** The requests a sync makes; an interface, so tests can stand in for a server. */
fun interface WebDavHttp {
    /** Throws [IOException] when no answer came. */
    suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: String?): WebDavResponse
}

/** The validator of the server's document this device last uploaded or restored, per server and user. */
interface WebDavBaselines {
    suspend fun read(key: String): String?

    suspend fun write(key: String, etag: String)
}

/**
 * XTA's WebDAV sync (webdav_sync.dart): the same document an export of
 * everything writes, uploaded only over https. Writes are conditional, so a
 * document another device changed since this one last saw it is never
 * overwritten (a conflict), and the document being replaced is first kept as
 * an immutable version beside it, the newest [VERSIONS] listed in the
 * document itself.
 */
class WebDavSync(
    private val http: WebDavHttp,
    private val baselines: WebDavBaselines,
    private val clock: () -> Instant = Instant::now,
) {
    suspend fun download(config: WebDavConfig): WebDavResult = invalid(config) ?: get(config, config.address!!)

    /** Reads the current baseline ETag recorded for [config], or null before the first sync. */
    suspend fun baseline(config: WebDavConfig): String? =
        if (invalid(config) != null) null else baselines.read(baselineKey(config))

    /** Non-destructive reachability and credential check; reports whether a remote backup already exists. */
    suspend fun testConnection(config: WebDavConfig): WebDavProbe {
        invalid(config)?.let { return WebDavProbe(it) }
        val target = config.address!!
        val remote = get(config, target)
        return when (remote.outcome) {
            WebDavOutcome.SUCCESS -> {
                if (remote.etag == null) {
                    WebDavProbe(
                        WebDavResult(WebDavOutcome.UNSAFE_SERVER, detail = "Missing strong ETag"),
                        remoteFound = true,
                        resolvedUrl = target.toString(),
                    )
                } else {
                    val doc = withContext(Dispatchers.Default) { remote.body?.let(BackupDocument::parse) }
                    if (doc == null) {
                        WebDavProbe(
                            WebDavResult(WebDavOutcome.SERVER_ERROR, detail = "Not an XTA backup"),
                            remoteFound = true,
                            resolvedUrl = target.toString(),
                            notBackupDocument = true,
                        )
                    } else {
                        WebDavProbe(
                            remote,
                            remoteFound = true,
                            remoteExportedAt = XtaTime.parse(doc.exportedAt),
                            versionCount = doc.webDavHistory.orEmpty().size,
                            resolvedUrl = target.toString(),
                        )
                    }
                }
            }
            WebDavOutcome.NOT_FOUND -> {
                val parent = parentOf(target)
                val check = try {
                    http.send("OPTIONS", parent, config.authHeaders, null)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                if (check != null && (check.code == 401 || check.code == 403)) {
                    WebDavProbe(
                        WebDavResult(WebDavOutcome.UNAUTHORIZED, detail = "HTTP ${check.code}"),
                        resolvedUrl = target.toString(),
                    )
                } else {
                    WebDavProbe(
                        WebDavResult(WebDavOutcome.SUCCESS),
                        remoteFound = false,
                        resolvedUrl = target.toString(),
                    )
                }
            }
            else -> WebDavProbe(remote, resolvedUrl = target.toString())
        }
    }

    /** Called once a restore was confirmed, never after a preview alone. */
    suspend fun acknowledge(config: WebDavConfig, result: WebDavResult) {
        val etag = strongEtag(result.etag)
        if (result.isSuccess && etag != null) baselines.write(baselineKey(config), etag)
    }

    suspend fun downloadVersion(config: WebDavConfig, version: WebDavVersion): WebDavResult {
        invalid(config)?.let { return it }
        if (!VERSION_NAME.matches(version.file)) return WebDavResult(WebDavOutcome.NOT_FOUND)
        return get(config, versionAddress(config, version.file))
    }

    /**
     * Once begun, an upload runs to its end even when its caller is gone: a
     * PUT that lands without its new validator kept would make every later
     * upload of this device a conflict. Its JSON work, which a backup with
     * pictures in its notes makes heavy, is kept off the caller's thread.
     * When [force] is true (after an explicit conflict choice), the baseline
     * check is bypassed while still archiving the server copy in `.versions/`
     * and sending `If-Match` against the current remote ETag.
     */
    suspend fun upload(config: WebDavConfig, body: String, force: Boolean = false): WebDavResult =
        withContext(Dispatchers.Default + NonCancellable) { uploading(config, body, force) }

    private suspend fun uploading(config: WebDavConfig, body: String, force: Boolean): WebDavResult {
        invalid(config)?.let { return it }
        return try {
            val data = runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return WebDavResult(WebDavOutcome.SERVER_ERROR)
            val remote = download(config)
            if (!remote.isSuccess && remote.outcome != WebDavOutcome.NOT_FOUND) return remote
            val versions = ArrayList<WebDavVersion>()
            var archivedFile: String? = null
            if (remote.isSuccess) {
                val etag = remote.etag ?: return WebDavResult(WebDavOutcome.UNSAFE_SERVER)
                if (!force && baselines.read(baselineKey(config)) != etag) return WebDavResult(WebDavOutcome.CONFLICT)
                val now = clock()
                val previous = remote.body.orEmpty()
                val file = "${now.epochSecond * 1_000_000 + now.nano / 1_000}-${sha256(previous)}.json"
                val archived = put(config, versionAddress(config, file), previous, mapOf("if-none-match" to "*"))
                if (!archived.isSuccess) return archived
                archivedFile = file
                versions += WebDavVersion(file, XtaTime.iso(now))
                versions += versionsIn(previous)
            }
            val payload = JsonObject(
                data - BackupKeys.WEBDAV_HISTORY + (BackupKeys.WEBDAV_HISTORY to JsonArray(versions.take(VERSIONS).map { it.toJson() })),
            ).toString()
            val condition = if (remote.isSuccess) mapOf("if-match" to remote.etag!!) else mapOf("if-none-match" to "*")
            val sent = put(config, config.address!!, payload, condition)
            val result = if (sent.isSuccess) sent else landed(config, sent, payload)
            if (result == null) {
                // The copy kept for a replacement that never happened would only pile up on the server; one
                // that may have landed unanswered stays, as the only copy of the document it replaced.
                if (archivedFile != null && neverLanded(config, sent, remote)) {
                    runCatching { http.send("DELETE", versionAddress(config, archivedFile), config.authHeaders, null) }
                }
                return sent
            }
            // A lost validator must never become permission to overwrite on a retry.
            val verified = if (result.etag != null) result else download(config)
            if (!verified.isSuccess) return verified
            if (verified.etag == null) return WebDavResult(WebDavOutcome.UNSAFE_SERVER)
            if (result.etag == null && verified.body != payload) return WebDavResult(WebDavOutcome.CONFLICT)
            acknowledge(config, verified)
            versions.drop(VERSIONS).forEach { stale ->
                runCatching { http.send("DELETE", versionAddress(config, stale.file), config.authHeaders, null) }
            }
            WebDavResult(WebDavOutcome.SUCCESS, etag = verified.etag)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            WebDavResult(WebDavOutcome.NETWORK_ERROR)
        }
    }

    /** The document as the server holds it when a PUT that got no answer ([sent]) still landed; else null. */
    private suspend fun landed(config: WebDavConfig, sent: WebDavResult, payload: String): WebDavResult? {
        if (!sent.outcome.mayHaveLanded) return null
        return download(config).takeIf { it.isSuccess && it.etag != null && it.body == payload }
    }

    /** Whether the PUT that failed with [sent] surely left the document [remote] was: the server answered no, or still holds it unchanged. */
    private suspend fun neverLanded(config: WebDavConfig, sent: WebDavResult, remote: WebDavResult): Boolean {
        if (!sent.outcome.mayHaveLanded) return true
        val now = download(config)
        return now.isSuccess && now.etag != null && now.etag == remote.etag
    }

    private fun invalid(config: WebDavConfig): WebDavResult? = when {
        !config.isComplete -> WebDavResult(WebDavOutcome.NOT_CONFIGURED)
        config.address == null -> WebDavResult(WebDavOutcome.INSECURE_URL)
        else -> null
    }

    private suspend fun get(config: WebDavConfig, url: HttpUrl): WebDavResult = try {
        val response = http.send("GET", url, config.authHeaders, null)
        val outcome = outcomeOf(response.code)
        WebDavResult(
            outcome,
            body = response.body.takeIf { outcome == WebDavOutcome.SUCCESS },
            detail = if (outcome == WebDavOutcome.SUCCESS) null else "HTTP ${response.code}",
            etag = strongEtag(response.etag),
        )
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        WebDavResult(WebDavOutcome.NETWORK_ERROR)
    }

    /** A PUT; missing parent folders are created via recursive MKCOL (up to the DAV root) and the PUT is retried. */
    private suspend fun put(config: WebDavConfig, url: HttpUrl, body: String, condition: Map<String, String>): WebDavResult {
        try {
            val headers = config.authHeaders + ("content-type" to "application/json") + condition
            var response = http.send("PUT", url, headers, body)
            if (response.code == 404 || response.code == 409) {
                val parent = parentOf(url)
                if (parent.encodedPath != "/") {
                    ensureCollection(config, parent, depth = 0)?.let { return it }
                    response = http.send("PUT", url, headers, body)
                }
            }
            return WebDavResult(outcomeOf(response.code), etag = strongEtag(response.etag), detail = if (response.code >= 400) "HTTP ${response.code}" else null)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return WebDavResult(WebDavOutcome.NETWORK_ERROR)
        }
    }

    /** Creates [dir] and any missing ancestor collections (stopping before DAV roots); returns null on success. */
    private suspend fun ensureCollection(config: WebDavConfig, dir: HttpUrl, depth: Int): WebDavResult? {
        if (isDavRoot(dir.encodedPath)) return null
        val made = http.send("MKCOL", dir, config.authHeaders, null)
        if (made.code == 405 || outcomeOf(made.code) == WebDavOutcome.SUCCESS) return null
        if ((made.code == 404 || made.code == 409) && depth < MAX_MKCOL_DEPTH) {
            val parent = parentOf(dir)
            if (parent.encodedPath != dir.encodedPath && !isDavRoot(parent.encodedPath)) {
                ensureCollection(config, parent, depth + 1)?.let { return it }
                val retried = http.send("MKCOL", dir, config.authHeaders, null)
                if (retried.code == 405 || outcomeOf(retried.code) == WebDavOutcome.SUCCESS) return null
                return WebDavResult(outcomeOf(retried.code), detail = "MKCOL HTTP ${retried.code}")
            }
        }
        return WebDavResult(outcomeOf(made.code), detail = "MKCOL HTTP ${made.code}")
    }

    private fun parentOf(url: HttpUrl): HttpUrl {
        val segments = url.pathSegments.filter { it.isNotEmpty() }
        if (segments.size <= 1) return url.newBuilder().encodedPath("/").build()
        return url.newBuilder().removePathSegment(url.pathSize - 1).build()
    }

    private fun versionAddress(config: WebDavConfig, file: String): HttpUrl {
        val address = config.address!!
        return address.newBuilder().encodedPath(address.encodedPath + ".versions/" + file).build()
    }

    companion object {
        const val VERSIONS = 20
        private const val MAX_MKCOL_DEPTH = 8
        private val VERSION_NAME = Regex("^\\d+-[a-f0-9]{64}\\.json$")
        private val STRONG_ETAG = Regex("^\"[^\"\\r\\n]*\"$")
        private val DAV_ROOT = Regex("^/$|^(?:/[^/]+)*/remote\\.php(?:/dav(?:/files(?:/[^/]+)?)?|/webdav)/?$")
        private val VOLATILE_SETTINGS_KEYS = setOf(
            DataPrefs.webDavLastSyncAt.key,
            DataPrefs.endpointRegistryCache.key,
            DataPrefs.endpointRegistryFetchedAt.key,
            DataPrefs.pluginCatalogueCache.key,
            DataPrefs.pluginCatalogueFetchedAt.key,
            DataPrefs.pluginRepairsKept.key,
            DataPrefs.pluginRepairsReadAt.key,
        )

        internal fun isDavRoot(encodedPath: String): Boolean = DAV_ROOT.matches(encodedPath)

        fun outcomeOf(status: Int): WebDavOutcome = when (status) {
            in 200..299 -> WebDavOutcome.SUCCESS
            401, 403 -> WebDavOutcome.UNAUTHORIZED
            404, 409 -> WebDavOutcome.NOT_FOUND
            412 -> WebDavOutcome.CONFLICT
            else -> WebDavOutcome.SERVER_ERROR
        }

        /** Only a strong validator protects a write; a weak or malformed one is none. */
        fun strongEtag(value: String?): String? = value?.trim()?.takeIf(STRONG_ETAG::matches)

        /** The earlier versions a synced document lists, as XTA reads them. */
        fun versionsIn(body: String?): List<WebDavVersion> = body?.let(BackupDocument::parse)?.webDavHistory.orEmpty()

        /** Where a device keeps its baseline for [config]: one per server address and user. */
        fun baselineKey(config: WebDavConfig): String = "webdav-baseline:" + sha256("${config.address}\n${config.normalizedUsername}")

        /**
         * Stable SHA-256 fingerprint of a backup JSON's meaningful content, ignoring volatile
         * metadata (`exportedAt`, `appVersion`, `_xtaWebDavHistory`, `sync.webdav.last_sync_at`,
         * and auto-refreshed endpoint/catalogue/repairs caches) and object key ordering, so two
         * unchanged exports produce the same hash.
         */
        fun contentFingerprint(body: String?): String? {
            val root = body?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonObject ?: return null
            val settings = (root[BackupKeys.SETTINGS] as? JsonObject)?.let { s ->
                JsonObject(s - VOLATILE_SETTINGS_KEYS)
            }
            val cleaned = buildMap<String, kotlinx.serialization.json.JsonElement> {
                root.forEach { (key, value) ->
                    when (key) {
                        BackupKeys.EXPORTED_AT, BackupKeys.APP_VERSION, BackupKeys.WEBDAV_HISTORY -> Unit
                        BackupKeys.SETTINGS -> if (settings != null) put(key, settings)
                        else -> put(key, value)
                    }
                }
            }
            return sha256(canonicalJson(JsonObject(cleaned)).toString())
        }

        private fun canonicalJson(element: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = when (element) {
            is JsonObject -> JsonObject(element.entries.sortedBy { it.key }.associate { (k, v) -> k to canonicalJson(v) })
            is JsonArray -> JsonArray(element.map(::canonicalJson))
            else -> element
        }

        fun sha256(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/** The baselines in one small file of the store, never in a backup. */
class StoredWebDavBaselines(dir: StoreDir) : WebDavBaselines {
    private val file = dir.file("sync/webdav-baselines.json")
    private val mutex = Mutex()

    override suspend fun read(key: String): String? = mutex.withLock { all()[key] }

    override suspend fun write(key: String, etag: String) = mutex.withLock {
        file.write(JsonObject((all() + (key to etag)).mapValues { JsonPrimitive(it.value) }).toString())
    }

    private suspend fun all(): Map<String, String> {
        val root = file.read()?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() } as? JsonObject ?: return emptyMap()
        return root.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { key to it } }.toMap()
    }
}

/**
 * The requests over OkHttp, each given up once the server stays silent (or
 * stops taking the body) for 30 seconds, never for its length alone: a
 * backup with pictures in its notes can take minutes on a slow uplink.
 * Requests ask for `Accept-Encoding: identity` so reverse proxies in front of
 * Nextcloud do not gzip-compress JSON responses and downgrade strong ETags
 * to weak (`W/"..."`) validators; when a proxy still weakens `ETag`,
 * Nextcloud's `OC-ETag` header is checked as a fallback. An answer longer
 * than [MAX_BODY_BYTES] fails with
 * [com.aimdi.xtanative.core.x.http.ResponseTooLargeException], as no answer.
 */
class OkHttpWebDav(client: OkHttpClient = AppProxy.client) : WebDavHttp {
    internal val client = client.newBuilder()
        .followSslRedirects(false)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        // Never sent on from https to plain http: a PUT redirected so would carry the backup, sign-ins and all, in the clear.
        .followSslRedirects(false)
        .build()

    override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: String?): WebDavResponse =
        withContext(Dispatchers.IO) {
            val type = headers.entries.firstOrNull { it.key.equals("content-type", ignoreCase = true) }?.value?.toMediaType()
            val hasAcceptEncoding = headers.keys.any { it.equals("accept-encoding", ignoreCase = true) }
            val request = Request.Builder().url(url)
                .method(method, body?.toRequestBody(type))
                .apply {
                    if (!hasAcceptEncoding) header("accept-encoding", "identity")
                    headers.forEach { (name, value) -> header(name, value) }
                }
                .build()
            client.newCall(request).execute().use { response ->
                val rawEtag = response.header("etag")?.trim()
                val ocEtag = response.header("oc-etag")?.trim()
                val etag = WebDavSync.strongEtag(rawEtag) ?: WebDavSync.strongEtag(ocEtag) ?: rawEtag
                WebDavResponse(response.code, response.body?.textUpTo(MAX_BODY_BYTES).orEmpty(), etag)
            }
        }

    companion object {
        /** The longest answer read, in bytes: as long as a backup the app opens from a file, the largest document it keeps there. */
        const val MAX_BODY_BYTES: Long = 256L * 1024 * 1024
    }
}
