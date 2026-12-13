package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.http.XResponse
import okhttp3.HttpUrl

/** A recorded request made through [FakeEnte]. */
internal class SentEnteRequest(
    val method: String,
    val url: HttpUrl,
    val headers: Map<String, String>,
    val body: ByteArray = ByteArray(0),
    val contentType: String = "",
)

/** In-memory [EnteHttp] fake recording every call for tests. */
internal class FakeEnte(
    private val downloadHandler: (HttpUrl) -> EnteDownload = { EnteDownload(200, byteArrayOf(1, 2, 3, 4)) },
    private val handler: (SentEnteRequest) -> XResponse = { json("{}") },
) : EnteHttp {
    val sent = mutableListOf<SentEnteRequest>()
    val downloaded = mutableListOf<HttpUrl>()
    val paths: List<String> get() = sent.map { it.url.encodedPath }

    override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
        val req = SentEnteRequest("GET", url, headers)
        sent += req
        return handler(req)
    }

    override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String): XResponse {
        val req = SentEnteRequest("POST", url, headers, body.toByteArray(), contentType)
        sent += req
        return handler(req)
    }

    override suspend fun download(url: HttpUrl): EnteDownload {
        downloaded += url
        return downloadHandler(url)
    }

    override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: ByteArray, contentType: String): XResponse {
        val req = SentEnteRequest(method, url, headers, body, contentType)
        sent += req
        return handler(req)
    }
}

internal fun fixture(name: String): String =
    checkNotNull(FakeEnte::class.java.getResourceAsStream("/ente/$name")) { "Missing fixture /ente/$name" }
        .bufferedReader()
        .use { it.readText() }

internal fun json(body: String, code: Int = 200): XResponse =
    XResponse(code, body, mapOf("content-type" to listOf("application/json")))

internal fun server(address: String = "http://ente.local:3080", apiKey: String = "secret-key"): EnteServer =
    checkNotNull(EnteServer.of(address, apiKey))
