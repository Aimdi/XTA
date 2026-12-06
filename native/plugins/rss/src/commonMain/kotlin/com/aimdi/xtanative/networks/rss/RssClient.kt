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
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Public RSS and Atom feeds, read as XTA's RSS plugin reads them: no login,
 * nothing written anywhere. A feed answers with one page: its items.
 */
class RssClient(private val http: XHttp) {
    /**
     * The channel at [feedUrl], with its items. An answer that is no feed and
     * reads as nothing (a web page, a portal's sign-in, a moved feed's site) is
     * a [NetworkRequestException] of 200, an answer that could not be used: not
     * a feed with nothing new in it.
     */
    suspend fun channel(feedUrl: String): RssChannel {
        val body = read(address(feedUrl))
        val channel = parsed(body, feedUrl)
        if (Rss.unreadable(body, channel)) throw NetworkRequestException(Rss.NETWORK, 200, "$feedUrl answered with no feed")
        return channel
    }

    /**
     * [feed]'s items, named after the feed as followed: an item without a
     * picture shows the feed's icon. One page: a feed has no next.
     */
    suspend fun items(feed: RssFeed): Page<RssItem> {
        val items = channel(feed.feedUrl).items.map {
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
    suspend fun timeline(feeds: List<RssFeed>, budgetMillis: Long = Rotation.SOURCE_MILLIS): RssTimeline = withContext(XRequestBudget(budgetMillis)) {
        val reading = Semaphore(AT_ONCE)
        val each = Rotation.memberBudgetMillis(feeds.size, AT_ONCE)
        val read = coroutineScope {
            feeds.map { feed -> async { reading.withPermit { attempt { withRequestBudget(each, feed.feedUrl) { items(feed).items } } } } }.awaitAll()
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
        const val ACCEPT = "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html;q=0.8, */*;q=0.5"

        private val HEADERS = mapOf("User-Agent" to USER_AGENT, "Accept" to ACCEPT)
    }
}
