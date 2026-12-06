package com.aimdi.xtanative.services.links

import com.aimdi.xtanative.core.mutants.Survival
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.services.FakeHttp
import com.aimdi.xtanative.services.article.ArticleEntity
import com.aimdi.xtanative.services.response
import com.aimdi.xtanative.services.util.WebLink
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

/**
 * Every shape of address the reader can paste, share or tap, and a post can
 * carry, run through every link rule of :services: X's, the other
 * networks', the share sheet's, the router's and the browser screen's. Each
 * rule answers (a route, a link, or null) and never throws or runs on; and
 * a link that runs code or reads the device (`javascript:`, `file:`,
 * `intent:` and the like) is never routed into the app, wherever its host
 * points.
 */
class LinkShapesTest {
    private val schemes = listOf(
        "https://", "http://", "HTTPS://", "hTTp://", "", "//", "https:", "https:/", "https:///", " https://", "https://\t",
        "javascript:", "JavaScript:", "javascript://", "JAVASCRIPT://", "file:", "file://", "file:///", "FILE://", "intent://", "intent:",
        "data:", "data:text/html,", "about:", "blob:", "content://", "mailto:", "ftp://", "ws://", "tel:", "chrome://", "pixiv://",
        "market://", "vbscript:", "android-app://", "x-javascript:", "java\tscript://", " javascript://", "\u0001javascript://",
    )

    private val hosts = listOf(
        "x.com", "X.COM", "Twitter.com", "mobile.twitter.com", "www.x.com", "t.co", "fxtwitter.com", "d.fixupx.com", "pscp.tv",
        "bsky.app", "www.threads.net", "threads.com", "instagram.com", "www.tiktok.com", "vm.tiktok.com", "reddit.com", "old.reddit.com",
        "redd.it", "i.redd.it", "news.ycombinator.com", "www.pixiv.net", "i.pximg.net", "pixiv.me", "mastodon.social", "example.com",
        "x.com.", "xn--n3h.com", "☃.com", "例え.テスト", "ｘ.com", "x.com.evil.example", "127.0.0.1", "[::1]",
        "[2001:db8::1]", "[::1", "::1", "x.com:443", "x.com:0", "x.com:65536", "x.com:99999999999", "x.com:-1", "x.com:", "x.com:abc",
        "user:pass@x.com", "user@x.com:99999999999", "@x.com", "x.com@evil.example", "evil.example\\@x.com", "x.com%2F@evil.example",
        "x_com", "x_com:1", "-x.com", "x..com", "%78.com", "",
    )

    private val paths = listOf(
        "", "/", "//", "/jack", "/jack/", "/Jack/with_replies", "/jack/media", "/jack/status/1", "/jack/status/1/photo/1",
        "/jack/status/1/photo/99999999999", "/jack/status/1/photo/", "/jack/status/1.jpg", "/jack/status/1.mp4", "/jack/status/abc",
        "/jack/status/", "/i/lists/1", "/i/lists/", "/i/communities/1", "/i/communities/1/about", "/i/communities/x/about",
        "/i/spaces/1room", "/i/space/1", "/i/spaces/", "/i/broadcasts/1v", "/i/broadcast/", "/i/broadcasts/1v...", "/i/broadcasts/1v…",
        "/i/grok/share/abc", "/i/grok/share/", "/i/article/1", "/i/article/", "/i/topics/tweet/1", "/search", "/hashtag/%E2%9C%93",
        "/hashtag/", "/hashtag/%20", "/%", "/%zz", "/%E2%82", "/%00", "/%2F", "/a%2Fb", "/+", "/%2B", "/..", "/../../etc/passwd", "/./a",
        "/a//b///c", "/@zuck", "/@zuck/post/Dabc", "/@", "/@/", "/t/", "/t/Dabc", "/profile/did:plc:abc/post/3k", "/profile/",
        "/r/kotlin/comments/abc123/title_here", "/r/", "/R/x", "/u/someone", "/user/", "/item", "/user", "/w/1v", "/w/",
        "/users/a/statuses/1", "/users/", "/@a/1", "/@a/99999999999999999999", "/en/artworks/1", "/p/hello", "/watch",
        "/ünïcödé/路径", "/‮evil", "/😀", "/jack,", "/i/spaces/1room).", "/jack%E2%80%A6",
    )

