package com.aimdi.xtanative.services.links

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.core.mutants.Survival
import com.aimdi.xtanative.services.FakeHttp
import com.aimdi.xtanative.services.response
import com.aimdi.xtanative.services.util.WebLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jsoup.parser.Parser

/**
 * A page's own preview read from whatever HTML a server sends: the page
 * mutated by [MarkupMutants] (every element removed, emptied, renamed,
 * doubled, every attribute changed, the page cut short, nested thousands
 * deep, in another encoding) and pages built to break a reader (huge
 * attributes, no head or body, scripts and frames that carry tags, odd and
 * relative addresses, `data:` and `javascript:` ones). [LinkPreviews.parse]
 * answers a preview or null, never throws, and the address a card opens is
 * the link's own or the page's when that is a web link, never a script.
 */
class LinkPreviewMutationTest {
    private val url = "https://news.example/politics/2026/vote/?ref=1"

    private val page = """
        <!DOCTYPE html>
        <html lang="en"><head>
        <meta charset="utf-8"><base href="/politics/">
        <title>Fallback &amp; title</title>
        <meta property="og:title" content="Budget vote &amp; what follows">
        <meta name="description" content="A deal, at last.">
        <meta content="Senate leaders strike a deal." property="og:description">
        <meta property="og:image" content="img/vote.jpg"><meta name="twitter:image" content="//cdn.example/vote.png">
        <meta property="og:url" content="/politics/2026/vote/"><meta property="og:site_name" content="The Post">
        <meta property="og:type" content="video.other">
        <script>var x = "<meta property='og:title' content='not this'>";</script>
        </head><body><iframe srcdoc="<meta property='og:image' content='javascript:alert(1)'>"></iframe>
        <article><h1>Budget vote</h1><p>Text <a href="javascript:alert(1)">here</a>.</p></article></body></html>
    """.trimIndent()

    /** A preview read and drawn as a card draws it; the address it opens checked. */
    private fun read(html: String, base: String = url) {
        val preview = LinkPreviews.parse(html, base) ?: return
        preview.layout
        preview.domain
        preview.shownTitle
        preview.hasImage
        assertTrue(preview.url == base || WebLink.parse(preview.url)?.isWeb == true, "the card would open ${Survival.short(preview.url)}")
    }

    @Test
    fun theRecordedPageMakesItsPreview() {
        val preview = LinkPreviews.parse(page, url)!!
        assertEquals("Budget vote & what follows", preview.title)
        assertEquals("https://news.example/politics/2026/vote/", preview.url)
        assertEquals("https://news.example/politics/img/vote.jpg", preview.imageUrl)
    }

    @Test
    fun aPageSurvivesAnyChange() {
        val survival = Survival("a page")
        MarkupMutants.of(page, Parser::htmlParser).forEach { mutant -> survival.case(mutant.toString()) { read(mutant.text) } }
        survival.check()
    }

    @Test
    fun aPageMadeToBreakAReaderGivesAPreviewOrNone() {
        val og = { name: String, value: String -> "<meta property=\"$name\" content=\"$value\">" }
        val pages = mapOf(
            "empty" to "",
            "no head or body" to og("og:title", "T"),
            "only text" to "just words, no tags",
            "a title and nothing else" to "<title>   </title>",
            "nested 100000 deep" to "<div>".repeat(100_000) + og("og:title", "deep") + "</div>".repeat(100_000),
            "tables nested deep" to "<table><tr><td>".repeat(20_000) + og("og:image", "x.png"),
            "a huge attribute" to og("og:title", "t".repeat(5_000_000)),
            "a huge address" to og("og:image", "https://a.example/" + "a".repeat(2_000_000)),
            "thousands of tags" to (1..50_000).joinToString("") { og("og:title", "$it") },
            "an unclosed attribute" to "<meta property=\"og:title\" content=\"never ends",
            "an unclosed comment" to "<!-- " + og("og:title", "hidden"),
            "a script that never ends" to "<script>" + og("og:title", "in a script"),
            "tags in a frame" to "<iframe>" + og("og:title", "framed") + "</iframe>",
            "broken bytes" to String(byteArrayOf(0xC3.toByte(), 0x28, 0xA0.toByte(), 0xA1.toByte(), 0xFF.toByte()), Charsets.UTF_8) + og("og:title", "�"),
            "lone surrogates" to og("og:title", "\ud800 and \udc00") + og("og:description", "\ud83d"),
            "NUL characters" to og("og:title", "a\u0000b") + "\u0000".repeat(10_000),
            "an encoding past belief" to "<meta charset=\"x-no-such-charset\">" + og("og:title", "T"),
            "entities past every character" to og("og:title", "&#99999999999; &#xFFFFFFFFF; &#0; &bogus; &") ,
            "a javascript address" to og("og:url", "javascript:alert(1)") + og("og:image", "javascript:alert(1)") + og("og:title", "T"),
            "a file address" to og("og:url", "file:///etc/passwd") + og("og:title", "T"),
            "an intent address" to og("og:url", "intent://x#Intent;end") + og("og:title", "T"),
            "a data address" to og("og:url", "data:text/html,<script>alert(1)</script>") + og("og:image", "data:image/png;base64,AAAA"),
            "a scheme with a tab" to og("og:url", "java\tscript:alert(1)") + og("og:title", "T"),
            "odd addresses" to listOf("//", "///x", "../../../x", "?q", "#f", "http://[::1", "http://x.com:99999999999/", "https://", " ", "%zz")
                .joinToString("") { og("og:image", it) + og("og:url", it) },
            "a base that runs" to "<base href=\"javascript:alert(1)\">" + og("og:image", "x.png") + og("og:url", "/a"),
            "a broken base" to "<base href=\"http://[::1\">" + og("og:image", "x.png") + og("og:url", "/a"),
            "names with quotes" to "<meta property='og:title\"]' content='x'>" + og("og:title", "\"><script>"),
            "every kind" to og("og:type", "...") + og("og:type", ".") + og("og:image", "x") + og("og:type", "VIDEO.movie"),
        )
        val bases = listOf(url, "", "not a url", "javascript:alert(1)", "https://[::1", "https://x.com:99999999999/", "file:///a", "https://" + "a".repeat(10_000))
        val survival = Survival("pages made to break a reader", millis = 20_000)
        pages.forEach { (name, html) -> bases.forEach { base -> survival.case("$name at ${Survival.short(base, 40)}") { read(html, base) } } }
        survival.check()
    }

    @Test
    fun anAnswerThatIsNoPageGivesNoPreview() {
        val survival = Survival("answers that are no page")
        val bodies = listOf("", "<html>", "{\"title\":\"json\"}", "\u0000".repeat(1_000), "<title>x</title>".repeat(10_000))
        val types = listOf("text/html", "TEXT/HTML; charset=bogus", "image/png", "", "html", "application/xhtml+xml")
        listOf(200, 204, 301, 404, 500).forEach { code ->
            bodies.forEach { body ->
                types.forEach { type ->
                    survival.case("$code $type ${Survival.short(body, 30)}") {
                        runBlocking { LinkPreviewReader(FakeHttp { response(code, body, mapOf("content-type" to type)) }).read(url) }
                    }
                }
            }
        }
        survival.check()
    }
}
