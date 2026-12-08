package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NOT_CONFIGURED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.SESSION_SUSPENDED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.THROTTLED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNAUTHORIZED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.time.Instant
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

/**
 * How the reader's session asks Meta: the cookie API, pages and GraphQL of
 * threads.com with the cookies, and the app API with the Bearer. Every
 * request waits its turn in the session lane ([ThreadsDepartures]) as the
 * [guard] allows, is never sent from [ThreadsBackground] unless the reader
 * opted in ([ThreadsSession.useSessionApis]), and has what Meta said read
 * for a warning, a challenge or a sign-out. Nothing of it is shared or
 * tried again on its own.
 */
internal class ThreadsSessionRequests(
    private val http: XHttp,
    private val session: () -> ThreadsSession,
    private val memory: ThreadsMemory,
    private val lock: Any,
    private val repairs: () -> ThreadsRepairs,
    private val clock: () -> Long,
    private val guard: ThreadsAccountGuard,
    private val departures: ThreadsDepartures,
) {
    /** The session as the reader pasted it, read afresh on every request. */
    val current: ThreadsSession get() = session()

    /** The session when it has the cookies the cookie API needs; [NOT_CONFIGURED] when it does not. */
    fun requireCookies(): ThreadsSession =
        session().takeIf { it.hasCookies } ?: throw ThreadsException(NOT_CONFIGURED, "incomplete cookies")

    /** The device the app API is told it is asked from: made once, then kept in [memory]. */
    fun deviceId(): String = synchronized(lock) {
        memory.kept.deviceId?.trim()?.ifEmpty { null } ?: newDeviceId().also { id -> memory.kept = memory.kept.copy(deviceId = id) }
    }

    /** The cookie API's headers for [current]'s cookies. */
    fun cookieHeaders(current: ThreadsSession): Map<String, String> = ThreadsRequestHeaders.cookieApi(pinned(), current.cookies)

    /** The app API's headers for the Bearer [token] on [device]. */
    fun bearerHeaders(token: String, device: String): Map<String, String> = ThreadsRequestHeaders.bearer(pinned(), token, device)

    /**
     * A session read of JSON: through the [guard], paced (slower for a page
     * after a list's first, [paging]), and checked for what Meta said.
     * Redirects are followed here, so one to a challenge or Meta's sign-in
     * page is seen.
     */
    suspend fun read(url: HttpUrl, headers: Map<String, String>, paging: Boolean = false): J {
        val response = send(url, paging) { followed(url, headers) }
        checked(response, url)
        val body = ThreadsAnswers.json(response, url, manual = true)
        // Meta's `{"status": "fail", "message": …}` that is no warning ([checked]) is still no answer: read on, an empty list.
        if (body["status"].string == "fail") {
            throw ThreadsException(UNREACHABLE, "$url: fail: ${body["message"].string.orEmpty()}", response.code, manual = true)
        }
        return body
    }

    /**
     * A page of threads.com as the signed-in reader's browser is shown it:
     * a session read, through the guard, sent as a browser opens a page
     * (the cookies, no API header). A redirect to a challenge parks the
     * session and one to sign-in signs it out; when [followSafeRedirects] is
     * true (e.g. short `/t/CODE` links), same-host HTTPS redirects to non-root
     * paths are followed; any other redirect is a page Meta does not have for
     * this account.
     */
    suspend fun page(url: HttpUrl, followSafeRedirects: Boolean = false): String {
        val current = requireCookies()
        val headers = ThreadsRequestHeaders.sessionPage(pinned(), current.cookies)
        val response = send(url, paging = false) { pageFollowed(url, headers, followSafeRedirects) }
        return when (response.code) {
            200 -> response.body
            429 -> throw throttled(url, response)
            404 -> throw ThreadsException(NO_SUCH_FEED, "$url: 404", 404, manual = true)
            else -> throw ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code, manual = true)
        }
    }

    /**
     * A GraphQL query sent with the session's cookies, as threads.com's
     * signed-in client sends one: through the guard as every session read
     * is, its redirects read for a challenge or a sign-out. Only a query:
     * a [name] that is a mutation is never sent.
     */
    suspend fun query(name: String, docId: String, variables: JsonObject): J {
        require("Mutation" !in name) { "a session query only" }
        val current = requireCookies()
        val url = ThreadsLinks.web(ThreadsLinks.GRAPHQL)
        val body = ThreadsLinks.form(listOf("doc_id" to docId, "variables" to variables.toString()) + GuestQuery.relayForm(name))
        val headers = cookieHeaders(current) + mapOf("Content-Type" to ThreadsRequestHeaders.FORM, "X-FB-Friendly-Name" to name, "Origin" to ThreadsLinks.WEB)
        val response = send(url, paging = false) { http.post(url, headers, body, ThreadsRequestHeaders.FORM) }
        if (ThreadsAnswers.isRedirect(response)) {
            throw signal(url, response, ThreadsAnswers.location(response, url)) ?: ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code, manual = true)
        }
        checked(response, url)
        val answer = ThreadsAnswers.json(response, url, manual = true)
        // GraphQL's `errors` with no `data` beside them: the query was refused, not answered with nothing.
        if (answer["errors"].raw is JsonArray && answer["data"].raw !is JsonObject) {
            throw ThreadsException(UNREACHABLE, "$url: $name answered errors only", response.code, manual = true)
        }
        return answer
    }

    /**
     * A session request, refused before anything leaves from
     * [ThreadsBackground] unless the reader opted in, else sent in the
     * session lane ([ThreadsDepartures.inSessionLane]) and given up when
     * Meta does not answer in time.
     */
    private suspend fun send(url: HttpUrl, paging: Boolean, request: suspend () -> XResponse): XResponse {
        if (inBackground() && !session().useSessionApis) {
            throw ThreadsException(NOT_CONFIGURED, "no session read in the background", manual = true)
        }
        return departures.inSessionLane(paging) {
            withTimeoutOrNull(TIMEOUT_MILLIS) { request() } ?: throw SocketTimeoutException("$url: no answer in ${TIMEOUT_MILLIS / 1000} s")
        }
    }

    /** [url]'s answer with its redirects followed; one to a challenge parks the session, one to the sign-in page signs it out. */
    private suspend fun followed(url: HttpUrl, headers: Map<String, String>): XResponse {
        var at = url
        repeat(ThreadsAnswers.MAX_REDIRECTS + 1) {
            val response = http.get(at, headers, followRedirects = false)
            if (!ThreadsAnswers.isRedirect(response)) return response
            val next = ThreadsAnswers.location(response, at) ?: return response
            signal(url, response, next)?.let { throw it }
            if (!staysOn(url, next)) throw ThreadsException(UNREACHABLE, "$url: unsafe redirect", response.code, manual = true)
            at = next
        }
        throw ThreadsException(UNREACHABLE, "$url: too many redirects", manual = true)
    }

    /** [url]'s page with its redirects read as [page] says: followed only when [followSafe] and safe, else no such page. */
    private suspend fun pageFollowed(url: HttpUrl, headers: Map<String, String>, followSafe: Boolean): XResponse {
        var at = url
        repeat((if (followSafe) ThreadsAnswers.MAX_REDIRECTS else 0) + 1) {
            val response = http.get(at, headers, followRedirects = false)
            if (!ThreadsAnswers.isRedirect(response)) return response
            val next = ThreadsAnswers.location(response, at)
            signal(url, response, next)?.let { throw it }
            at = next?.takeIf { followSafe && staysOn(url, it) && it.pathSegments.any { segment -> segment.isNotEmpty() } }
                ?: throw ThreadsException(NO_SUCH_FEED, "$url: sent elsewhere", response.code, manual = true)
        }
        throw ThreadsException(UNREACHABLE, "$url: too many redirects", manual = true)
    }

    /** Whether [next] stays on [url]'s host over HTTPS. */
    private fun staysOn(url: HttpUrl, next: HttpUrl): Boolean = next.scheme == "https" && next.host.equals(url.host, ignoreCase = true)

    /** What a redirect to [next] says of the session: a challenge parks it, Meta's sign-in signs it out; null for any other place. */
    private fun signal(url: HttpUrl, response: XResponse, next: HttpUrl?): ThreadsException? = when (next?.let(ThreadsAccountSignals::ofRedirect)) {
        ThreadsSignal.CHALLENGE -> parked(url, response)
        ThreadsSignal.SIGNED_OUT -> signedOut(url, response.code)
        else -> null
    }

    /**
     * What Meta said to a session read. A throttle (429, "Please wait a few
     * minutes", Meta's spam or feedback flag) or `login_required` rests the
     * session ([ThreadsAccountGuard.warned]), a challenge or checkpoint too;
     * a 401, or a 403 that asks to log in, signs it out. Nothing of it is
     * tried again on its own.
     */
    private fun checked(response: XResponse, url: HttpUrl) {
        val signal = ThreadsAccountSignals.ofAnswer(response.code, response.body)
        when {
            response.code == 429 || signal == ThreadsSignal.THROTTLE -> throw throttled(url, response)
            signal == ThreadsSignal.CHALLENGE -> throw parked(url, response)
            signal == ThreadsSignal.LOGIN_REQUIRED -> {
                guard.warned(retryAfter(response))
                throw ThreadsException(SESSION_SUSPENDED, "$url: ${response.code}", response.code)
            }
            signal == ThreadsSignal.SIGNED_OUT -> throw signedOut(url, response.code)
            response.code == 403 -> throw ThreadsException(UNAUTHORIZED, "$url: 403", 403)
            response.code == 404 -> throw ThreadsException(NO_SUCH_FEED, "$url: 404", 404, manual = true)
            response.code != 200 -> throw ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code, manual = true)
        }
    }

    /**
     * A 429 or throttle signal. A synthetic 429 from `PluginHttpGuard` carrying
     * [RESTING_HEADER] means the host was locally parked (for instance by a
     * guest read), not a warning against the signed-in account, so it surfaces
     * the wait without calling [ThreadsAccountGuard.warned].
     */
    private fun throttled(url: HttpUrl, response: XResponse): ThreadsException {
        val retryAfterMillis = retryAfter(response)
        if (response.header(RESTING_HEADER) != null) {
            val until = Instant.ofEpochMilli(clock() + (retryAfterMillis ?: DEFAULT_RESTING_MILLIS))
            return ThreadsException(THROTTLED, "$url: host resting", response.code, retryAt = until)
        }
        return ThreadsException(THROTTLED, "$url: rate limited", response.code, retryAt = guard.warned(retryAfterMillis))
    }

    /** Meta wants the person to prove who they are, or suspended the account: the session rests at once, as after any warning. */
    private fun parked(url: HttpUrl, response: XResponse): ThreadsException =
        ThreadsException(SESSION_SUSPENDED, "$url: challenge", response.code, retryAt = guard.warned(retryAfter(response)))

    /** Meta says the session is gone: it is not used again until the reader signs in again. */
    private fun signedOut(url: HttpUrl, code: Int): ThreadsException {
        guard.signedOut()
        return ThreadsException(UNAUTHORIZED, "$url: signed out", code)
    }

    private fun retryAfter(response: XResponse): Long? = ThreadsAccountSignals.retryAfter(response.header("Retry-After"), clock())

    /** The headers this session was first sent, kept for its life ([ThreadsAccountGuard.headers]). */
    private fun pinned(): ThreadsSessionHeaders = guard.headers { ThreadsSessionHeaders.of(repairs()) }

    private companion object {
        const val TIMEOUT_MILLIS = 25_000L
        const val RESTING_HEADER = "X-XTA-Resting"
        const val DEFAULT_RESTING_MILLIS = 60_000L

        fun newDeviceId(): String {
            val random = SecureRandom()
            fun hex(bytes: Int) = ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            return "${hex(4)}-${hex(2)}-${hex(2)}-${hex(2)}-${hex(6)}"
        }
    }
}
