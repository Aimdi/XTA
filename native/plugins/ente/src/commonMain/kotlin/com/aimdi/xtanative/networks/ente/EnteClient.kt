package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the MCP_Ente bridge did with a file handed to it. */
enum class EnteUploadOutcome {
    /** A new encrypted file was uploaded to Ente Photos. */
    CREATED,

    /** Ente already held identical bytes by BLAKE2b hash: also a success. */
    DUPLICATE,
}

/** An accepted upload and the Ente file id returned by the bridge when present. */
data class EnteUploadResult(val outcome: EnteUploadOutcome, val assetId: String?)

/**
 * Something answered at the address, but not an MCP_Ente bridge: a reverse
 * proxy error page, a router, or another app. XTA sends the user to check the
 * address rather than reporting a failing Ente instance.
 */
class NotEnteException(val code: Int) : Exception("Not an MCP_Ente server at that address (HTTP $code)")

/** Why talking to the Ente bridge failed, in the terms XTA's screens tell apart. */
enum class EnteProblem {
    /** [EnteServer.of] gave no server: no usable address or no API key, and nothing was sent. */
    NOT_CONFIGURED,

    /** The address does not lead to an MCP_Ente server. */
    BAD_SERVER,

    /** The server refused the API key. */
    UNAUTHORIZED,

    /** The bridge or self-hosted Ente server answered with an error. */
    SERVER,

    /** The server could not be reached. */
    NETWORK,
    ;

    companion object {
        /** What [failure], thrown by [EnteClient], means to the user. Anything that is not an answer could not reach the server. */
        fun of(failure: Throwable): EnteProblem = when (failure) {
            is NotEnteException -> BAD_SERVER
            is NetworkRequestException -> when (failure.code) {
                401, 403 -> UNAUTHORIZED
                404 -> BAD_SERVER
                else -> SERVER
            }
            else -> NETWORK
        }
    }
}

/**
 * The user's own MCP_Ente bridge, as XTA talks to it: verify connectivity and
 * upload a file (optionally into a named Ente album, which the bridge creates
 * and encrypts client-side before uploading to self-hosted Ente Museum).
 *
 * A failed request throws: a [NetworkRequestException] when the bridge answered
 * with an error, [NotEnteException] when something else answered, and the
 * IOException of no connection. [EnteProblem.of] says which is which.
 */
class EnteClient(private val http: EnteHttp) {
    /**
     * Uploads [bytes] as [fileName] taken at [createdAt], optionally filing it
     * into the Ente album [albumName]. [deviceAssetId] identifies the source
     * media item for diagnostics.
     */
    suspend fun upload(
        server: EnteServer,
        bytes: ByteArray,
        fileName: String,
        deviceAssetId: String,
        createdAt: Instant,
        albumName: String? = null,
    ): EnteUploadResult {
        val stamp = STAMP.format(createdAt)
        val fields = buildList {
            add("fileName" to fileName)
            add("deviceAssetId" to deviceAssetId)
            add("createdAt" to stamp)
            val album = albumName?.trim().orEmpty()
            if (album.isNotEmpty()) add("album" to album)
        }
        val form = EnteMultipart(fields, EnteFilePart("file", fileName, bytes))
        val response = http.send("POST", server.endpoint("upload"), headers(server), form.bytes(), form.contentType)
        if (response.code !in ACCEPTED || !looksLikeJson(response)) throw failureOf(response)
        val answer = J.parse(response.body)
        if (answer.raw !is JsonObject) throw NotEnteException(response.code)
        val status = answer["status"].string
        val id = answer["id"].string ?: answer["fileId"].long?.toString()
        if (status != "created" && status != "duplicate") throw NotEnteException(response.code)
        val outcome = if (status == "duplicate") EnteUploadOutcome.DUPLICATE else EnteUploadOutcome.CREATED
        return EnteUploadResult(outcome, id)
    }

    /** Ensures an album named [name] exists on the Ente server and returns its id, or null on failure. */
    suspend fun ensureAlbum(server: EnteServer, name: String): String? = orNull {
        val body = buildJsonObject { put("name", name) }.toString()
        val response = http.post(server.endpoint("albums"), headers(server) + JSON_TYPE, body, JSON)
        if (response.code !in ACCEPTED || !looksLikeJson(response)) return@orNull null
        val parsed = J.parse(response.body)
        parsed["id"].string ?: parsed["id"].long?.toString()
    }

    /** Links [fileIds] into [albumId]; returns whether the bridge accepted the request. */
    suspend fun addToAlbum(server: EnteServer, albumId: String, fileIds: List<String>): Boolean {
        if (fileIds.isEmpty()) return true
        val body = buildJsonObject { put("fileIds", JsonArray(fileIds.map(::JsonPrimitive))) }.toString()
        val url = server.endpoint("albums", albumId, "files")
        return http.send("POST", url, headers(server) + JSON_TYPE, body.toByteArray(), JSON_UTF8).code in ACCEPTED
    }

    /**
     * Checks that [server] is a live MCP_Ente instance whose Ente session is
     * valid and that accepts [EnteServer.apiKey]. Throws what is wrong otherwise.
     */
    suspend fun verify(server: EnteServer) {
        val response = http.get(server.endpoint("health"), headers(server), followRedirects = true)
        if (response.code != 200 || !looksLikeJson(response)) throw failureOf(response)
        val answer = J.parse(response.body)
        if (answer.raw !is JsonObject) throw NotEnteException(response.code)
        if (answer["service"].string != SERVICE_ID || answer["status"].string != "ok") {
            throw NotEnteException(response.code)
        }
    }

    private fun headers(server: EnteServer) = mapOf("x-api-key" to server.apiKey, "Accept" to JSON)

    /**
     * Status is checked before body so a proxy's HTML 429 or XTA's own empty-body
     * resting 429 is never misread as a wrong server address.
     */
    private fun failureOf(response: XResponse): Exception = when {
        response.code == 401 || response.code == 403 || response.code == 404 || response.code == 429 ->
            NetworkRequestException(NETWORK, response.code, "HTTP ${response.code}")
        !looksLikeJson(response) -> NotEnteException(response.code)
        else -> NetworkRequestException(NETWORK, response.code, "HTTP ${response.code}: ${response.body}")
    }

    companion object {
        /** The network name carried by a [NetworkRequestException] from Ente. */
        const val NETWORK = "ente"

        /** The service identifier `/api/v1/health` reports for an MCP_Ente server. */
        const val SERVICE_ID = "mcp-ente"

        private const val JSON = "application/json"
        private const val JSON_UTF8 = "application/json; charset=utf-8"
        private val JSON_TYPE = "Content-Type" to JSON
        private val ACCEPTED = setOf(200, 201)
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
    }
}

private fun looksLikeJson(response: XResponse): Boolean =
    "application/json" in response.header("content-type").orEmpty() || response.body.trimStart().let { it.startsWith("{") || it.startsWith("[") }

/** [block]'s value, or null when it failed in any way other than cancellation. */
internal inline fun <T> orNull(block: () -> T?): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
