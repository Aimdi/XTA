package com.aimdi.xtanative.networks.instagram

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Reads Instagram as XTA's guest-first client does (instagram_client.dart).
 * The homepage hands any visitor its `csrftoken` and `mid` cookies; with
 * those and Instagram's public web app id a guest reads `web_profile_info`,
 * a profile with its newest posts. A session pasted from a browser (or
 * copied from Threads) reads more: people search, the paged feed, Explore.
 * Read-only: nothing is liked, followed or commented on Instagram.
 *
 * A refusal is a [NetworkRequestException] named [NETWORK]: [NOT_FOUND] when
 * there is no such account, [RATE_LIMITED] while Instagram is limiting, 401
 * or 403 when it wants a login (its login page or `login_required`, though
 * answered with 200, is [LOGIN_REQUIRED]), [HIDDEN] when it answers a JSON
 * read with one of its web pages' "Page Not Found" (as it answers datacenter
 * addresses for accounts that exist), [UNREADABLE] for an answer that is
 * not the JSON asked for, and any other status as Instagram sent it. No
 * connection stays the IOException.
 *
 * @param cookies the Cookie header kept from an earlier start, or pasted; empty reads as a new guest.
 * @param onCookies hears the Cookie header whenever it changes, to keep it for the next start.
 * @param repairs the app id and user agent in force, which XTA's published repairs can replace.
 * @param guard what may leave: a 429 rests the client instead of being asked again elsewhere, and a session reads within its budgets.
 */
