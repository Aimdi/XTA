package com.aimdi.xtanative.networks

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.parser.Parser

/**
 * [FeedMutationTest]'s readers under [MarkupMutants.assertReads]: each
 * reshaped feed, page and article is read on a thread of its own with a time
 * to finish, so a read without end fails as a crash does, which
 * [FeedMutationTest] (holding the readers to what they keep) cannot tell. A
 * sample of each document's mutants, the root's first, keeps it quick.
 */
class FeedMarkupMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/rss/$name")!!.readText()

    private val cap = MarkupMutants.cap(300)

    /** A feed's items read, each drawn as a card and in the reader. */
    private fun read(text: String, feedUrl: String) {
        RssParser.looksLikeFeed(text)
        RssParser.parse(text, feedUrl).items.forEach { item ->
            RssHtml.excerpt(item.bodyHtml)
            item.bodyHtml?.let { ReaderHtml.blocks(it, item.link) }
        }
    }

    @Test
    fun feedsReshapedEndInTime() {
        listOf("slow_boring.xml" to "https://www.slowboring.com/feed", "rdf.xml" to "https://news.example/rss", "atom_rich.xml" to "https://atom.example/feed.atom")
            .forEach { (name, url) -> MarkupMutants.assertReads(fixture(name), Parser::xmlParser, cap) { read(it, url) } }
    }

    @Test
    fun aPageNamingFeedsReshapedEndsInTime() {
        val page = "https://blog.example/posts/".toHttpUrl()
        MarkupMutants.assertReads(fixture("site.html"), Parser::htmlParser, cap) { RssParser.discoverFeedUrls(it, page) }
    }

    @Test
    fun anArticleReshapedEndsInTime() {
        val html = "<h2>Title</h2><blockquote><p>Quoted</p></blockquote><ul><li>One<ul><li>Inner</li></ul></li></ul>" +
            "<pre>  x + 1\n</pre><table><tr><td>1</td></tr></table><p>See <a href=\"/about\">this</a>.</p><img src=\"pics/a.png\" alt=\"A cat\">"
        MarkupMutants.assertReads(html, Parser::htmlParser, cap) { text ->
            RssHtml.excerpt(text)
            RssHtml.sanitize(text)
            ReaderHtml.blocks(text, "https://blog.example/posts/1")
        }
    }
}
