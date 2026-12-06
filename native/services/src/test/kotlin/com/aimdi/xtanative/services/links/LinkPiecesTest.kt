package com.aimdi.xtanative.services.links

import com.aimdi.xtanative.services.article.articleLinkUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinkPiecesTest {
    @Test
    fun aSearchLinksTabIsItsFOnXsSearchPageAlone() {
        assertEquals("live", XLinks.searchFilter("https://x.com/search?q=cats&f=live"))
        assertEquals("user", XLinks.searchFilter("  https://twitter.com/search?f=%20user%20&q=a  "), "trimmed, on any X host")
        assertNull(XLinks.searchFilter("https://x.com/search?q=cats"), "no tab named")
        assertNull(XLinks.searchFilter("https://x.com/search?q=cats&f="), "an empty tab is none")
        assertNull(XLinks.searchFilter("https://x.com/hashtag/cats?f=live"), "a hashtag page has no such tab")
        assertNull(XLinks.searchFilter("https://x.com/someone?f=live"))
        assertNull(XLinks.searchFilter("https://example.com/search?q=cats&f=live"), "not X")
        assertNull(XLinks.searchFilter(""))
        assertNull(XLinks.searchFilter(null))
    }

    @Test
    fun aShareOfOnlyDigitsIsAPixivWorkUpToTwelveOfThem() {
        assertEquals("123456", SharedLinks.pixivId(" 123456\n"))
        assertEquals("1".repeat(12), SharedLinks.pixivId("1".repeat(12)))
        assertNull(SharedLinks.pixivId("1".repeat(13)), "longer than any work's id")
        assertNull(SharedLinks.pixivId("12 34"))
        assertNull(SharedLinks.pixivId("#123"))
        assertNull(SharedLinks.pixivId(""))
    }

    @Test
    fun anArticleLinkWithoutASchemeOpensOverHttps() {
        assertEquals("https://example.com/a", articleLinkUrl("example.com/a"))
        assertEquals("https://example.com/a", articleLinkUrl("https://example.com/a"))
        assertEquals("http://example.com/a", articleLinkUrl("http://example.com/a"), "plain http is left as written")
    }
}