    /** Paths far longer than any address, tried on a few hosts rather than all. */
    private val longPaths = listOf(
        "/" + "a".repeat(100_000), "/" + "a/".repeat(50_000), "/" + "%".repeat(50_000), "/i/spaces/1" + ",".repeat(100_000) + "a",
        "/jack" + ").,".repeat(50_000) + "x", "/i/broadcasts/" + ",".repeat(100_000), "/" + "😀".repeat(50_000),
        "/hashtag/" + "%E2%9C%93".repeat(20_000), "/search?" + "q=a&".repeat(50_000), "/jack?" + "utm_a=%ZZ&".repeat(20_000),
    )

    private val queries = listOf(
        "", "?", "?q", "?q=", "?=", "?&&&", "?q=%", "?q=%E2", "?q=a+b", "?q=%23tag&f=live", "?f=", "?id=1", "?id=", "?id=99999999999999999999",
        "?id=-1", "?v=x", "?utm_source=x&keep=1", "?s=20&t=abc", "?fbclid=1", "?" + "a=1&".repeat(200), "#", "#frag", "#%", "?#",
        "?q=a#b", "?q=😀", "?%=%", "?a=%ZZ&utm_x=%ZZ",
    )

    /**
     * The shapes: every scheme with every host on a profile path, every host
     * with every path, X's host with every path and query, the long paths on
     * a few hosts, and text that is hardly an address at all.
     */
    private val urls: List<String> = (
        schemes.flatMap { scheme -> hosts.map { host -> "$scheme$host/jack" } } +
            schemes.flatMap { scheme -> listOf("x.com/i/spaces/1room", "pscp.tv/w/1v", "bsky.app/profile/a/post/b", "www.pixiv.net/artworks/1").map { "$scheme$it" } } +
            hosts.flatMap { host -> paths.map { path -> "https://$host$path" } } +
            paths.flatMap { path -> queries.map { query -> "https://x.com$path$query" } } +
            queries.flatMap { query -> listOf(query, "https://news.ycombinator.com/item$query", "https://bsky.app$query") } +
            listOf("https://x.com", "https://pscp.tv", "https://bsky.app", "javascript://x.com", "").flatMap { base -> longPaths.map { "$base$it" } } +
            listOf(
                "", " ", "\u0000", "\n", "x.com", "x.com/jack", "www.x.com/jack/status/1", "jack", "@jack", "#tag", "?", "#", "..", "/", "//",
                "https://", "http://", "https://x.com", "javascript:alert(1)", "javascript:void(0)", "javascript://x.com/%0aalert(1)",
                "file:///etc/passwd", "file://x.com/jack", "intent://x.com/jack#Intent;scheme=https;package=com.evil;end",
                "data:text/html,<script>alert(1)</script>", "pixiv://illusts/1", "pixiv://", "a".repeat(200_000),
                "https://" + "a".repeat(100_000) + ".com/", "😀", "‮https://x.com/jack", "https://x.com/jack\u0000",
                "https://x .com/jack", "https://x.com/ja ck", "https://x.com/jack\nhttps://bsky.app/profile/a",
                "Look https://x.com/a/status/1 and https://example.com.", "https://x.com/i/spaces/1room" + ")".repeat(100_000),
                "x.com/i/broadcasts/" + ",".repeat(100_000) + "a", "https://x.com/" + ".,!?".repeat(50_000) + "a",
                "java\nscript:alert(1)", "javascript\u0000://x.com/jack", "\ud800https://x.com/jack", "https://x.com/\udc00",
                "Look at https://x.com/jack" + ")".repeat(100_000) + " and " + "https://".repeat(30_000),
            )
        ).distinct()

    /** A link that may open in the app: on the web, an address without a scheme, or Pixiv's own app link. */
    private fun mayEnterApp(url: String): Boolean = WebLink.schemeOf(url) in setOf("", "http", "https", "pixiv")

    private val routers = listOf(false, true).flatMap { desktop ->
        listOf(
            LinkRouter(NetworkLinks(NetworkLinks.mastodonHosts(NetworkLinks.MASTODON_DEFAULT_INSTANCES), { true }, { true }), { true }, { true }, desktop),
            LinkRouter(NetworkLinks(setOf("x.com", "example.com")), { true }, desktop = desktop),
        )
    }

    private val settings = listOf(LinkSettings(), LinkSettings(true, "b", true), LinkSettings(false, "", false))

    private val post = XPost(id = "1", author = XUser(id = "2", screenName = "jack", name = "Jack"), createdAt = null, text = "")

