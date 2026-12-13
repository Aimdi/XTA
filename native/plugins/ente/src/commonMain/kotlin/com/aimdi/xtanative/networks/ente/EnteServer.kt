package com.aimdi.xtanative.networks.ente

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The user's own MCP_Ente bridge for their self-hosted Ente Photos instance:
 * the base its REST upload API hangs under and the API key it takes. Only [of]
 * makes one, so a client never holds what XTA would call "not configured".
 */
class EnteServer private constructor(val baseUrl: HttpUrl, val apiKey: String) {
    /** [segments] under the bridge's `/api/v1`. */
    internal fun endpoint(vararg segments: String): HttpUrl =
        baseUrl.newBuilder()
            .addPathSegment("api")
            .addPathSegment("v1")
            .apply { segments.forEach(::addPathSegment) }
            .build()

    companion object {
        /** The server at [address] with [apiKey], as the user typed them; null when either is unusable, so nothing is sent. */
        fun of(address: String, apiKey: String): EnteServer? {
            val base = enteBaseUrl(address) ?: return null
            return if (apiKey.isBlank()) null else EnteServer(base, apiKey)
        }
    }
}

private val HOST = Regex("[A-Za-z0-9]([A-Za-z0-9._-]*[A-Za-z0-9])?")
private val IP_ADDRESS = Regex("\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?")

/**
 * Whatever the user typed, as the base of their MCP_Ente server. On a home
 * network it is often reached by IP and port (e.g. `192.168.1.10:3080`), or
 * users may paste the MCP URL (`https://ente.example.org/mcp`) or the REST
 * prefix (`/api/v1`). Trailing `/mcp`, `/api/v1` and `/api` segments are
 * stripped while keeping any reverse-proxy path prefix ahead of them.
 */
fun enteBaseUrl(raw: String): HttpUrl? {
    val text = raw.trim().ifEmpty { return null }
    val url = (if ("://" in text) text else "${guessedScheme(text)}://$text").toHttpUrlOrNull() ?: return null
    if (!HOST.matches(url.host)) return null
    val segments = trimKnownSuffix(url.pathSegments.filter { it.isNotEmpty() })
    return HttpUrl.Builder().scheme(url.scheme).host(url.host).port(url.port).apply { segments.forEach(::addPathSegment) }.build()
}

private fun trimKnownSuffix(segments: List<String>): List<String> = when {
    segments.size >= 2 && segments[segments.size - 2] == "api" && segments.last() == "v1" -> segments.dropLast(2)
    segments.isNotEmpty() && (segments.last() == "api" || segments.last() == "mcp") -> segments.dropLast(1)
    else -> segments
}

private fun guessedScheme(text: String) = if (IP_ADDRESS.matches(text.substringBefore('/'))) "http" else "https"
