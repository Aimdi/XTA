package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.repairs.RepairKind
import com.aimdi.xtanative.core.repairs.RepairSlot
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.reddit.RedditHosts.OAUTH
import com.aimdi.xtanative.networks.reddit.RedditHosts.OLD
import com.aimdi.xtanative.networks.reddit.RedditHosts.WWW
import com.aimdi.xtanative.networks.reddit.RedditHosts.WWW_PIECES
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * How a read reaches Reddit (XTA's `RedditReadSession`). With nothing set it
 * reads what Reddit serves a reader without an account. A [clientId] switches
 * to app-only API reads with Reddit's documented rate limits; a [userToken],
 * from a sign-in, reads as that account. [preferPublic] keeps the
 * account-free route even when a credential is there.
 */
data class RedditSession(
    val clientId: String = "",
    val userToken: String? = null,
    val preferPublic: Boolean = false,
) {
    /** Reads with no credential at all: asked for, or nothing to read with. */
    val anonymous: Boolean get() = preferPublic || (userToken == null && clientId.isBlank())

    companion object {
        val ANONYMOUS = RedditSession()
    }
}

/**
 * The reads XTA Native asks of Reddit (XTA's `RedditClient`). Read-only:
 * nothing is posted, voted on, saved or subscribed to on Reddit.
 *
 * Without an account it reads www.reddit.com, the part of Reddit still
 * served to a reader without one; old.reddit's HTML and the public `.json`
 * endpoints are tried after it, and the route that answered is asked first
 * next time. With a client id or a sign-in it reads the API, and falls back
 * to the website where the API refuses a thread, a post or a search.
 *
 * A refusal is a [NetworkRequestException] whose code is Reddit's status, or
 * the one a refusal in the page itself stands for: 403 refused or blocked,
 * 404 not there (private, banned, missing), 429 throttled. No connection is
 * the [IOException] the [XHttp] threw.
 */
class RedditClient(
    http: XHttp,
    /** The browser the website is asked as: XTA's repairable `reddit.web_user_agent`. */
    webUserAgent: String = WEB_USER_AGENT,
    private val clock: () -> Long = System::currentTimeMillis,
    /** What one listing, thread or search may take in all, across every route it tries. */
    private val readBudgetMillis: Long = READ_BUDGET_MILLIS,
    /** How long one request may wait for its answer. */
    timeoutMillis: Long = RedditTransport.REQUEST_TIMEOUT_MILLIS,
    /** Told of an account's token Reddit answered with a 401: [RedditSignIn.rejected]. */
    onUserTokenRejected: (String) -> Unit = {},
) {
    private val transport = RedditTransport(http, webUserAgent, clock, timeoutMillis, onUserTokenRejected)
    private val routes = PublicRoutes(clock)

    /** www.reddit.com's pages are a megabyte each, mostly styles: parsed two at a time, so a refresh of many communities does not hold a dozen. */
    private val parses = Semaphore(2)

    /** Community pictures noticed on pages fetched for another reason, so a feed rarely pays for its icons. */
    private val icons = ConcurrentHashMap<String, String>()

    private data class CachedGallery(val images: List<String>, val cachedAt: Long)

    private val galleryLock = Any()
    private val galleryCache = LinkedHashMap<String, CachedGallery>(16, 0.75f, true)
    private val galleryInFlight = HashMap<String, Deferred<List<String>>>()
    private val galleryScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Whether an app-only token is cached and still good. */
    val hasToken: Boolean get() = transport.hasToken

    /** Drops the app-only token: the client id changed, or the reader who had it left. */
    fun forgetToken() = transport.forgetToken()

    /**
     * Confirms [clientId] buys a token, for a settings screen.
     *
     * @throws IllegalArgumentException when [clientId] is blank.
     */
    suspend fun verify(clientId: String): Boolean = reading {
        forgetToken()
        transport.authorize(clientId)
        true
    }

    /**
     * A page of [subreddit]'s posts (XTA's `fetchSubreddit`); `popular` and
     * `all` are Reddit's site-wide rails. [after] is the [Page.next] of the
     * page before. A private, banned or missing community is a 404, a
     * quarantined one a 403; an empty one is an empty page.
     */
    suspend fun listing(
        subreddit: String,
        sort: RedditSort = RedditSort.HOT,
        timeFilter: RedditTimeFilter = RedditTimeFilter.DAY,
        after: String? = null,
        limit: Int = PAGE_SIZE,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): Page<RedditPost> = reading {
        val name = normaliseSubreddit(subreddit) ?: throw notFound("Not a subreddit name: $subreddit")
        val query = buildMap {
            put("limit", "$limit")
            // Real characters instead of HTML entities in titles and text.
            put("raw_json", "1")
            if (sort.usesTimeFilter) put("t", timeFilter.query)
            if (!after.isNullOrEmpty()) put("after", after)
        }
        if (session.anonymous) {
            budgeted { publicListing(name, sort, query) }
        } else {
            // A token Reddit no longer takes is no reason for an empty feed: the public routes still serve one.
            orElse({ listingOf(transport.read(redditUrl("$OAUTH/r/$name/${sort.path}", query), transport.token(session))) }) { failure ->
                if (failure is NetworkRequestException && failure.code == 401) budgeted { publicListing(name, sort, query) } else throw failure
            }
        }
    }

    /**
     * Whether a multi-subreddit combined listing (`r/a+b+...`) can be attempted
     * for [session]: always with an API credential, and anonymously only when
     * the preferred public route is a multi-capable one (old.reddit HTML or
     * `.json`), never bypassing a working `www.reddit.com` partial route.
     */
    internal fun canMultiList(session: RedditSession): Boolean =
        !session.anonymous || routes.inOrder().firstOrNull().let { it != null && it != PublicRoute.WWW }

    /** Whether `www.reddit.com` is not currently cooling down from a refusal. */
    internal fun hasFreshWww(): Boolean = routes.isFresh(PublicRoute.WWW)

    /**
     * One combined listing across multiple [subreddits] (`r/sub1+sub2+...`),
     * cutting N per-community requests down to one on endpoints that support
     * multi-subreddit paths (OAuth, old.reddit HTML, and public `.json`).
     */
    suspend fun multiListing(
        subreddits: Collection<String>,
        sort: RedditSort = RedditSort.HOT,
        timeFilter: RedditTimeFilter = RedditTimeFilter.DAY,
        limit: Int = PAGE_SIZE,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): Page<RedditPost> = reading {
        val names = subreddits.map { normaliseSubreddit(it) ?: throw notFound("Not a subreddit name: $it") }
        if (names.isEmpty()) return@reading Page(emptyList(), null)
        val combined = names.joinToString("+")
        val query = buildMap {
            put("limit", "$limit")
            put("raw_json", "1")
            if (sort.usesTimeFilter) put("t", timeFilter.query)
        }
        if (session.anonymous) {
            budgeted { publicListing(combined, sort, query, multi = true) }
        } else {
            orElse({ listingOf(transport.read(redditUrl("$OAUTH/r/$combined/${sort.path}", query), transport.token(session))) }) { failure ->
                if (failure is NetworkRequestException && failure.code == 401) budgeted { publicListing(combined, sort, query, multi = true) } else throw failure
            }
        }
    }

    /**
     * Routes are tried most likely first, and the first that answers ends the
     * search, so the common case costs one request. A verdict (private,
     * banned, quarantined, missing) ends it too: no other host will disagree.
     * A login page is no verdict: it answers for its host alone. Nor is an
     * empty first page from www, which is also what it serves for a missing
     * community or in place of one it would not serve: the other routes are
     * asked, and only when none of them answers is the community empty.
     */
    private suspend fun publicListing(name: String, sort: RedditSort, query: Map<String, String>, multi: Boolean = false): Page<RedditPost> {
        val toTry = routes.inOrder().let { if (multi) it.filter { r -> r != PublicRoute.WWW } else it }
        if (toTry.isEmpty()) throw publicFailure(routes.earliestRefusal(), name)
        var worst: Exception? = null
        var empty: Page<RedditPost>? = null
        for (route in toTry) {
            when (val attempt = attempt(route, name, sort, query)) {
                is RouteAttempt.Hit -> return attempt.page.also { routes.remember(route) }
                is RouteAttempt.Empty -> empty = empty ?: attempt.page
                is RouteAttempt.Verdict -> throw attempt.failure.also { routes.remember(route) }
                is RouteAttempt.Miss -> {
                    notePublicFailure(route, attempt.failure)
                    worst = moreTelling(worst, attempt.failure)
                }
            }
        }
        empty?.let { return it }
        throw publicFailure(worst, name)
    }

    /** Notes a refusal from [route] so subsequent calls skip it during its cooldown. */
    private fun notePublicFailure(route: PublicRoute, failure: Exception) {
        cooldownOf(failure)?.let { routes.refuse(route, it, failure as? NetworkRequestException) }
    }

    /**
     * How long a route that failed so is left alone, or null when it is not
     * left alone at all: only a refusal (403, 429, a block or browser-check
     * page, a login wall) is worth waiting out, for as long as Reddit said
     * when it said. A timeout or a dropped connection says nothing about the
     * route, so the next read asks it again.
     */
    private fun cooldownOf(failure: Exception): Long? {
        val refusal = (failure as? NetworkRequestException)?.takeIf { it.code == 403 || it.code == 429 } ?: return null
        val asked = refusal.retryAt?.toEpochMilli()?.minus(clock()) ?: return PublicRoutes.COOLDOWN_MILLIS
        return asked.coerceIn(PublicRoutes.MIN_COOLDOWN_MILLIS, PublicRoutes.MAX_COOLDOWN_MILLIS)
    }

    /** One route's turn: only what the answer says comes back; a failed connection is a miss like a refusal, though not one that parks the route. */
    private suspend fun attempt(route: PublicRoute, name: String, sort: RedditSort, query: Map<String, String>): RouteAttempt =
        orElse({
            when (route) {
                PublicRoute.WWW -> wwwListing(name, sort, query)
                PublicRoute.HTML -> scrapedListing(name, sort, query)
                PublicRoute.WWW_JSON -> publicJsonListing(WWW, name, sort, query)
                PublicRoute.OLD_JSON -> publicJsonListing(OLD, name, sort, query)
            }
        }) { RouteAttempt.Miss(it) }

    /** A community's posts from the piece of www.reddit.com that loads them. */
    private suspend fun wwwListing(name: String, sort: RedditSort, query: Map<String, String>): RouteAttempt {
        val url = redditUrl("$WWW_PIECES/community-more-posts/${sort.path}/", wwwFeedQuery(name, query["t"], query["after"]))
        val response = transport.read(url)
        if (response.code != 200) return RouteAttempt.Miss(transport.failureOf(response, url))
        // Past the last post, the partial endpoint answers 200 with an empty body: the list has ended cleanly.
        if (response.body.isBlank() && !query["after"].isNullOrEmpty()) return RouteAttempt.Hit(Page(emptyList(), null))
        val page = wwwParse(response.body, RedditWww::listing)
        return when {
            page.kind != WwwPageKind.READ -> RouteAttempt.Miss(wwwRefusal(page.kind, url))
            page.posts.isEmpty() && query["after"].isNullOrEmpty() -> RouteAttempt.Empty(Page(emptyList(), null))
            else -> RouteAttempt.Hit(Page(page.posts, page.after))
        }
    }

    /** A feed piece's query: whose, which window, and after which post, in the cursor form the site's own paging carries. */
    private fun wwwFeedQuery(name: String, window: String?, after: String?): Map<String, String?> = mapOf(
        "name" to name,
        "t" to window?.uppercase(),
        "after" to after?.ifEmpty { null }?.let(RedditWww::cursorParam),
    )

    /**
     * A listing off old.reddit's HTML. The over-18 gate is answered with the
     * cookie its own form sets: Reddit wants consent recorded, not an
     * account, and the cookie is kept for the rest of the session.
     */
    private suspend fun scrapedListing(name: String, sort: RedditSort, query: Map<String, String>): RouteAttempt {
        val url = redditUrl("$OLD/r/$name/${sort.path}", query - "raw_json")
        val first = transport.read(url)
        statusVerdict(first, name, url)?.let { return it }
        val firstPage = RedditOldListing.page(first.body)
        val (response, page) = if (firstPage.kind == OldPageKind.OVER18_GATE) {
            transport.read(url, consent = OVER18).let { it to RedditOldListing.page(it.body) }
        } else {
            first to firstPage
        }
        if ('+' !in name) rememberIcon(name, page.icon)
        pageVerdict(page.kind, name)?.let { return it }
        return if (response.code == 200 && page.kind == OldPageKind.LISTING) {
            RouteAttempt.Hit(Page(page.posts, page.after))
        } else {
            RouteAttempt.Miss(transport.failureOf(response, url))
        }
    }

    /** The `.json` listings, in case their shutdown is not total for this reader. */
    private suspend fun publicJsonListing(base: String, name: String, sort: RedditSort, query: Map<String, String>): RouteAttempt {
        val url = redditUrl("$base/r/$name/${sort.path}.json", query)
        val response = transport.read(url)
        statusVerdict(response, name, url)?.let { return it }
        if (response.code != 200) return RouteAttempt.Miss(transport.failureOf(response, url))
        publicJsonRefusal(response, url)?.let { return RouteAttempt.Miss(it) }
        return RouteAttempt.Hit(listingOf(response))
    }

    /** A 200 answer on a `.json` endpoint that actually served an HTML login or block page after a redirect. */
    private fun publicJsonRefusal(response: XResponse, url: HttpUrl): NetworkRequestException? {
        val trimmed = response.body.trimStart()
        if (trimmed.isEmpty() || trimmed.startsWith('{') || trimmed.startsWith('[')) return null
        return when {
            "blocked by network security" in trimmed.lowercase() -> blocked("${url.host} blocked the request by network security")
            RedditOldListing.isLoginPageHtml(trimmed) -> blocked("${url.host} answered with a login page")
            else -> null
        }
    }

    /**
     * What a status alone settles, or null when the body must be read. A
     * redirect to the login page refuses this host, not the community; 403
     * carries the private and quarantined pages, so its body is read.
     */
    private fun statusVerdict(response: XResponse, name: String, url: HttpUrl): RouteAttempt? {
        if (response.code == 404) return RouteAttempt.Verdict(notFound("HTTP 404 from ${url.host}: no r/$name"))
        val login = response.header("location")?.takeIf { response.code in 300..399 && "/login" in it }
        if (login != null) return RouteAttempt.Miss(blocked("HTTP ${response.code} to a login page ($login)"))
        return if (response.code == 200 || response.code == 403) null else RouteAttempt.Miss(transport.failureOf(response, url))
    }

    /** The verdict a page carries, or null when it is a listing to be used. */
    private fun pageVerdict(kind: OldPageKind, name: String): RouteAttempt? = when (kind) {
        OldPageKind.PRIVATE -> RouteAttempt.Verdict(notFound("r/$name is private"))
        OldPageKind.BANNED -> RouteAttempt.Verdict(notFound("r/$name has been banned"))
        OldPageKind.QUARANTINED -> RouteAttempt.Verdict(blocked("r/$name is quarantined"))
        OldPageKind.LOGIN_WALL -> RouteAttempt.Miss(blocked("Reddit answered with a login page"))
        OldPageKind.LISTING, OldPageKind.OVER18_GATE, OldPageKind.UNREADABLE -> null
    }

    /** Which of two failures is worth reporting: a throttle and a refusal say more than a reshaped page. */
    private fun moreTelling(a: Exception?, b: Exception?): Exception? = if (rank(b) > rank(a)) b else a

    private fun rank(failure: Exception?): Int = when {
        failure == null -> 0
        failure is NetworkRequestException && failure.code == 429 -> 4
        failure is NetworkRequestException && failure.code == 403 -> 3
        failure is IOException -> 2
        else -> 1
    }

    /** What to report when no route served a listing: what actually happened, which usually passes. */
    private fun publicFailure(worst: Exception?, name: String): Exception {
        worst ?: return unreadable("No public route served r/$name")
        val code = (worst as? NetworkRequestException)?.code?.takeIf { it == 403 || it == 429 }
        return if (code != null && worst.message.orEmpty().startsWith("HTTP $code")) refused(code, "HTTP $code from both public hosts", worst.retryAt) else worst
    }

    /**
     * What [subreddit] says about itself (XTA's `fetchSubredditAbout`): its
     * `about.json` over the API; without an account, what www.reddit.com's
     * community search says, then the public `about.json`, then the
     * old.reddit sidebar. The search shows no subscriber count.
     */
    suspend fun about(subreddit: String, session: RedditSession = RedditSession.ANONYMOUS): RedditSubredditAbout =
        about(subreddit, session, parkWww = true)

    private suspend fun about(subreddit: String, session: RedditSession, parkWww: Boolean): RedditSubredditAbout = budgetedRead {
        val name = normaliseSubreddit(subreddit) ?: throw notFound("Not a subreddit name: $subreddit")
        if (session.anonymous) {
            aboutFromWww(name, parkWww) ?: aboutFromPublicJson(name) ?: aboutFromSidebar(name)
        } else {
            val token = transport.token(session)
            val response = transport.read(redditUrl("$OAUTH/r/$name/about.json", RAW_JSON), token)
            // An answer without its `data` is no community at all, not one that says nothing about itself.
            val data = transport.objectOf(response)["data"].takeIf { it.raw is JsonObject } ?: throw unreadable("About r/$name has no data", response.code)
            aboutOf(data, name)
        }
    }

    private fun aboutOf(data: J, name: String) = RedditJson.about(data, name).also { rememberIcon(name, it.iconUrl) }

    private suspend fun aboutFromWww(name: String, parkOnFailure: Boolean = true): RedditSubredditAbout? {
        if (!routes.isFresh(PublicRoute.WWW)) return null
        val found = orElse({ wwwSearch(wwwSearchUrl(name, "communities"), RedditWwwSearch::communities) }) { failure ->
            if (parkOnFailure) notePublicFailure(PublicRoute.WWW, failure)
            null
        } ?: return null
        val match = found.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        rememberIcon(name, match.iconUrl)
        return RedditSubredditAbout(name = match.name, description = match.description, iconUrl = match.iconUrl)
    }

    /** The account-free `about.json`; www is often refused, and old.reddit is a second door onto the same JSON. */
    private suspend fun aboutFromPublicJson(name: String): RedditSubredditAbout? =
        listOf(WWW to PublicRoute.WWW_JSON, OLD to PublicRoute.OLD_JSON).firstNotNullOfOrNull { (base, route) ->
            if (!routes.isFresh(route)) return@firstNotNullOfOrNull null
            orElse({
                val url = redditUrl("$base/r/$name/about.json", RAW_JSON)
                val response = transport.read(url)
                if (response.code != 200) {
                    notePublicFailure(route, transport.failureOf(response, url))
                    null
                } else {
                    publicJsonRefusal(response, url)?.let {
                        notePublicFailure(route, it)
                        return@orElse null
                    }
                    transport.objectOf(response)["data"].takeIf { it.exists }?.let { aboutOf(it, name) }
                }
            }) { failure ->
                notePublicFailure(route, failure)
                null
            }
        }

    private suspend fun aboutFromSidebar(name: String): RedditSubredditAbout {
        if (!routes.isFresh(PublicRoute.HTML)) {
            throw routes.refusalOf(PublicRoute.HTML) ?: routes.earliestRefusal() ?: unreadable("No sidebar for r/$name")
        }
        val body = orElse({ scrape(redditUrl("$OLD/r/$name/", mapOf("limit" to "1"))) }) { failure ->
            notePublicFailure(PublicRoute.HTML, failure)
            throw failure
        } ?: throw unreadable("No sidebar for r/$name")
        val side = RedditOldListing.sidebar(body)
        val icon = RedditOldListing.subredditIcon(body)
        rememberIcon(name, icon)
        return RedditSubredditAbout(name, side.title, side.description, side.subscribers, side.activeUsers, iconUrl = icon)
    }

    /** [subreddit]'s picture if already noticed in memory; makes no network request. */
    fun cachedIcon(subreddit: String): String? {
        val name = normaliseSubreddit(subreddit) ?: return null
        return icons[name.lowercase()]?.ifEmpty { null }
    }

    /**
     * [subreddit]'s own picture, or null when it has none to find (XTA's
     * `fetchSubredditIcon`): one noticed before, its `about`, or, when the API
     * answered that, its old.reddit page; without an account `about` already
     * ended on that page, so it is not asked twice. Never throws: a feed must
     * not fail because a picture did.
     */
    suspend fun icon(subreddit: String, session: RedditSession = RedditSession.ANONYMOUS): String? = budgetedRead {
        val name = normaliseSubreddit(subreddit) ?: return@budgetedRead null
        icons[name.lowercase()]?.let { return@budgetedRead it.ifEmpty { null } }
        // A decorative icon lookup must never park www.reddit.com for actual feed listings.
        quietly { about(name, session, parkWww = false).iconUrl }?.let { return@budgetedRead it }
        if (session.anonymous) return@budgetedRead icons[name.lowercase()]
        quietly {
            rememberIcon(name, scrape(redditUrl("$OLD/r/$name/", mapOf("limit" to "1")))?.let(RedditOldListing::subredditIcon))
            icons[name.lowercase()]
        }
    }

    /** Keeps [icon] as [subreddit]'s picture; `about.json`'s community icon is not replaced by an old header image. */
    private fun rememberIcon(subreddit: String, icon: String?) {
        val url = RedditMedia.communityIconUrl(icon, icon) ?: return
        icons.compute(subreddit.lowercase()) { _, existing ->
            if (existing != null && STYLES in existing && STYLES !in url) existing else url
        }
    }

    /**
     * Posts matching [query], across Reddit or within [subreddit]. The API
     * with an account; without one www.reddit.com's search, then the public
     * `.json`, then old.reddit's results. One page: XTA does not page search.
     */
    suspend fun searchPosts(
        query: String,
        subreddit: String? = null,
        sort: RedditSearchSort = RedditSearchSort.RELEVANCE,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): Page<RedditPost> = budgetedRead {
        val name = subreddit?.let(::normaliseSubreddit)
        val params = buildMap {
            put("q", query)
            put("sort", sort.query)
            put("t", "all")
            put("raw_json", "1")
            put("type", "link")
            if (name != null) put("restrict_sr", "on")
        }
        val routes = SearchRoutes(
            path = if (name == null) "/search" else "/r/$name/search",
            params = params,
            fromJson = RedditJson::searchPosts,
            fromHtml = RedditOldSearch::posts,
            wwwUrl = wwwSearchUrl(query, "posts", name, sort.query),
            fromWww = RedditWwwSearch::posts,
        )
        Page(search(routes, session), null)
    }

    /** Communities matching [query]. */
    suspend fun searchSubreddits(query: String, session: RedditSession = RedditSession.ANONYMOUS): Page<RedditSubredditResult> = budgetedRead {
        val routes = SearchRoutes(
            path = "/subreddits/search",
            params = mapOf("q" to query, "raw_json" to "1"),
            fromJson = RedditJson::searchSubreddits,
            fromHtml = RedditOldSearch::subreddits,
            wwwUrl = wwwSearchUrl(query, "communities"),
            fromWww = RedditWwwSearch::communities,
        )
        Page(search(routes, session), null)
    }

    /** Accounts matching [query]. */
    suspend fun searchUsers(query: String, session: RedditSession = RedditSession.ANONYMOUS): Page<RedditUserResult> = budgetedRead {
        val routes = SearchRoutes(
            path = "/users/search",
            params = mapOf("q" to query, "raw_json" to "1"),
            fromJson = RedditJson::searchUsers,
            fromHtml = RedditOldSearch::users,
            wwwUrl = wwwSearchUrl(query, "people"),
            fromWww = RedditWwwSearch::people,
            htmlPath = "/search",
            htmlParams = mapOf("q" to query, "type" to "user"),
        )
        Page(search(routes, session), null)
    }

    /** Where one search is asked on each host, and how each answer is read. */
    private class SearchRoutes<T>(
        val path: String,
        val params: Map<String, String>,
        val fromJson: (J) -> List<T>,
        val fromHtml: (String) -> List<T>,
        val wwwUrl: HttpUrl,
        val fromWww: (String) -> List<T>,
        val htmlPath: String = path,
        val htmlParams: Map<String, String> = params - "raw_json",
    )

    /** www.reddit.com's search for [type] (`posts`, `communities`, `people`), across Reddit or within [subreddit]. */
    private fun wwwSearchUrl(query: String, type: String, subreddit: String? = null, sort: String? = null): HttpUrl {
        val base = if (subreddit == null) "$WWW_PIECES/search/" else "$WWW_PIECES/r/$subreddit/search/"
        return redditUrl(base, buildMap {
            put("q", query)
            put("type", type)
            if (sort != null) {
                put("sort", sort)
                put("t", "all")
            }
            if (subreddit != null) put("restrict_sr", "1")
        })
    }

    private suspend fun <T> search(routes: SearchRoutes<T>, session: RedditSession): List<T> {
        if (!session.anonymous) {
            val token = transport.token(session)
            // The public hosts still answer when the API is flaky.
            recovering { routes.fromJson(searchListingOf(transport.read(redditUrl("$OAUTH${routes.path}", routes.params), token))) }
                ?.let { return it }
        }
        return publicSearch(routes)
    }

    /** www's search, then the public `.json`, then old.reddit's page; cooled-down routes are skipped, and www's failure is the one reported. */
    private suspend fun <T> publicSearch(routes: SearchRoutes<T>): List<T> {
        val wwwFailure: Exception? = if (this.routes.isFresh(PublicRoute.WWW)) {
            orElse({ return wwwSearch(routes.wwwUrl, routes.fromWww) }) { failure ->
                notePublicFailure(PublicRoute.WWW, failure)
                failure
            }
        } else {
            this.routes.refusalOf(PublicRoute.WWW)
        }
        for ((base, route) in listOf(WWW to PublicRoute.WWW_JSON, OLD to PublicRoute.OLD_JSON)) {
            if (!this.routes.isFresh(route)) continue
            orElse({
                val url = redditUrl("$base${routes.path}.json", routes.params)
                val response = transport.read(url)
                if (response.code == 200) {
                    publicJsonRefusal(response, url)?.let {
                        notePublicFailure(route, it)
                        return@orElse null
                    }
                    routes.fromJson(searchListingOf(response))
                } else {
                    notePublicFailure(route, transport.failureOf(response, url))
                    null
                }
            }) { failure ->
                notePublicFailure(route, failure)
                null
            }?.let { return it }
        }
        // old.reddit's login page has no results on it either.
        if (this.routes.isFresh(PublicRoute.HTML)) {
            orElse({ scrape(redditUrl("$OLD${routes.htmlPath}", routes.htmlParams))?.let(routes.fromHtml).orEmpty() }) { failure ->
                notePublicFailure(PublicRoute.HTML, failure)
                null
            }?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        throw wwwFailure ?: this.routes.earliestRefusal() ?: unreadable("No public route served search")
    }

    private suspend fun <T> wwwSearch(url: HttpUrl, read: (String) -> List<T>): List<T> {
        val response = transport.read(url)
        if (response.code != 200) throw transport.failureOf(response, url)
        val kind = RedditWww.pageKind(response.body)
        if (kind != WwwPageKind.READ) throw wwwRefusal(kind, url)
        return wwwParse(response.body, read)
    }

    /**
     * A page of [user]'s posts, newest first (XTA's `fetchUserPosts`):
     * www.reddit.com's profile, and old.reddit's where that is still served.
     */
    suspend fun userPosts(user: String, after: String? = null, limit: Int = PAGE_SIZE): Page<RedditPost> = budgetedRead {
        val name = user.replace(userPrefix, "").trim().ifEmpty { throw notFound("Not a username: $user") }
        val wwwFailure: Exception? = if (routes.isFresh(PublicRoute.WWW)) {
            orElse({ return@budgetedRead userPostsFromWww(name, after) }) { failure ->
                notePublicFailure(PublicRoute.WWW, failure)
                failure
            }
        } else {
            routes.refusalOf(PublicRoute.WWW)
        }
        if (routes.isFresh(PublicRoute.HTML)) {
            orElse({ userPostsFromOldReddit(name, after, limit) }) { failure ->
                notePublicFailure(PublicRoute.HTML, failure)
                null
            }?.takeIf { it.items.isNotEmpty() }?.let { return@budgetedRead it }
        }
        throw wwwFailure ?: routes.refusalOf(PublicRoute.HTML) ?: routes.earliestRefusal() ?: unreadable("No public route served u/$name")
    }

    private suspend fun userPostsFromWww(name: String, after: String?): Page<RedditPost> {
        val url = redditUrl("$WWW_PIECES/profiles/profile_posts-more-posts/new/", wwwFeedQuery(name, null, after))
        val response = transport.read(url)
        if (response.code != 200) throw transport.failureOf(response, url)
        if (response.body.isBlank() && !after.isNullOrEmpty()) return Page(emptyList(), null)
        val page = wwwParse(response.body, RedditWww::listing)
        if (page.kind != WwwPageKind.READ) throw wwwRefusal(page.kind, url)
        return Page(page.posts, page.after)
    }

    /** The account's comments share the page, have no title, and are skipped by the listing reader, as wanted. */
    private suspend fun userPostsFromOldReddit(name: String, after: String?, limit: Int): Page<RedditPost> {
        val url = OLD.toHttpUrl().newBuilder().addPathSegment("user").addPathSegment(name).addPathSegment("submitted")
            .addQueryParameter("limit", "$limit")
            .apply { if (!after.isNullOrEmpty()) addQueryParameter("after", after) }
            .build()
        val body = scrape(url) ?: throw notFound("No such account: $name")
        return RedditOldListing.page(body).let { Page(it.posts, it.after) }
    }

    /**
     * A post's comments (XTA's `fetchComments`), with the post's own words and
     * pictures when its page has them. The API with an account, falling back
     * to the website when it refuses; www.reddit.com's comments piece without
     * one, then old.reddit's page. A thread whose top comments Reddit held
     * back ends with a stub whose [RedditComment.nextPage] [moreComments] loads.
     */
    suspend fun thread(
        permalink: String,
        sort: RedditCommentSort = RedditCommentSort.BEST,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): RedditThread = budgetedRead {
        if (session.anonymous) {
            threadWithoutAccount(permalink, sort)
        } else {
            orElse({ threadFromApi(permalink, sort, transport.token(session)) }) { threadWithoutAccount(permalink, sort) }
        }
    }

    /** old.reddit answers a reader it will not serve with its login page, which holds no comments: then www's failure is the one to report. */
    private suspend fun threadWithoutAccount(permalink: String, sort: RedditCommentSort): RedditThread {
        val wwwFailure: Exception? = if (routes.isFresh(PublicRoute.WWW)) {
            orElse({ return threadFromWww(permalink, sort) }) { www ->
                if (www is NetworkRequestException && www.code == 404) throw www
                notePublicFailure(PublicRoute.WWW, www)
                www
            }
        } else {
            routes.refusalOf(PublicRoute.WWW)
        }
        if (routes.isFresh(PublicRoute.HTML)) {
            orElse({ threadFromOldReddit(permalink, sort) }) { failure ->
                notePublicFailure(PublicRoute.HTML, failure)
                null
            }?.takeIf { it.comments.isNotEmpty() || it.selfText != null }?.let { return it }
        } else {
            recovering { threadFromPublicJson(permalink, sort) }
                ?.takeIf { it.comments.isNotEmpty() || it.selfText != null }?.let { return it }
        }
        throw wwwFailure ?: routes.refusalOf(PublicRoute.HTML) ?: routes.earliestRefusal() ?: unreadable("No comments: $permalink")
    }

    /** It names the post rather than the page and carries no post, so the post's words and media are what the listing had. */
    private suspend fun threadFromWww(permalink: String, sort: RedditCommentSort): RedditThread {
        val url = RedditLinks.wwwCommentsUrl(permalink, sort) ?: throw notFound("Not a post: $permalink")
        val response = transport.read(url)
        if (response.code != 200) throw transport.failureOf(response, url)
        val thread = wwwParse(response.body, RedditWwwComments::thread)
        if (thread.kind != WwwPageKind.READ) throw wwwRefusal(thread.kind, url)
        return RedditThread(thread.comments + listOfNotNull(moreStub(permalink, thread.next).takeIf { thread.moreAtRoot }))
    }

    /**
     * The next comments at a thread's top, for the stub [thread] or a former
     * call ended with: asked for as www.reddit.com's own page asks, by POST
     * with the cursor and the CSRF token the site set as a cookie. They end
     * with a stub of their own when Reddit holds back more still. Throws when
     * Reddit will not serve them; the post's page on Reddit is the way on then.
     */
    suspend fun moreComments(stub: RedditComment): List<RedditComment> = reading {
        val next = stub.nextPage
        val permalink = stub.permalink
        if (next == null || permalink == null) throw notFound("Reddit named no further comments")
        val url = "$WWW${next.path}".toHttpUrlOrNull() ?: throw notFound("Reddit named no further comments")
        val form = listOfNotNull("cursor" to next.cursor, transport.cookie("csrf_token")?.let { "csrf_token" to it }).toMap()
        val response = transport.submit(url, form)
        if (response.code != 200) throw transport.failureOf(response, url)
        val page = wwwParse(response.body, RedditWwwComments::more)
        if (page.comments.isEmpty()) throw wwwRefusal(page.kind, url)
        page.comments + listOfNotNull(moreStub(permalink, page.next).takeIf { page.moreAtRoot })
    }

    /** The row for comments held back at a thread's top: it loads them where Reddit said they are, or opens the post when it did not say. */
    private fun moreStub(permalink: String, next: RedditCommentsCursor?) =
        RedditComment(id = "more-$permalink-${next?.cursor.orEmpty()}", body = "", permalink = permalink, moreCount = -1, nextPage = next)

    private suspend fun threadFromApi(permalink: String, sort: RedditCommentSort, token: String): RedditThread {
        val url = redditUrl("$OAUTH${RedditLinks.commentsJsonPath(permalink)}", threadQuery(sort))
        return RedditJson.thread(transport.arrayOf(transport.read(url, token)), permalink)
    }

    /** One page is all a thread gets, so a deep one is asked for: truncation the exception rather than every big thread's end. */
    private fun threadQuery(sort: RedditCommentSort) = mapOf("raw_json" to "1", "limit" to "500", "sort" to sort.query.ifEmpty { null })

    private suspend fun threadFromOldReddit(permalink: String, sort: RedditCommentSort): RedditThread {
        val url = "$OLD${if (permalink.startsWith("/")) permalink else "/$permalink"}".toHttpUrlOrNull()?.newBuilder()?.query(null)
            ?.addQueryParameter("limit", "500")
            ?.apply { if (sort.query.isNotEmpty()) addQueryParameter("sort", sort.query) }
            ?.build() ?: throw notFound("Not a post: $permalink")
        val first = transport.read(url)
        val response = if (first.code == 200 && RedditOldListing.isOver18Gate(first.body)) transport.read(url, consent = OVER18) else first
        if (response.code == 404) throw notFound("No such post: $permalink")
        if (response.code != 200) throw transport.failureOf(response, url)
        if (RedditOldListing.isLoginPageHtml(response.body)) throw blocked("${url.host} answered with a login page")
        val media = RedditOldComments.postMedia(response.body)
        val scraped = RedditThread(
            comments = RedditOldComments.comments(response.body, permalink),
            selfText = RedditOldComments.selfText(response.body),
            postUrl = media.url,
            postImages = media.images,
        )
        // old.reddit sometimes serves a thread without its comment markup; the public JSON still carries the tree.
        return if (scraped.comments.isNotEmpty()) scraped else recovering { threadFromPublicJson(permalink, sort) } ?: scraped
    }

    private suspend fun threadFromPublicJson(permalink: String, sort: RedditCommentSort): RedditThread {
        var last: Exception? = null
        for ((base, route) in listOf(WWW to PublicRoute.WWW_JSON, OLD to PublicRoute.OLD_JSON)) {
            if (!routes.isFresh(route)) {
                last = last ?: routes.refusalOf(route)
                continue
            }
            val url = redditUrl("$base${RedditLinks.commentsJsonPath(permalink)}", threadQuery(sort))
            try {
                val response = transport.read(url)
                if (response.code == 200) {
                    publicJsonRefusal(response, url)?.let {
                        notePublicFailure(route, it)
                        last = it
                    } ?: return RedditJson.thread(transport.arrayOf(response), permalink)
                } else {
                    val failure = transport.failureOf(response, url)
                    notePublicFailure(route, failure)
                    last = failure
                }
            } catch (e: NetworkRequestException) {
                notePublicFailure(route, e)
                last = e
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: unreadable("No comments: $permalink")
    }

    /**
     * A post on its own (XTA's `fetchPost`), for one that arrived without its
     * words or pictures: from search, which lists none, or from a link, which
     * names only an id. The API's `by_id` with an account; the post's embed
     * card without one or when the API refuses. Null when neither has it, as
     * for an NSFW post whose card Reddit refuses. Never throws: this fills in
     * a post already open.
     */
    suspend fun post(permalink: String, session: RedditSession = RedditSession.ANONYMOUS): RedditPost? = budgetedRead {
        val fromApi = if (session.anonymous) null else recovering { postFromApi(permalink, transport.token(session)) }
        fromApi ?: postFromEmbed(permalink)
    }

    private suspend fun postFromApi(permalink: String, token: String): RedditPost? {
        val id = RedditLinks.postPageOf(permalink)?.post ?: return null
        return listingOf(transport.read(redditUrl("$OAUTH/by_id/t3_$id", RAW_JSON), token)).items.firstOrNull()
    }

    private suspend fun postFromEmbed(permalink: String): RedditPost? {
        val url = RedditLinks.wwwEmbedUrl(permalink) ?: return null
        return recovering {
            val response = transport.read(url)
            if (response.code != 200) null else wwwParse(response.body) { RedditWwwEmbed.post(it, permalink) }
        }
    }

    /**
     * The pictures of a gallery post, for a gallery a listing carried as a
     * link and a thumbnail: the API's `by_id` with an account, else the
     * post's www embed card, which still carries its gallery; the public
     * JSON, mostly shut down, only when neither had them. Non-empty results
     * are cached in a bounded LRU for [GALLERY_TTL_MILLIS], and concurrent
     * calls for the same post coalesce onto one in-flight fetch. Never
     * throws: a refusal costs that card its pictures, not the feed its posts.
     */
    suspend fun galleryImages(permalink: String, session: RedditSession = RedditSession.ANONYMOUS): List<String> {
        val key = galleryKey(permalink)
        val deferred = synchronized(galleryLock) {
            val cached = galleryCache[key]
            if (cached != null) {
                if (clock() - cached.cachedAt < GALLERY_TTL_MILLIS) return cached.images
                galleryCache.remove(key)
            }
            galleryInFlight[key] ?: galleryScope.async(start = CoroutineStart.LAZY) {
                try {
                    fetchGalleryImages(permalink, session).also { images ->
                        if (images.isNotEmpty()) rememberGallery(key, images)
                    }
                } finally {
                    val self = coroutineContext[Job]
                    synchronized(galleryLock) { if (galleryInFlight[key] === self) galleryInFlight.remove(key) }
                }
            }.also { galleryInFlight[key] = it }
        }
        deferred.start()
        return deferred.await()
    }

    private suspend fun fetchGalleryImages(permalink: String, session: RedditSession): List<String> = budgetedRead {
        val fromApi = if (session.anonymous) null else quietly { postFromApi(permalink, transport.token(session))?.galleryImages }
        fromApi?.takeIf { it.isNotEmpty() }
            ?: quietly { postFromEmbed(permalink)?.galleryImages }?.takeIf { it.isNotEmpty() }
            ?: quietly { galleryFromPublicJson(permalink) }.orEmpty()
    }

    private fun galleryKey(permalink: String): String =
        RedditLinks.postPageOf(permalink)?.post ?: RedditLinks.commentsJsonPath(permalink)

    private fun rememberGallery(key: String, images: List<String>) = synchronized(galleryLock) {
        val now = clock()
        galleryCache.values.removeAll { now - it.cachedAt >= GALLERY_TTL_MILLIS }
        galleryCache[key] = CachedGallery(images, now)
        while (galleryCache.size > GALLERY_CACHE_CAP) galleryCache.remove(galleryCache.keys.first())
    }

    private suspend fun galleryFromPublicJson(permalink: String): List<String> {
        if (!routes.isFresh(PublicRoute.WWW_JSON)) return emptyList()
        val url = redditUrl("$WWW${RedditLinks.commentsJsonPath(permalink)}", RAW_JSON)
        val response = transport.read(url)
        if (response.code != 200) {
            notePublicFailure(PublicRoute.WWW_JSON, transport.failureOf(response, url))
            return emptyList()
        }
        publicJsonRefusal(response, url)?.let {
            notePublicFailure(PublicRoute.WWW_JSON, it)
            return emptyList()
        }
        return RedditJson.thread(transport.arrayOf(response)).postImages
    }

    /** One page of old.reddit with the over-18 gate answered, or null when even the answered gate is all it shows. */
    private suspend fun scrape(url: HttpUrl): String? {
        val first = transport.read(url)
        val response = if (first.code == 200 && RedditOldListing.isOver18Gate(first.body)) transport.read(url, consent = OVER18) else first
        if (response.code != 200) throw transport.failureOf(response, url)
        if (RedditOldListing.isLoginPageHtml(response.body)) throw blocked("${url.host} answered with a login page")
        return response.body.takeUnless(RedditOldListing::isOver18Gate)
    }

    private fun listingOf(response: XResponse): Page<RedditPost> =
        RedditJson.listing(transport.objectOf(response)) ?: throw unreadable("Listing has no data", response.code)

    /**
     * A search's JSON answer when it is a listing (`data.children`, empty or
     * not). Reddit's `{"message", "error"}` or a reshaped answer in its place
     * is one that could not be used, so the next route is asked: read on, it
     * would be a search that found nothing.
     */
    private fun searchListingOf(response: XResponse): J =
        transport.objectOf(response).takeIf(RedditJson::isListing) ?: throw unreadable("Search answer has no listing", response.code)

    /** What a www.reddit.com page that was not the answer amounts to. */
    private fun wwwRefusal(kind: WwwPageKind, url: HttpUrl): NetworkRequestException = when (kind) {
        WwwPageKind.BLOCKED -> blocked("${url.host} blocked the request by network security")
        WwwPageKind.BROWSER_CHECK -> blocked("${url.host} answered with its browser check")
        else -> unreadable("${url.host} answered with a page this app cannot read")
    }

    /** [read] of a www.reddit.com page, cut to what a reader needs first, a couple at a time. */
    private suspend fun <T> wwwParse(body: String, read: (String) -> T): T = parses.withPermit { read(RedditWww.strip(body)) }

    /** Runs a read off the caller's thread: the pages are parsed where it runs. */
    private suspend fun <T> reading(block: suspend () -> T): T = withContext(Dispatchers.Default) { block() }

    /** [reading] with one budget for the whole walk: a Reddit that stalls on every host fails in seconds, not minutes. */
    private suspend fun <T> budgetedRead(block: suspend () -> T): T = reading { budgeted(block) }

    private suspend fun <T> budgeted(block: suspend () -> T): T = withinBudget(readBudgetMillis, block)

    companion object {
        /**
         * How many posts a listing page asks for: one number for every
         * surface, since a page fetched for one is handed to the next. Reddit
         * allows 100 per listing call, getting twice as many posts per request.
         */
        const val PAGE_SIZE = 100

        /**
         * How long a reader waits for one listing, thread or search before
         * it is a failure with a retry, whichever and however many hosts it
         * tried: a little more than one request's twenty seconds, so the
         * route most likely to answer gets its full wait.
         */
        const val READ_BUDGET_MILLIS = 25_000L

        /** The plugin's version, as `plugin.json` gives it (RedditUserAgentTest holds them together). */
        const val PLUGIN_VERSION = "1.0.0"

        /**
         * For the API and its token endpoint, in the shape Reddit's API rules
         * ask for, `<platform>:<app id>:<version> (by /u/<name>)`. The app has
         * no Reddit account of its own to name, so the parentheses name its
         * maker as the other plugins' agents do, rather than a made-up user.
         */
        val API_USER_AGENT = "${platform()}:com.aimdi.xtanative.reddit:$PLUGIN_VERSION (by Aimdi; read-only XTA reader)"

        /**
         * For the website, which turns away anything announcing itself as a
         * bot: XTA's shipped `reddit.web_user_agent`, a current stable desktop
         * Chrome in its reduced form (Chrome 157, November 2026). A browser
         * years out of date is itself a tell; keep it and `repairs.json` in step.
         */
        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/157.0.0.0 Safari/537.36"

        /** The website's agent as `repairs.json` may replace it; give [RepairSlot.valueIn]'s answer as `webUserAgent`. */
        val WEB_USER_AGENT_SLOT = RepairSlot("reddit.web_user_agent", WEB_USER_AGENT, RepairKind.HEADER)

        /** Every Reddit value `repairs.json` may replace. */
        val REPAIR_SLOTS = listOf(WEB_USER_AGENT_SLOT)

        /** Reddit's documented value for "do not associate this with a device". */
        const val DEVICE_ID = "DO_NOT_TRACK_THIS_DEVICE"

        /** How many posts' gallery image lists are kept in memory, least recently used evicted first. */
        const val GALLERY_CACHE_CAP = 256

        /** How long a post's gallery images stay cached: galleries on a post rarely change. */
        const val GALLERY_TTL_MILLIS = 30 * 60_000L

        private val RAW_JSON = mapOf("raw_json" to "1")
        private val OVER18 = mapOf("over18" to "1")
        private const val STYLES = "styles.redditmedia.com"
        private val userPrefix = Regex("^/?u(?:ser)?/", RegexOption.IGNORE_CASE)

        /** Which system the plugin runs on, as Reddit's agent rules name it first. */
        private fun platform(): String {
            val vm = "${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.vendor")}"
            return if ("dalvik" in vm.lowercase() || "android" in vm.lowercase()) "android" else "linux"
        }
    }
}

/** What one route made of a listing request. */
internal sealed interface RouteAttempt {
    data class Hit(val page: Page<RedditPost>) : RouteAttempt

    /** Nothing, from a route that may say so of a community another route can read: kept in case no other route answers. */
    data class Empty(val page: Page<RedditPost>) : RouteAttempt

    /** An answer no other route will contradict. */
    data class Verdict(val failure: NetworkRequestException) : RouteAttempt

    /** A failure worth trying the next route after. */
    data class Miss(val failure: Exception) : RouteAttempt
}

/**
 * The ways to a listing that need no credential, in the order they are tried
 * before anything is known: www.reddit.com leads because it is what Reddit
 * still serves; old.reddit's HTML and the `.json` pages follow, since neither
 * 2026 shutdown has been total.
 */
internal enum class PublicRoute { WWW, HTML, WWW_JSON, OLD_JSON }

/**
 * Which account-free route answered last and which refused recently. Memory
 * only: which host Reddit serves today is worth nothing tomorrow.
 */
internal class PublicRoutes(private val clock: () -> Long) {
    private data class Cooldown(val until: Long, val failure: NetworkRequestException?)

    @Volatile private var lastGood: PublicRoute? = null
    private val refused = ConcurrentHashMap<PublicRoute, Cooldown>()

    /**
     * The fresh routes to try, most likely first. Routes actively in cooldown
     * after a refusal are skipped rather than retried while another route
     * misses; when every route is cooling down, this list is empty and
     * [earliestRefusal] carries the refusal that ends soonest.
     */
    fun inOrder(): List<PublicRoute> {
        val now = clock()
        val good = lastGood
        val ordered = listOfNotNull(good) + PublicRoute.entries.filter { it != good }
        return ordered.filter { (refused[it]?.until ?: 0L) <= now }
    }

    /** Whether [route] is not currently cooling down from a refusal. */
    fun isFresh(route: PublicRoute): Boolean = (refused[route]?.until ?: 0L) <= clock()

    /** The recorded refusal for [route] with its cooldown deadline as `retryAt`, or null if fresh. */
    fun refusalOf(route: PublicRoute): NetworkRequestException? {
        val cooldown = refused[route] ?: return null
        if (cooldown.until <= clock()) return null
        val retryAt = Instant.ofEpochMilli(cooldown.until)
        val recorded = cooldown.failure
        return if (recorded != null) {
            NetworkRequestException(recorded.network, recorded.code, recorded.message ?: "HTTP ${recorded.code}", retryAt = retryAt)
        } else {
            refused(429, "HTTP 429 from $route", retryAt = retryAt)
        }
    }

    /** The earliest-expiring refusal among cooled-down routes, with its cooldown deadline as `retryAt`. */
    fun earliestRefusal(): NetworkRequestException? {
        val earliest = PublicRoute.entries.mapNotNull { refused[it] }.minByOrNull { it.until } ?: return null
        val retryAt = Instant.ofEpochMilli(earliest.until)
        val recorded = earliest.failure
        return if (recorded != null) {
            NetworkRequestException(recorded.network, recorded.code, recorded.message ?: "HTTP ${recorded.code}", retryAt = retryAt)
        } else {
            refused(429, "HTTP 429 from all public routes", retryAt = retryAt)
        }
    }

    /** Parks [route] for [forMillis] (Reddit's Retry-After when it sent one), remembering [failure]. */
    fun refuse(route: PublicRoute, forMillis: Long = COOLDOWN_MILLIS, failure: NetworkRequestException? = null) {
        refused[route] = Cooldown(clock() + forMillis, failure)
    }

    fun remember(route: PublicRoute) {
        lastGood = route
        refused.remove(route)
    }

    companion object {
        /** Long enough that a refresh does not find the same refusal once per community, short enough that a passing throttle is forgotten. */
        const val COOLDOWN_MILLIS = 5 * 60 * 1000L

        /** The bounds on a wait Reddit names: a Retry-After of zero is no reason to ask again at once, nor one of a day to give up on a route. */
        const val MIN_COOLDOWN_MILLIS = 10 * 1000L
        const val MAX_COOLDOWN_MILLIS = 30 * 60 * 1000L
    }
}

/** [block]'s answer, or what [fallback] makes of the read failure it ended in. Anything else, cancellation included, goes on up. */
internal inline fun <T> orElse(block: () -> T, fallback: (Exception) -> T): T = try {
    block()
} catch (e: NetworkRequestException) {
    fallback(e)
} catch (e: IOException) {
    fallback(e)
}

/** [block]'s answer, or null when it ended in a read failure. */
internal inline fun <T> recovering(block: () -> T?): T? = orElse(block) { null }

/** [block]'s answer, or null when it failed in any way but being cancelled. */
internal inline fun <T> quietly(block: () -> T?): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
