package com.aimdi.xtanative.services.util

import java.net.URI
import java.net.URLDecoder

/**
 * A link taken apart the way XTA's Dart code reads one with `Uri.tryParse`:
 * the scheme and host in lower case, the path's non-empty segments decoded,
 * and the query's parameters. [parse] is null for text that is no URI at all.
 */
internal class WebLink private constructor(private val uri: URI, val text: String) {
    val scheme: String = uri.scheme?.lowercase().orEmpty()

    /**
     * The authority as written when java.net.URI did not read it as a
     * server's (a host with `_` or letters past ASCII, a port that is no
     * number or past every port): its host, credentials and port are then
     * read from it here.
     */
    private val registry: String? = uri.rawAuthority?.takeIf { uri.host == null }

    val host: String = (uri.host ?: authorityHost(registry)).orEmpty().lowercase().removeSurrounding("[", "]")

    /** The credentials written before the host, null when there are none. */
    val userInfo: String? = uri.rawUserInfo ?: registry?.takeIf { '@' in it }?.substringBeforeLast('@')

    /**
     * Whether the link names a port, as a number or not: `x.com:443`,
     * `x.com:99999999999` and `x.com:abc` all do; `x.com:` does not.
     */
    val hasPort: Boolean = uri.port != -1 || registry?.let(::authorityPort).orEmpty().isNotEmpty()

    val path: String = uri.rawPath.orEmpty()

    val segments: List<String> = path.split('/').filter { it.isNotEmpty() }.map(::decodeSegment)

    val isWeb: Boolean get() = (scheme == "http" || scheme == "https") && host.isNotEmpty()

    /** Every query parameter in order, names and values decoded (`+` is a space, as in a form). */
    val query: List<Pair<String, String>> by lazy {
        uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.map { piece ->
            decodeQuery(piece.substringBefore('=')) to decodeQuery(piece.substringAfter('=', ""))
        }
    }

    fun query(name: String): String? = query.firstOrNull { it.first == name }?.second

    /**
     * The link without the query parameters [drop] names, everything else
     * as written; the text itself when nothing is dropped.
     */
    fun withoutQuery(drop: (String) -> Boolean): String {
        val pieces = uri.rawQuery?.split('&') ?: return text
        val kept = pieces.filterNot { it.isNotEmpty() && drop(decodeQuery(it.substringBefore('='))) }
        if (kept.size == pieces.size) return text
        return buildString {
            append(uri.scheme).append(':')
            uri.rawAuthority?.let { append("//").append(it) }
            append(uri.rawPath.orEmpty())
            if (kept.any { it.isNotEmpty() }) append('?').append(kept.filter { it.isNotEmpty() }.joinToString("&"))
            uri.rawFragment?.let { append('#').append(it) }
        }
    }

    /** [reference] read against this link, as a browser follows a relative `Location`. */
    fun resolve(reference: String): WebLink? = runCatching { from(uri.resolve(reference.trim())) }.getOrNull()

    override fun toString(): String = text

    companion object {
        fun parse(text: String): WebLink? = runCatching { from(URI(text)) }.getOrNull()

        private fun from(uri: URI) = WebLink(uri, uri.toString())

        /**
         * An http(s) link with a host, as plugin_url.dart's `httpUri` reads a
         * link: trimmed, and a link written without a scheme (`bsky.app/…`)
         * taken as https. Another scheme is no web link.
         */
        fun web(input: String): WebLink? {
            val text = input.trim()
            if (text.isEmpty()) return null
            val parsed = parse(text)
            if (parsed != null && parsed.isWeb) return parsed
            if (parsed != null && parsed.scheme.isNotEmpty()) return null
            return parse("https://$text")?.takeIf { it.host.isNotEmpty() }
        }

        /**
         * The scheme [text] starts with, in lower case, as RFC 3986 writes
         * one (`https`, `javascript`, `x-app`); empty when it names none. A
         * browser skips the space and control characters before a link and
         * the tabs and line breaks inside it, so this does too: a
         * `javascript:` with a tab inside still names `javascript`.
         */
        fun schemeOf(text: String): String {
            val name = text.trimStart { it <= ' ' }.substringBefore(':', "").filterNot { it == '\t' || it == '\n' || it == '\r' }
            fun letter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'
            val named = name.isNotEmpty() && letter(name[0]) && name.all { letter(it) || it in '0'..'9' || it in "+-." }
            return if (named) name.lowercase() else ""
        }

        private fun authorityHost(authority: String?): String? =
            authority?.substringAfterLast('@')?.let { if (it.startsWith('[')) it.substringBefore(']') + "]" else it.substringBefore(':') }

        /** The port written after the host in [authority], empty for none. */
        private fun authorityPort(authority: String): String = authority.substringAfterLast('@').let { server ->
            if (server.startsWith('[')) server.substringAfter(']', "").removePrefix(":") else server.substringAfter(':', "")
        }

        private fun decodeSegment(segment: String): String =
            runCatching { URLDecoder.decode(segment.replace("+", "%2B"), Charsets.UTF_8) }.getOrDefault(segment)

        private fun decodeQuery(text: String): String = runCatching { URLDecoder.decode(text, Charsets.UTF_8) }.getOrDefault(text)
    }
}