class InstagramClient(
    private val http: XHttp,
    cookies: String = "",
    private val onCookies: (String) -> Unit = {},
    private val repairs: () -> InstagramRepairs = { InstagramRepairs() },
    private val guard: InstagramReadGuard = InstagramReadGuard(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    private var jar: Map<String, String> = pastedCookies(cookies)

    private val warmMutex = Mutex()

    @Volatile
    private var apiWalledUntil: Long = 0L

    private data class CachedFirstPage(val page: Page<InstagramPost>, val cachedAt: Long)

    private data class CachedGuestDiscover(val perAccount: Int, val page: Page<InstagramPost>, val cachedAt: Long)

    private val firstPages = LinkedHashMap<String, CachedFirstPage>(16, 0.75f, true)

    private val discoverLock = Any()
    private val discoverPermits = Semaphore(GUEST_DISCOVER_CONCURRENCY)
    private val discoverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var cachedDiscover: CachedGuestDiscover? = null
    private var inFlightDiscover: Pair<Int, Deferred<Page<InstagramPost>>>? = null
    private var discoverGeneration: Long = 0L

    /** The cookies held, as a Cookie header. */
    val cookieHeader: String get() = headerOf(jar)

    /** Whether a whole session is held: the five cookies Instagram's web app signs in with. */
    val hasSession: Boolean get() = isSession(jar)

    /** Reads from now on with a pasted Cookie header: a browser's, or the Threads session XTA already holds. */
    fun setCookies(raw: String) {
        apiWalledUntil = 0L
        clearFirstPages()
        clearGuestDiscover()
        keep { pastedCookies(raw) }
    }

    /** Forgets every cookie: the next read starts as a new guest. */
    fun clearSession() {
        apiWalledUntil = 0L
        clearFirstPages()
        clearGuestDiscover()
        keep { emptyMap() }
    }

    /** The account [handle] names ("@name", "name" or a profile link). A private account is returned too, for its lock. */
    suspend fun profile(handle: String): InstagramProfile {
        val key = keyOf(handle)
        val (found, firstPage) = webProfile(key) { json ->
            val p = InstagramParser.profile(json)
            p to if (p != null) InstagramParser.profileMedia(json) else null
        }
        val profile = found ?: throw refusal(NOT_FOUND, "No Instagram account @$key")
        if (firstPage != null) {
            cacheFirstPage(key, firstPage)
            cacheFirstPage(profile.username.lowercase(), firstPage)
        }
        return profile
    }

    /** The newest posts that `web_profile_info` carries beside [handle]'s profile, and the cursor after them. */
    suspend fun profileMedia(handle: String): Page<InstagramPost> = webProfile(keyOf(handle), InstagramParser::profileMedia)

    /** The account [pk]'s posts after [cursor] from the API feed (`feed/user`), which wants a session. */
    suspend fun userFeed(pk: String, cursor: String? = null, count: Int = DEFAULT_FEED_COUNT): Page<InstagramPost> {
        val url = API.newBuilder().addPathSegments("api/v1/feed/user").addPathSegment(pk).addPathSegment("")
            .addQueryParameter("count", "$count")
            .maxId(cursor)
            .build()
        return json(get(url, referer = "$WEB/"), url, holding("items", InstagramParser::userFeed))
    }

    /**
     * A profile's posts page by page, as XTA's profile screen reads them: the
     * first page from [profileMedia] (reusing the page already carried by a
     * recent [profile] read when fresh), the next ones from [userFeed]. Only a
     * session pages on; a guest gets the first page alone. [pk] spares a
     * second profile read when the screen already has the profile.
     */
    suspend fun profilePosts(handle: String, cursor: String? = null, pk: String? = null): Page<InstagramPost> = when {
        cursor == null -> {
            val key = keyOf(handle)
            val first = takeCachedFirstPage(key) ?: profileMedia(handle)
            if (hasSession) first else Page(first.items, null)
        }
        !hasSession -> Page(emptyList(), null)
        else -> userFeed(pk ?: profile(handle).id, cursor)
    }

    /**
     * For you: Instagram's own Explore when a session reads it, else the
     * guest mix of public accounts ([guestDiscover]), which is one page.
     */
    suspend fun forYou(cursor: String? = null, force: Boolean = false): Page<InstagramPost> {
        val explore = if (hasSession) exploreUnlessRefused(cursor) else null
        return when {
            explore != null && explore.items.isNotEmpty() -> explore
            cursor.isNullOrEmpty() -> guestDiscover(force = force)
            else -> Page(emptyList(), null)
        }
    }

    /** Explore for a session: the web grid, or `topical_explore` when the grid is refused other than by a limit. */
    suspend fun exploreFeed(cursor: String? = null): Page<InstagramPost> {
        warmGuest()
        return try {
            explore(WEB_URL, "api/v1/discover/web/explore_grid", cursor)
        } catch (refused: NetworkRequestException) {
            if (refused.code == NOT_FOUND || refused.code == RATE_LIMITED) throw refused
            explore(API, "api/v1/discover/topical_explore", cursor)
        }
    }

    /**
     * The guest For you: the newest [perAccount] posts of each of
     * [InstagramDiscovery.HANDLES], read at most [GUEST_DISCOVER_CONCURRENCY]
     * at a time with pacing and interleaved. Non-empty results are cached for
     * [GUEST_DISCOVER_TTL_MILLIS] unless [force] is set, and concurrent
     * callers coalesce onto one in-flight fetch. Fails only when every account
     * failed, with a rate limit first if any.
     */
    suspend fun guestDiscover(perAccount: Int = 4, force: Boolean = false): Page<InstagramPost> {
        val deferred = synchronized(discoverLock) {
            if (!force) {
                val cached = cachedDiscover
                if (cached != null && cached.perAccount == perAccount && clock() - cached.cachedAt < GUEST_DISCOVER_TTL_MILLIS) {
                    return cached.page
                }
                inFlightDiscover?.takeIf { it.first == perAccount }?.second?.let { return@synchronized it }
            }
            val gen = discoverGeneration
            val job = discoverScope.async(start = CoroutineStart.LAZY) {
                try {
                    fetchGuestDiscover(perAccount).also { page ->
                        if (page.items.isNotEmpty()) {
                            synchronized(discoverLock) {
                                if (discoverGeneration == gen) {
                                    cachedDiscover = CachedGuestDiscover(perAccount, page, clock())
                                }
                            }
                        }
                    }
                } finally {
                    val self = coroutineContext[Job]
                    synchronized(discoverLock) {
                        if (inFlightDiscover?.second === self) inFlightDiscover = null
                    }
                }
            }
            inFlightDiscover = perAccount to job
            job
        }
        deferred.start()
        return deferred.await()
    }

    private suspend fun fetchGuestDiscover(perAccount: Int): Page<InstagramPost> {
        warmGuest()
        val reads = coroutineScope {
            InstagramDiscovery.HANDLES.mapIndexed { index, handle ->
                async {
                    discoverPermits.withPermit {
                        if (index >= GUEST_DISCOVER_CONCURRENCY) delay(GUEST_DISCOVER_PACE_MILLIS)
                        attempt { profileMedia(handle).items.take(perAccount) }
                    }
                }
            }.awaitAll()
        }
        val posts = InstagramDiscovery.interleave(reads.map { it.getOrDefault(emptyList()) })
        val failures = reads.mapNotNull { it.exceptionOrNull() }
        if (posts.isEmpty() && failures.isNotEmpty()) {
            throw failures.firstOrNull { (it as? NetworkRequestException)?.code == RATE_LIMITED } ?: failures.first()
        }
        return Page(posts, null)
    }

    /** People search (`topsearch`): one list, not paged. Instagram answers a guest with its login wall. */
    suspend fun searchUsers(query: String): List<InstagramSearchUser> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        warmGuest()
        val url = WEB_URL.newBuilder().addPathSegments("api/v1/web/search/topsearch").addPathSegment("")
            .addQueryParameter("query", q)
            .addQueryParameter("context", "user")
            .build()
        return json(get(url, referer = "$WEB/"), url, holding("users", InstagramParser::topSearch))
    }

    /** Visits the homepage for the `csrftoken` and `mid` cookies a guest reads with, coalescing concurrent callers. */
    suspend fun warmGuest() {
        if (hasGuestCookies()) return
        warmMutex.withLock {
            if (hasGuestCookies()) return
            get(WEB_URL, html = true)
        }
    }

    private fun hasGuestCookies(): Boolean {
        val held = jar
        return "csrftoken" in held && "mid" in held
    }

    private fun cacheFirstPage(key: String, page: Page<InstagramPost>) = synchronized(firstPages) {
        val now = clock()
        firstPages.values.removeAll { now - it.cachedAt >= FIRST_PAGE_TTL_MILLIS }
        firstPages[key.lowercase()] = CachedFirstPage(page, now)
        while (firstPages.size > MAX_FIRST_PAGES) firstPages.remove(firstPages.keys.first())
    }

    private fun takeCachedFirstPage(key: String): Page<InstagramPost>? = synchronized(firstPages) {
        val cached = firstPages.remove(key.lowercase()) ?: return null
        cached.page.takeIf { clock() - cached.cachedAt < FIRST_PAGE_TTL_MILLIS }
    }

    private fun clearFirstPages() = synchronized(firstPages) { firstPages.clear() }

    private fun clearGuestDiscover() = synchronized(discoverLock) {
        discoverGeneration++
        cachedDiscover = null
        inFlightDiscover = null
    }

    /**
     * `web_profile_info` from the API host, or from www when the API host wants a login or hides the account.
     * When `i.instagram.com` is walled and `www.instagram.com` succeeds, the failover sticks for
     * [API_WALL_COOLDOWN_MILLIS] so subsequent calls do not burn two budget units each.
     */
    private suspend fun <T> webProfile(username: String, parse: (J) -> T): T {
        warmGuest()
        if (clock() < apiWalledUntil) {
            return webProfileAt(WEB_URL, username, parse)
        }
        return try {
            webProfileAt(API, username, parse)
        } catch (refused: NetworkRequestException) {
            if (!isWall(refused.code)) throw refused
            val answer = webProfileAt(WEB_URL, username, parse)
            apiWalledUntil = clock() + API_WALL_COOLDOWN_MILLIS
            answer
        }
    }

    private suspend fun <T> webProfileAt(origin: HttpUrl, username: String, parse: (J) -> T): T {
        val url = origin.newBuilder().addPathSegments("api/v1/users/web_profile_info").addPathSegment("")
            .addQueryParameter("username", username)
            .build()
        return json(get(url, referer = "$WEB/$username/"), url, parse)
    }

    private suspend fun explore(origin: HttpUrl, path: String, cursor: String?): Page<InstagramPost> {
        val url = origin.newBuilder().addPathSegments(path).addPathSegment("")
            .addQueryParameter("is_prefetch", "false")
            .addQueryParameter("omit_cover_media", "false")
            .addQueryParameter("module", "explore_popular")
            .maxId(cursor)
            .build()
        return json(get(url, referer = "$WEB/explore/"), url, InstagramParser::explore)
    }

    private suspend fun exploreUnlessRefused(cursor: String?): Page<InstagramPost>? = try {
        exploreFeed(cursor)
    } catch (refused: NetworkRequestException) {
        if (refused.code == NOT_FOUND || refused.code == RATE_LIMITED) throw refused
        null
    }

    private suspend fun <T> attempt(read: suspend () -> T): Result<T> = try {
        Result.success(read())
    } catch (refused: NetworkRequestException) {
        Result.failure(refused)
    } catch (offline: IOException) {
        Result.failure(offline)
    }

    private suspend fun get(url: HttpUrl, referer: String? = null, html: Boolean = false): XResponse {
        val session = hasSession
        guard.depart(session)?.let { throw it }
        val response = http.get(url, headers(referer, html), followRedirects = true)
        // Every Set-Cookie line, not only the first: OkHttp keeps them apart.
        remember(response.headers("set-cookie").joinToString(",").ifEmpty { null })
        if (isLimit(response)) {
            val retryAfterMillis = InstagramReadGuard.retryAfter(response.header("Retry-After"), clock())
            if (response.header(RESTING_HEADER) != null) {
                val until = Instant.ofEpochMilli(clock() + (retryAfterMillis ?: DEFAULT_RESTING_MILLIS))
                throw NetworkRequestException(NETWORK, RATE_LIMITED, "Instagram host resting for ${url.encodedPath} until $until", retryAt = until)
            }
            val until = guard.limited(session, retryAfterMillis)
            throw NetworkRequestException(NETWORK, RATE_LIMITED, "Instagram limited ${url.encodedPath}; resting until $until", retryAt = until)
        }
        refusalOf(response, url, html)?.let { throw it }
        return response
    }

    private fun headers(referer: String?, html: Boolean): Map<String, String> {
        val values = repairs()
        val held = jar
        return buildMap {
            put("User-Agent", values.userAgent)
            put("Accept", if (html) ACCEPT_HTML else ACCEPT_JSON)
            put("Accept-Language", ACCEPT_LANGUAGE)
            put("X-IG-App-ID", values.appId)
            put("X-Requested-With", "XMLHttpRequest")
            put("Origin", WEB)
            referer?.let { put("Referer", it) }
            held["csrftoken"]?.let { put("X-CSRFToken", it) }
            if (held.isNotEmpty()) put("Cookie", headerOf(held))
        }
    }

    private fun refusalOf(response: XResponse, url: HttpUrl, html: Boolean): NetworkRequestException? = when {
        !html && response.code == NOT_FOUND && isWebPage(response.body) -> refusal(HIDDEN, "Instagram answered ${url.encodedPath} with its Page Not Found")
        !response.isSuccessful -> refusal(response.code, "Instagram answered ${response.code} to ${url.encodedPath}")
        !html && isWebPage(response.body) -> refusal(LOGIN_REQUIRED, "Instagram answered ${url.encodedPath} with its login page")
        else -> null
    }

    /**
     * [response]'s JSON through [parse], away from the caller's thread;
     * `login_required` in its place is a refusal, and any other answer that
     * says it failed (`"status": "fail"`) one that could not be used.
     */
    private suspend fun <T> json(response: XResponse, url: HttpUrl, parse: (J) -> T): T = withContext(Dispatchers.Default) {
        val json = J.parse(response.body)
        when {
            json.raw !is JsonObject && json.raw !is JsonArray ->
                throw refusal(UNREADABLE, "Instagram's answer to ${url.encodedPath} is not JSON")
            InstagramParser.loginRequired(json) -> throw refusal(LOGIN_REQUIRED, "Instagram wants a login for ${url.encodedPath}")
            json["status"].string == "fail" ->
                throw refusal(UNREADABLE, "Instagram failed ${url.encodedPath}: ${json["message"].string.orEmpty()}")
            else -> parse(json)
        }
    }

    /**
     * [parse] for an answer that holds its list under [key], empty or not;
     * one without it (reshaped, or an error with no `status`) could not be
     * used, and is not a list with nothing in it.
     */
    private fun <T> holding(key: String, parse: (J) -> T): (J) -> T = { json ->
        if (json[key].raw !is JsonArray) throw refusal(UNREADABLE, "Instagram's answer has no $key")
        parse(json)
    }

    private fun remember(setCookie: String?) {
        if (setCookie == null) return
        val set = setCookie.split(SET_COOKIE_SPLIT).mapNotNull(::cookieOf)
        keep { it + set }
    }

    private fun keep(change: (Map<String, String>) -> Map<String, String>) = synchronized(this) {
        jar = change(jar)
        onCookies(headerOf(jar))
    }

    private fun keyOf(handle: String): String =
        InstagramParser.handle(handle) ?: throw refusal(NOT_FOUND, "Not an Instagram username: $handle")

    private fun HttpUrl.Builder.maxId(cursor: String?): HttpUrl.Builder = apply {
        if (!cursor.isNullOrEmpty()) addQueryParameter("max_id", cursor)
    }

    companion object {
        /** The network every refusal names. */
        const val NETWORK = "instagram"
        const val NOT_FOUND = 404
        const val RATE_LIMITED = 429

        /** Instagram's login wall: its login page or `login_required` where JSON was asked for, both answered with 200. */
        const val LOGIN_REQUIRED = 401

        /** A JSON read answered with Instagram's "Page Not Found" web page: hidden from this network, not missing. */
        const val HIDDEN = 451

        /** An answer that is not the JSON asked for. */
        const val UNREADABLE = 502

        /** Default page size for `api/v1/feed/user/{pk}/`. */
        const val DEFAULT_FEED_COUNT = 33

        /** How long a first page parsed from `web_profile_info` is reused by `profilePosts`. */
        const val FIRST_PAGE_TTL_MILLIS = 2 * 60_000L

        /** How long `webProfile` skips `i.instagram.com` after it is walled and `www.instagram.com` answers. */
        const val API_WALL_COOLDOWN_MILLIS = 15 * 60_000L

        /** Maximum concurrent profile reads during [guestDiscover]. */
        const val GUEST_DISCOVER_CONCURRENCY = 2

        /** How long a [guestDiscover] result is reused before refreshing. */
        const val GUEST_DISCOVER_TTL_MILLIS = 10 * 60_000L

        /** Brief pacing pause before queued handles beyond [GUEST_DISCOVER_CONCURRENCY]. */
        const val GUEST_DISCOVER_PACE_MILLIS = 150L

        private const val MAX_FIRST_PAGES = 64
        private const val RESTING_HEADER = "X-XTA-Resting"
        private const val DEFAULT_RESTING_MILLIS = 60_000L

        private const val WEB = "https://www.instagram.com"
        private val WEB_URL = "$WEB/".toHttpUrl()
        private val API = "https://i.instagram.com/".toHttpUrl()
        private const val ACCEPT_HTML = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private const val ACCEPT_JSON = "application/json, text/plain, */*"
        private const val ACCEPT_LANGUAGE = "en-US,en;q=0.9"

        /** The cookies Instagram's web app is signed in with: all five make a session. */
        private val SESSION_COOKIES = listOf("sessionid", "csrftoken", "ds_user_id", "mid", "ig_did")

        /** Set-Cookie values joined into one are split where the next cookie's name begins, not at an expiry date's comma. */
        private val SET_COOKIE_SPLIT = Regex(",(?=[^;]+=)")

        /** Whether [cookieHeader] is a whole session, as a client holding it would read. */
        fun hasSession(cookieHeader: String): Boolean = isSession(pastedCookies(cookieHeader))

        private fun isSession(held: Map<String, String>): Boolean = SESSION_COOKIES.all { !held[it].isNullOrEmpty() }

        private fun refusal(code: Int, message: String) = NetworkRequestException(NETWORK, code, message)

        private fun isWall(code: Int): Boolean = code == 401 || code == 403 || code == HIDDEN

        /** A 429, or Instagram's "Please wait a few minutes" that it also sends with a 400. */
        private fun isLimit(response: XResponse): Boolean =
            response.code == RATE_LIMITED || (response.code == 400 && "Please wait a few minutes" in response.body)

        private fun isWebPage(body: String): Boolean = !body.startsWith("{") && !body.startsWith("[") && "<html" in body

        private fun headerOf(cookies: Map<String, String>): String = cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

        /** A pasted Cookie header ("name=value; …"), keeping only cookies with a name and a value. */
        private fun pastedCookies(raw: String): Map<String, String> =
            raw.split(';').mapNotNull(::cookieOf).filter { (name, value) -> name.isNotEmpty() && value.isNotEmpty() }.toMap()

        private fun cookieOf(piece: String): Pair<String, String>? {
            val pair = piece.substringBefore(';').trim()
            val equals = pair.indexOf('=')
            return if (equals > 0) pair.substring(0, equals).trim() to pair.substring(equals + 1).trim() else null
        }
    }
}