    /** Every link rule of :services, asked about [url]. */
    private fun everyRule(url: String) {
        XLinks.parse(url)
        XLinks.searchQuery(url)
        XLinks.searchFilter(url)
        XLinks.articleId(url)
        XLinks.firstArticleLink(listOf(null, url))
        XLinks.grokShareId(url)
        XLinks.broadcastId(url)
        XLinks.spaceId(url)
        XLinks.broadcastIdInText("see $url now")
        XLinks.spaceIdInText(url)
        XLinks.isLiveWatchUrl(url)
        XLinks.needsNamedBrowser(url)
        XLinks.leftOutOfText(url)
        XLinks.clean(url)
        XLinks.prepare(url, null)
        XLinks.profileScreenName(url)
        XLinks.listId(url)
        XLinks.waybackUrl(url, url)
        XLinks.shareUrl(post.copy(id = url, author = post.author.copy(screenName = url)), url)
        LinkPostContext.of(post, url)
        NetworkLinks(NetworkLinks.mastodonHosts(listOf(url, "https://mastodon.social"))).parse(url)
        listOf(NetworkLinks::bluesky, NetworkLinks::threads, NetworkLinks::instagram, NetworkLinks::tiktok, NetworkLinks::reddit, NetworkLinks::hackerNews)
            .forEach { it(url) }
        PixivHosts.family(url)
        SharedLinks.urls(url)
        SharedLinks.appLink(url)
        SharedLinks.appLink(url, pixiv = true)
        SharedLinks.target(url)
        SharedLinks.target(url, pixiv = true)
        SharedLinks.pixivId(url)
        SharedLinks.readsAsXLink(url)
        routers.forEach { it.route(url) }
        LinkOpening.isBrowsable(url)
        LinkOpening.onClaimedHost(url)
        settings.forEach { setting ->
            LinkOpening.prepare(url, setting)
            LinkOpening.postLink(url, setting)
            LinkOpening.outside(url, setting, reopensApp = true)
            LinkOpening.outside(url, setting, desktop = true)
            LinkOpening.leaveBrowserScreen(url, setting)
        }
        linkNavigation(url)
        LinkBrowserState(url).let { state ->
            state.secure
            state.domain
            state.started(url).finished(url).progressed(Int.MIN_VALUE).progressed(Int.MAX_VALUE).stopped()
        }
        LinkPreviews.domain(url)
        LinkPreviews.title(url, url)
        LinkPreviews.layoutFor(url, hasImage = true, kind = url)
        LinkPreview(url, imageUrl = url, kind = url).let { it.layout; it.domain; it.shownTitle }
        ArticleEntity.Link(url).openUrl
    }

    /** What must hold for a link that runs code or reads the device: nothing in the app takes it. */
    private fun staysOut(url: String) {
        routers.forEach { assertNull(it.route(url), "routed into the app") }
        assertNull(SharedLinks.appLink(url, pixiv = true), "taken from a share as the app's link")
        assertFalse(SharedLinks.readsAsXLink(url), "read as an X link")
        assertFalse(SharedLinks.target(url, pixiv = true) is SharedTarget.AppLink, "shared into the app")
        assertFalse(LinkOpening.isBrowsable(url), "shown in the app's browser")
        assertNotEquals(LinkNavigation.ASK_APP, linkNavigation(url), "asked of the app's screens")
        assertNull(XLinks.articleId(url), "read as an article")
        assertFalse(XLinks.isLiveWatchUrl(url), "read as a broadcast or a Space")
    }

    @Test
    fun everyRuleAnswersEveryShapeOfAddress() {
        val survival = Survival("link shapes")
        urls.forEach { url ->
            survival.case(url) {
                everyRule(url)
                if (!mayEnterApp(url)) staysOut(url)
            }
        }
        survival.check()
    }

    @Test
    fun aShortLinkLeadingAnywhereIsFollowedOrRefused() {
        val survival = Survival("short links")
        urls.forEach { target ->
            survival.case("t.co to $target") {
                runBlocking {
                    val http = FakeHttp { response(301, headers = mapOf("location" to target)) }
                    XLinks.resolve("https://t.co/abc", http)
                    SharedLinks.resolve("https://t.co/abc", http)
                    SharedLinks.resolve("https://t.co/abc", http, pixiv = true)
                    LinkPreviewReader(FakeHttp { response(200, "<title>$target</title>", mapOf("content-type" to target)) }).read(target)
                }
            }
        }
        survival.check()
    }
}
