package com.aimdi.xtanative.store.offline

import com.aimdi.xtanative.store.downloads.isWebUrl
import com.aimdi.xtanative.store.saved.SavedContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineAddressesTest {
    private val page = "https://journal.example.com/p/story/"

    @Test
    fun aPicturesAddressIsReadAgainstItsArticle() {
        assertEquals("https://journal.example.com/p/story/a.jpg", resolveOfflineUrl("a.jpg", page))
        assertEquals("https://journal.example.com/img/a.jpg", resolveOfflineUrl(" /img/a.jpg ", page))
        assertEquals("https://cdn.example.com/a.jpg", resolveOfflineUrl("//cdn.example.com/a.jpg", page), "a scheme-relative address takes the article's")
        assertEquals("http://cdn.example.com/a.jpg", resolveOfflineUrl("http://cdn.example.com/a.jpg", page))
    }

    @Test
    fun onlyAWebAddressWithAHostIsKeptOffline() {
        assertNull(resolveOfflineUrl("data:image/png;base64,AAAA", page))
        assertNull(resolveOfflineUrl("javascript:alert(1)", page))
        assertNull(resolveOfflineUrl("file:///etc/passwd", page))
        assertNull(resolveOfflineUrl("a.jpg", null), "relative with nothing to read it against")
        assertNull(resolveOfflineUrl("a.jpg", "not a page"), "nor against a base that is no web address")
        assertNull(resolveOfflineUrl("   ", page))
        assertNull(resolveOfflineUrl(null, page))
        assertNull(resolveOfflineUrl("https://exa mple.com/a.jpg", page), "what no URI reads")
    }

    @Test
    fun anArticlesFormsCompareWithoutFragmentOrClosingSlash() {
        val canonical = "https://journal.example.com/p/story"
        assertEquals(canonical, canonicalArticleUrl("https://journal.example.com/p/story/"))
        assertEquals(canonical, canonicalArticleUrl("https://journal.example.com/p/story#comments"))
        assertEquals(canonical, canonicalArticleUrl("https://journal.example.com/p/story/#comments"))
        assertEquals("$canonical?ref=a%20b", canonicalArticleUrl("https://journal.example.com/p/story/?ref=a%20b"), "the query is part of what it is")
        assertEquals("https://journal.example.com:8443", canonicalArticleUrl("https://journal.example.com:8443/"), "the port stays")
        assertNull(canonicalArticleUrl("/p/story"), "no host")
        assertNull(canonicalArticleUrl(null))
    }

    @Test
    fun aDownloadsAddressIsHttpOrHttpsWithAHost() {
        assertTrue(isWebUrl("https://pbs.twimg.com/a.jpg"))
        assertTrue(isWebUrl("HTTP://example.com/a.jpg"))
        assertFalse(isWebUrl("ftp://example.com/a.jpg"))
        assertFalse(isWebUrl("example.com/a.jpg"))
        assertFalse(isWebUrl("content://media/1"))
    }

    @Test
    fun aKeptLinkIsHttpOrHttpsWithAnAuthority() {
        assertTrue(SavedContent.isWebUrl("https://example.com"))
        assertTrue(SavedContent.isWebUrl("http://user@example.com:8080/a"))
        assertFalse(SavedContent.isWebUrl("https:/a"))
        assertFalse(SavedContent.isWebUrl("mailto:a@example.com"))
        assertFalse(SavedContent.isWebUrl("not a url"))
    }
}
