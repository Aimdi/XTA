package com.aimdi.xtanative.networks.rss

import com.aimdi.xtanative.core.feed.Rotation
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XRequestBudget
import com.aimdi.xtanative.core.x.http.withRequestBudget
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.RssChannel
import com.aimdi.xtanative.networks.RssItem
import com.aimdi.xtanative.networks.RssParser
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Public RSS and Atom feeds, read as XTA's RSS plugin reads them: no login,
 * nothing written anywhere. A feed answers with one page: its items.
 */
class RssClient(
    private val http: XHttp,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ttlMillis: Long = TTL_MILLIS,
) {
    private data class CachedChannel(
        val channel: RssChannel,
        val fetchedAt: Long,
        val etag: String?,
        val lastModified: String?,
    )

    private sealed interface Outcome {
        class Loaded(val channel: RssChannel) : Outcome
        class Failed(val error: Exception) : Outcome
        data object Cancelled : Outcome
    }

    private val cache = LinkedHashMap<String, CachedChannel>(16, 0.75f, true)
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Outcome>>()
    private val asks = ConcurrentHashMap<String, Int>()

    /**
     * The channel at [feedUrl], with its items. Reused within [ttlMillis]
     * unless [force] is true; concurrent reads for the same feed coalesce into
     * one HTTP call. When a cached copy has an `ETag` or `Last-Modified`,
     * conditional headers are sent (even when [force] is true) and `304 Not
     * Modified` reuses the cached parsed channel.
     *
     * An answer that is no feed and reads as nothing (a web page, a portal's
     * sign-in, a moved feed's site) is a [NetworkRequestException] of 200, an
     * answer that could not be used: not a feed with nothing new in it.
     */
    suspend fun channel(feedUrl: String, force: Boolean = false): RssChannel {
        val url = address(feedUrl)
        val key = url.toString()
        while (true) {
            if (!force) {
                cached(key)?.takeIf { clock() - it.fetchedAt < ttlMillis }?.let { return it.channel }
                val existing = inFlight[key]
                if (existing != null) {
                    when (val outcome = existing.await()) {
                        is Outcome.Loaded -> return outcome.channel
                        is Outcome.Failed -> throw outcome.error
                        Outcome.Cancelled -> {
                            coroutineContext.ensureActive()
                            continue
                        }
                    }
                }
            }
            val mine = CompletableDeferred<Outcome>()
            if (force) {
                inFlight[key] = mine
            } else if (inFlight.putIfAbsent(key, mine) != null) {
                continue
            }
            val ask = asks.merge(key, 1) { old, one -> old + one }
            return try {
                val prior = cached(key)
                val headers = conditionalHeaders(prior)
                val response = http.get(url, headers, followRedirects = true)
                val channel = if (response.code == 304 && prior != null) {
                    val refreshed = prior.copy(
                        fetchedAt = clock(),
                        etag = response.header("etag")?.trim()?.ifEmpty { null } ?: prior.etag,
                        lastModified = response.header("last-modified")?.trim()?.ifEmpty { null } ?: prior.lastModified,
                    )
                    if (asks[key] == ask) remember(key, refreshed)
                    prior.channel
                } else {
                    if (!response.isSuccessful) throw NetworkRequestException(Rss.NETWORK, response.code, "HTTP ${response.code}")
                    val parsedChannel = parsed(response.body, feedUrl)
                    if (Rss.unreadable(response.body, parsedChannel)) {
                        throw NetworkRequestException(Rss.NETWORK, 200, "$feedUrl answered with no feed")
                    }
                    val entry = CachedChannel(
                        channel = parsedChannel,
                        fetchedAt = clock(),
                        etag = response.header("etag")?.trim()?.ifEmpty { null },
                        lastModified = response.header("last-modified")?.trim()?.ifEmpty { null },
                    )
                    if (asks[key] == ask) remember(key, entry)
                    parsedChannel
                }
                inFlight.remove(key, mine)
                mine.complete(Outcome.Loaded(channel))
                channel
            } catch (cancelled: CancellationException) {
                inFlight.remove(key, mine)
                mine.complete(Outcome.Cancelled)
                throw cancelled
            } catch (failure: Exception) {
                inFlight.remove(key, mine)
                mine.complete(Outcome.Failed(failure))
                throw failure
            } finally {
                inFlight.remove(key, mine)
                if (!mine.isCompleted) mine.complete(Outcome.Cancelled)
            }
        }
    }

    /**
     * [feed]'s items, named after the feed as followed: an item without a
     * picture shows the feed's icon. One page: a feed has no next.
     */
    suspend fun items(feed: RssFeed, force: Boolean = false): Page<RssItem> {
        val items = channel(feed.feedUrl, force = force).items.map {
            it.copy(imageUrl = it.imageUrl ?: feed.iconUrl, feedId = feed.id, feedTitle = feed.name)
        }
        return Page(items, next = null)
    }

    /**
     * A pasted site or feed address as a feed to follow, named after its
     * channel (else its host). The feed is read once, while it is found.
     */
    suspend fun lookup(input: String): RssFeed {
        val (feedUrl, body) = resolve(input)
        val channel = parsed(body, feedUrl)
        return RssFeed(
            id = RssParser.feedId(feedUrl),
            feedUrl = feedUrl,
            name = channel.title ?: feedUrl.toHttpUrlOrNull()?.host ?: feedUrl,
            siteUrl = channel.link,
            iconUrl = channel.imageUrl,
            description = channel.description,
        )
    }

    /**
     * Where the feed of [input] is: the address itself when it answers with a
     * feed; else the first feed its page names in `<link rel="alternate">`;
     * else the first of the usual paths (`/feed`, `/rss`, `/atom.xml`…) that
     * answers with one, which are tried too when a site's page is refused (a
     * bot wall, a moved home page) though not a feed's own address. When none
     * answers, the page's refusal, else [RssException].
     */
    suspend fun resolveFeedUrl(input: String): String = resolve(input).first

    /**
     * Every followed feed's items as one list, newest first. Feeds are read
     * side by side, [AT_ONCE] at a time; one that cannot be read is counted, not thrown, so it does
     * not empty the rest. The whole read shares one budget ([Rotation.SOURCE_MILLIS]
     * unless [budgetMillis] says otherwise), and each feed gets its share of it
     * ([Rotation.memberBudgetMillis]): a stalled feed is counted as failed rather
     * than hold the timeline up, and feeds still waiting when the budget is
     * spent fail at once without being asked. Why the first feed failed comes
     * with it, for a timeline no feed answered to say.
     */
    suspend fun timeline(feeds: List<RssFeed>, budgetMillis: Long = Rotation.SOURCE_MILLIS, force: Boolean = false): RssTimeline = withContext(XRequestBudget(budgetMillis)) {
        val reading = Semaphore(AT_ONCE)
        val each = Rotation.memberBudgetMillis(feeds.size, AT_ONCE)
        val read = coroutineScope {
            feeds.map { feed -> async { reading.withPermit { attempt { withRequestBudget(each, feed.feedUrl) { items(feed, force = force).items } } } } }.awaitAll()
        }
        val failed = feeds.zip(read).filter { (_, items) -> items.isFailure }.mapTo(LinkedHashSet()) { (feed, _) -> feed.id }
        RssTimeline(
            Rss.merge(emptyList(), read.mapNotNull { it.getOrNull() }.flatten()),
            failed = read.count { it.isFailure },
            failedIds = failed,
            problem = read.firstNotNullOfOrNull { it.exceptionOrNull() },
        )
    }

    private suspend fun resolve(input: String): Pair<String, String> {
        val trimmed = input.trim()
        val start = (if ("://" in trimmed) trimmed else "https://$trimmed").toHttpUrlOrNull()
            ?: throw RssException(RssException.Reason.NOT_A_URL, "Not a web address: $input")
        val body = try {
            read(start)
        } catch (refused: NetworkRequestException) {
            if (Rss.looksLikeFeedUrl(start.toString())) throw refused
            return firstFeed(RssParser.commonFeedPaths(start)) ?: throw refused
        }
        if (RssParser.looksLikeFeed(body)) return start.toString() to body
        return firstFeed(RssParser.discoverFeedUrls(body, start) + RssParser.commonFeedPaths(start))
            ?: throw RssException(RssException.Reason.NO_FEED, "No RSS or Atom feed at $input")
    }

    /** The first of [candidates] that answers with a feed, with its document. */
    private suspend fun firstFeed(candidates: List<String>): Pair<String, String>? =
        candidates.distinct().firstNotNullOfOrNull { candidate -> feedAt(candidate)?.let { candidate to it } }

    /** The feed document at [url], or null when it cannot be read or is not a feed. */
    private suspend fun feedAt(url: String): String? =
        orNull { read(address(url)) }?.takeIf(RssParser::looksLikeFeed)

    private suspend fun read(url: HttpUrl): String {
        val response = http.get(url, HEADERS, followRedirects = true)
        if (!response.isSuccessful) throw NetworkRequestException(Rss.NETWORK, response.code, "HTTP ${response.code}")
        return response.body
    }

    private fun cached(key: String): CachedChannel? = synchronized(cache) { cache[key] }

    private fun remember(key: String, entry: CachedChannel) = synchronized(cache) {
        cache[key] = entry
        while (cache.size > MAX_CACHED_FEEDS) cache.remove(cache.keys.first())
    }

    private fun conditionalHeaders(prior: CachedChannel?): Map<String, String> {
        if (prior == null || (prior.etag == null && prior.lastModified == null)) return HEADERS
        return buildMap(HEADERS.size + 2) {
            putAll(HEADERS)
            prior.etag?.let { put("If-None-Match", it) }
            prior.lastModified?.let { put("If-Modified-Since", it) }
        }
    }

    private fun address(url: String): HttpUrl =
        url.trim().toHttpUrlOrNull() ?: throw RssException(RssException.Reason.NOT_A_URL, "Not a web address: $url")

    /** Feeds can be long: they are parsed away from the caller's thread, which may be the UI's. */
    private suspend fun parsed(body: String, feedUrl: String): RssChannel =
        withContext(Dispatchers.Default) { RssParser.parse(body, feedUrl) }

    private suspend fun <T> attempt(read: suspend () -> T): Result<T> = try {
        Result.success(read())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private suspend fun <T> orNull(read: suspend () -> T): T? = try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        const val USER_AGENT = "XTA RSS plugin"

        /** How many feeds are read at once: a long list is not asked for all together. */
        const val AT_ONCE = 6
        const val TTL_MILLIS = 5 * 60_000L
        const val MAX_CACHED_FEEDS = 128
        const val ACCEPT = "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html;q=0.8, */*;q=0.5"

        private val HEADERS = mapOf("User-Agent" to USER_AGENT, "Accept" to ACCEPT)
    }
}
