package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.net.URLEncoder
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * How XTA's Reddit client introduces itself and what it keeps between
 * requests: the cookies the website set, and the app-only token a client id
 * buys. The API is asked with the agent Reddit's rules ask for; the website,
 * which turns away anything announcing itself as a bot, is asked as a browser.
 */
internal class RedditTransport(
    private val http: XHttp,
    private val webUserAgent: String,
    private val clock: () -> Long,
    /** How long one request may wait for its answer: XTA's `_timeout`, 20 seconds. */
    private val timeoutMillis: Long = REQUEST_TIMEOUT_MILLIS,
    /** Told of an account's token Reddit answered with a 401, so whoever minted it drops it. */
    private val onUserTokenRejected: (String) -> Unit = {},
) {
    /**
     * Cookies the public hosts set, kept for the client's life: a client that
     * never carries one looks like a fresh stranger on every request, and the
     * over-18 consent, once given, is answered once rather than per community.
     */
    private val cookies = LinkedHashMap<String, String>()

    /**
     * How many requests may be on their way at once: a refresh of a dozen
     * communities, their pictures and gallery cards would otherwise reach
     * Reddit as one burst, which is what its network security blocks.
     */
    private val inFlight = Semaphore(MAX_IN_FLIGHT)

    private val minting = Mutex()

    @Volatile private var token: String? = null

    @Volatile private var tokenExpiry = 0L

    private val oauthLimitedUntil = AtomicLong(0L)

    val hasToken: Boolean get() = token != null && tokenExpiry > clock()

    fun forgetToken() {
        token = null
        tokenExpiry = 0L
    }

    /** The bearer [session] reads with: its account's token, else an app-only one for its client id. */
    suspend fun token(session: RedditSession): String = session.userToken ?: authorize(session.clientId)

    /**
     * An app-only token for [clientId], cached until a minute before it
     * expires: Reddit's `installed_client` grant, which authenticates the app,
     * not a user, with a device id that says "do not track".
     *
     * @throws IllegalArgumentException when [clientId] is blank.
     */
    suspend fun authorize(clientId: String): String {
        token?.takeIf { hasToken }?.let { return it }
        require(clientId.isNotBlank()) { "Missing client id" }
        // Reads starting together on a cold token share one request for it.
        return minting.withLock { token?.takeIf { hasToken } ?: mint(clientId) }
    }

    private suspend fun mint(clientId: String): String {
        val response = withDeadline(allowance(timeoutMillis, TOKEN_URL), TOKEN_URL) {
            http.post(
                TOKEN_URL,
                mapOf("Authorization" to basicAuth(clientId), "User-Agent" to RedditClient.API_USER_AGENT),
                "grant_type=https://oauth.reddit.com/grants/installed_client&device_id=${RedditClient.DEVICE_ID}",
                FORM,
            )
        }
        if (response.code != 200) throw failureOf(response)
        val answer = objectOf(response)
        val fresh = answer["access_token"].string?.ifEmpty { null } ?: throw unreadable("No access_token in the token response", response.code)
        token = fresh
        // A minute early, so a request in flight cannot land on a dead token.
        tokenExpiry = clock() + ((answer["expires_in"].integer ?: 3600) - 60) * 1000L
        return fresh
    }

    /**
     * One GET, with [token] when there is one and with [consent] cookies on
     * top of the kept ones. A 401 drops the token it was asked with (the
     * app-only one here, an account's where it was minted) so the next read
     * authorises again; with a token, anything but 200 is a failure.
     */
    suspend fun read(url: HttpUrl, token: String? = null, consent: Map<String, String> = emptyMap()): XResponse {
        val public = url.host != RedditHosts.OAUTH_HOST
        if (!public) {
            val limitedUntil = oauthLimitedUntil.get()
            if (limitedUntil > clock()) {
                throw NetworkRequestException(
                    REDDIT,
                    429,
                    "HTTP 429 from ${url.host}",
                    retryAt = Instant.ofEpochMilli(limitedUntil),
                )
            }
        }
        val jar = jar() + consent
        val headers = buildMap {
            if (token != null) put("Authorization", "Bearer $token")
            put("User-Agent", if (public) webUserAgent else RedditClient.API_USER_AGENT)
            // The website weighs these too; their absence is another bot tell.
            if (public) {
                put("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
                put("Accept-Language", LANGUAGE)
            }
            if (public && jar.isNotEmpty()) put("Cookie", cookieHeader(jar))
        }
        val response = inTurn { withDeadline(allowance(timeoutMillis, url), url) { http.get(url, headers, followRedirects = true) } }
        remember(response, consent)
        if (response.code == 401) {
            if (token != null && token != this.token) onUserTokenRejected(token) else forgetToken()
        }
        if (!public && response.code == 429) {
            val now = clock()
            val asked = retryAtOf(response)?.toEpochMilli()?.minus(now)
            val waitMillis = asked?.coerceIn(PublicRoutes.MIN_COOLDOWN_MILLIS, PublicRoutes.MAX_COOLDOWN_MILLIS)
                ?: OAUTH_DEFAULT_COOLDOWN_MILLIS
            val until = oauthLimitedUntil.accumulateAndGet(now + waitMillis, ::maxOf)
            throw NetworkRequestException(
                REDDIT,
                429,
                "HTTP 429 from ${url.host}",
                retryAt = Instant.ofEpochMilli(until),
            )
        }
        if (token != null && response.code != 200) throw failureOf(response, url)
        return response
    }

    /** One form POST to the website, as its own page sends one: from its origin, with the cookies it set. */
    suspend fun submit(url: HttpUrl, form: Map<String, String>): XResponse {
        val jar = jar()
        val headers = buildMap {
            put("User-Agent", webUserAgent)
            put("Accept", "text/html,*/*;q=0.8")
            put("Accept-Language", LANGUAGE)
            put("Origin", RedditHosts.WWW)
            if (jar.isNotEmpty()) put("Cookie", cookieHeader(jar))
        }
        val body = form.entries.joinToString("&") { (name, value) -> "${formEncode(name)}=${formEncode(value)}" }
        val response = inTurn { withDeadline(allowance(timeoutMillis, url), url) { http.post(url, headers, body, "$FORM; charset=utf-8") } }
        remember(response, emptyMap())
        return response
    }

    /** [request] once a place among the requests in flight is free; the wait for it counts against the read's budget, not the request's own deadline. */
    private suspend fun <T> inTurn(request: suspend () -> T): T = inFlight.withPermit { request() }

    /** The value of the cookie [name] the website set, if it did. */
    fun cookie(name: String): String? = synchronized(cookies) { cookies[name] }

    private fun jar(): Map<String, String> = synchronized(cookies) { LinkedHashMap(cookies) }

    /**
     * Keeps what the answer set, and [sent] consent once Reddit accepted it:
     * a refused one would otherwise ride along on every later request.
     * Several cookies can arrive comma-joined; only each `name=value` head matters.
     */
    private fun remember(response: XResponse, sent: Map<String, String>) = synchronized(cookies) {
        if (response.code == 200) cookies.putAll(sent)
        // Every Set-Cookie line, not only the first: OkHttp keeps them apart.
        response.headers("set-cookie").flatMap { it.split(cookieSeparator) }.forEach { piece ->
            val pair = piece.substringBefore(';').trim()
            val equals = pair.indexOf('=')
            if (equals > 0) cookies[pair.substring(0, equals).trim()] = pair.substring(equals + 1).trim()
        }
    }

    /** Reddit's answer as a failure, naming the host: which tells an account's read from an account-free one. */
    fun failureOf(response: XResponse, url: HttpUrl? = null): NetworkRequestException = NetworkRequestException(
        REDDIT,
        response.code,
        if (url == null) "HTTP ${response.code}" else "HTTP ${response.code} from ${url.host}",
        retryAt = retryAtOf(response),
    )

    /**
     * When Reddit said to ask again: its `Retry-After` (seconds or a date),
     * or on a throttle the API's `x-ratelimit-reset` (seconds to the window's end).
     */
    private fun retryAtOf(response: XResponse): Instant? {
        val retryAfter = response.header("retry-after")?.trim()?.let { value ->
            value.toLongOrNull()?.times(1000)
                ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - clock() }.getOrNull()
        }
        val reset = response.header("x-ratelimit-reset")?.trim()?.toDoubleOrNull()?.takeIf { response.code == 429 }?.let { (it * 1000).toLong() }
        // Reddit's CDN attaches `retry-after: 0` even on 403/200 answers; zero means no wait was named.
        val waitMillis = (retryAfter ?: reset)?.takeIf { it > 0 } ?: return null
        return Instant.ofEpochMilli(clock() + waitMillis)
    }

    /** The JSON object [response] holds; a page that is not one (a block page, most likely) is a failure. */
    fun objectOf(response: XResponse): J =
        J.parse(response.body).takeIf { it.raw is JsonObject } ?: throw unreadable("Response was not a JSON object", response.code)

    /** The JSON array [response] holds, as a thread's `[post, comments]` is. */
    fun arrayOf(response: XResponse): J =
        J.parse(response.body).takeIf { it.raw is JsonArray } ?: throw unreadable("Response was not a JSON array", response.code)

    private fun cookieHeader(jar: Map<String, String>) = jar.entries.joinToString("; ") { "${it.key}=${it.value}" }

    /** An installed app has no secret, so the password half is empty. */
    private fun basicAuth(clientId: String) =
        "Basic " + Base64.getEncoder().encodeToString("${clientId.trim()}:".toByteArray(Charsets.UTF_8))

    private fun formEncode(value: String) = URLEncoder.encode(value, Charsets.UTF_8)

    companion object {
        val TOKEN_URL = "${RedditHosts.WWW}/api/v1/access_token".toHttpUrl()
        const val FORM = "application/x-www-form-urlencoded"

        /** XTA's `RedditClient._timeout`: no read may wait longer than this. */
        const val REQUEST_TIMEOUT_MILLIS = 20_000L

        const val MAX_IN_FLIGHT = 3

        /** Fallback park duration when OAuth returns 429 without a Retry-After or x-ratelimit-reset header. */
        const val OAUTH_DEFAULT_COOLDOWN_MILLIS = 60_000L

        private const val LANGUAGE = "en-US,en;q=0.9"
        private val cookieSeparator = Regex(",(?=[^;]+=)")
    }
}
