package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.SIGN_IN_REQUIRED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

/**
 * Public pages and guest GraphQL, asked as a logged-out browser asks them.
 * No session is spent, so a session's cooldown is no concern here; but a
 * request two screens send alike leaves once ([ThreadsGuestAnswers]), and a
 * limit Meta sets rests every guest read ([ThreadsGuestRest]). Each page
 * read leaves its LSD token and Relay's provided variables for the queries
 * after it.
 */
internal class ThreadsGuestRequests(
    private val http: XHttp,
    private val repairs: () -> ThreadsRepairs,
    private val memory: ThreadsMemory,
    private val lock: Any,
    private val clock: () -> Long,
    private val departures: ThreadsDepartures,
    private val rest: ThreadsGuestRest,
) {
    private val answers = ThreadsGuestAnswers(clock)

    /** The values the pages read gave Relay's provided variables ([ThreadsRelayProviders]), the latest of each. */
    private val relayProviders = LinkedHashMap<String, Boolean>()

    /** How many guest requests were answered without being sent, shared with another screen's read of the same page or query. */
    val shared: Int get() = answers.shared

    /**
     * A public page as a logged-out browser sees it. It spends no session, so
     * it ignores the session's cooldown. Redirects are followed here, one
     * departure for all of them, so that one to Meta's sign-in page is told
     * apart from a page that is missing.
     */
    suspend fun page(url: HttpUrl): String {
        val headers = ThreadsRequestHeaders.guestPage(repairs().webUserAgent)
        val response = send("GET $url", url) { followed(url, headers) }
        return when (response.code) {
            200 -> response.body.also {
                withContext(Dispatchers.Default) {
                    rememberLsd(ThreadsPages.lsd(it))
                    rememberProviders(it)
                }
            }
            404 -> throw ThreadsException(NO_SUCH_FEED, "$url: 404", 404)
            429 -> throw rest.throttled(url, response)
            else -> throw ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code)
        }
    }

    /**
     * A public page the reader opened: as a guest is shown it, and, where
     * Meta sends a guest to sign in, as the reader's own cookies are shown
     * it ([signedIn]), when there are any. Only for what a reader opens (a
     * post, a profile's tab): a read made on its own in the background stays
     * a guest's, and so does everything a guest is given.
     */
    suspend fun opened(url: HttpUrl, signedIn: ThreadsSessionRequests): String = try {
        page(url)
    } catch (e: ThreadsException) {
        if (e.failure != SIGN_IN_REQUIRED || !signedIn.current.hasCookies || inBackground()) throw e
        signedIn.page(url, followSafeRedirects = true)
    }

    /** One guest GraphQL query, as a logged-out threads.com page at [referer] asks it with its [lsd] token; paced as a guest read. */
    suspend fun graphql(query: GuestQuery, lsd: String, referer: String, path: String = ThreadsLinks.GRAPHQL): XResponse {
        val values = repairs()
        val url = ThreadsLinks.web(path)
        val body = ThreadsLinks.form(listOf("lsd" to lsd, "doc_id" to query.docId, "variables" to query.variables.toString()) + query.extraForm)
        val headers = ThreadsRequestHeaders.guestQuery(values, lsd, query.name, referer)
        return send("POST $url $body", url) { http.post(url, headers, body, ThreadsRequestHeaders.FORM) }
    }

    /**
     * What guest GraphQL answered [query], asked as the page at [at] asks
     * it: its JSON objects, none when it is not JSON. A throttle or a server
     * that failed is thrown; any other refusal is null.
     */
    suspend fun answered(query: GuestQuery, lsd: String, at: HttpUrl): List<JsonElement>? {
        val referer = at.encodedPath + (at.encodedQuery?.let { "?$it" } ?: "")
        val url = ThreadsLinks.web(ThreadsLinks.GRAPHQL)
        val response = graphql(query, lsd, referer)
        return when {
            response.code == 429 -> throw rest.throttled(url, response)
            response.code >= 500 -> throw ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code)
            response.code != 200 -> null
            else -> ThreadsNextPages.answer(response.body)
        }
    }

    /**
     * A read [ThreadsBundleReads] names, asked as the page at [at] asks it:
     * the answers that carry `data`. Null, with nothing asked, while its
     * [docId] is empty ([ThreadsRepairs.WAITING]); null too when the page
     * gives no token (with [readPage] false a token is never fetched for
     * it) or Meta refuses. Relay's provided variables go with [variables]
     * ([ThreadsRelayProviders]): every one seen, or only those of
     * [provided] for a query whose bundle says which it declares.
     */
    suspend fun bundleRead(
        docId: String,
        name: String,
        variables: JsonObject,
        at: HttpUrl,
        readPage: Boolean = true,
        provided: Set<String>? = null,
    ): List<JsonElement>? {
        if (docId.isEmpty()) return null
        val lsd = freshLsd() ?: (if (readPage) ThreadsPages.lsd(page(at)) else null) ?: return null
        val sent = ThreadsRelayProviders.with(variables, providers(), provided)
        return answered(GuestQuery(docId, name, sent, GuestQuery.relayForm(name)), lsd, at)
            ?.filter { (it as? JsonObject)?.get("data") is JsonObject }
            ?.ifEmpty { null }
    }

    /** A guest read Meta refused for now: every guest read rests ([ThreadsGuestRest.throttled]). */
    fun throttled(url: HttpUrl, response: XResponse): ThreadsException = rest.throttled(url, response)

    /** The LSD token of a page read in the last ten minutes: page-scoped, so it serves every account's GraphQL call. */
    fun freshLsd(): String? {
        val kept = memory.kept
        val at = kept.guestLsdAt ?: return null
        return kept.guestLsd?.ifEmpty { null }?.takeIf { clock() - at <= LSD_TTL_MILLIS }
    }

    /** Keeps [lsd], when a page gave one, for the guest queries after it. */
    fun rememberLsd(lsd: String?) {
        if (lsd.isNullOrEmpty()) return
        synchronized(lock) { memory.kept = memory.kept.copy(guestLsd = lsd, guestLsdAt = clock()) }
    }

    /** The latest value the pages read gave each of Relay's provided variables. */
    fun providers(): Map<String, Boolean> = synchronized(relayProviders) { relayProviders.toMap() }

    private fun rememberProviders(page: String) {
        val named = ThreadsRelayProviders.read(page)
        if (named.isNotEmpty()) synchronized(relayProviders) { relayProviders.putAll(named) }
    }

    /** [url]'s answer after at most [ThreadsAnswers.MAX_REDIRECTS] redirects; one to the sign-in page is [SIGN_IN_REQUIRED]. */
    private suspend fun followed(url: HttpUrl, headers: Map<String, String>): XResponse {
        var at = url
        repeat(ThreadsAnswers.MAX_REDIRECTS + 1) {
            val response = http.get(at, headers, followRedirects = false)
            if (!ThreadsAnswers.isRedirect(response)) return response
            val next = ThreadsAnswers.location(response, at) ?: return response
            if (ThreadsLinks.isSignInPage(next)) throw ThreadsException(SIGN_IN_REQUIRED, "$url: sent to sign in", response.code)
            at = next
        }
        throw ThreadsException(UNREACHABLE, "$url: too many redirects")
    }

    /** A guest request, shared with an identical one another screen sends or was just answered ([ThreadsGuestAnswers]). */
    private suspend fun send(key: String, url: HttpUrl, request: suspend () -> XResponse): XResponse =
        answers.send(key, inBackground(), depart = { departures.inTurn(asGuest = true) }) {
            withTimeoutOrNull(TIMEOUT_MILLIS) { request() } ?: throw SocketTimeoutException("$url: no answer in ${TIMEOUT_MILLIS / 1000} s")
        }

    private companion object {
        /** A guest read that has not answered in this long is given up: a public page answers in a few seconds or not at all. */
        const val TIMEOUT_MILLIS = 12_000L
        const val LSD_TTL_MILLIS = 10 * 60 * 1000L
    }
}
