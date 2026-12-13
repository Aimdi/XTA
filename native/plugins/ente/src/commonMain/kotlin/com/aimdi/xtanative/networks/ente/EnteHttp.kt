package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** A file read whole, with the status it came with: a post's photo or video on its way to Ente. */
class EnteDownload(val code: Int, val bytes: ByteArray)

/**
 * [XHttp] plus the binary transfers Ente uploads need: downloading a post's
 * media bytes and sending a `multipart/form-data` or JSON request body to the
 * user's MCP_Ente bridge.
 */
interface EnteHttp : XHttp {
    /** The file at [url], read whole, redirects followed. */
    suspend fun download(url: HttpUrl): EnteDownload

    /** A [method] request whose [body] is bytes of [contentType]. */
    suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: ByteArray, contentType: String): XResponse
}

/**
 * [EnteHttp] over OkHttp, on [client]'s connections. Uploads get five minutes
 * because large videos encrypted and pushed to a self-hosted Ente instance can
 * take a while over a home connection.
 */
class OkHttpEnteHttp(client: OkHttpClient = OkHttpXHttp.defaultClient) : EnteHttp, XHttp by OkHttpXHttp(client) {
    private val files = client.newBuilder().callTimeout(5, TimeUnit.MINUTES).build()

    override suspend fun download(url: HttpUrl): EnteDownload = withContext(Dispatchers.IO) {
        files.newCall(Request.Builder().url(url).build()).execute().use { EnteDownload(it.code, it.body?.bytes() ?: ByteArray(0)) }
    }

    override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: ByteArray, contentType: String): XResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).method(method, body.toRequestBody(contentType.toMediaType()))
                .apply { headers.forEach { (name, value) -> header(name, value) } }.build()
            files.newCall(request).execute().use { XResponse(it.code, it.body?.string().orEmpty(), it.headers.toMultimap()) }
        }
}

/** The file of a multipart upload: the form [field] it goes in, the [name] it is sent as, and its [bytes]. */
internal class EnteFilePart(val field: String, val name: String, val bytes: ByteArray)

/**
 * A `multipart/form-data` body: [fields] in order, then [file] as
 * `application/octet-stream`.
 */
internal class EnteMultipart(
    val fields: List<Pair<String, String>>,
    val file: EnteFilePart,
    val boundary: String = "xta-ente-${UUID.randomUUID()}",
) {
    val contentType: String get() = "multipart/form-data; boundary=$boundary"

    fun bytes(): ByteArray = ByteArrayOutputStream(file.bytes.size + 1024).apply {
        fields.forEach { (name, value) -> text("--$boundary\r\n${fieldHeader(name, value)}$value\r\n") }
        text("--$boundary\r\ncontent-type: application/octet-stream\r\n")
        text("content-disposition: form-data; name=\"${quoted(file.field)}\"; filename=\"${quoted(file.name)}\"\r\n\r\n")
        write(file.bytes)
        text("\r\n--$boundary--\r\n")
    }.toByteArray()

    private fun ByteArrayOutputStream.text(text: String) = write(text.toByteArray(Charsets.UTF_8))

    private fun fieldHeader(name: String, value: String): String {
        val plain = value.isNotEmpty() && value.all { it.code < 0x80 }
        val charset = if (plain) "" else "\r\ncontent-type: text/plain; charset=utf-8\r\ncontent-transfer-encoding: binary"
        return "content-disposition: form-data; name=\"${quoted(name)}\"$charset\r\n\r\n"
    }

    private fun quoted(value: String) = value.replace(Regex("\r\n|\r|\n"), "%0D%0A").replace("\"", "%22")
}
