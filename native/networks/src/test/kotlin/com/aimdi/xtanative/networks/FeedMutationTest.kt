package com.aimdi.xtanative.networks

import com.aimdi.xtanative.core.mutants.MarkupMutants
import kotlin.test.Test
import kotlin.test.assertTrue
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.parser.Parser

/**
 * Feeds, pages and articles as a server might send them broken, made from
 * the recorded ones by [MarkupMutants]. Whatever the change, a feed reads as
 * whatever items could be read and never throws, and what it read is
 * excerpted, sanitized and laid out for the reader ([RssHtml],
 * [ReaderHtml]) without failing either. What the change did not touch still
 * reads: the feed's other items, the other feeds a page names.
 */
class FeedMutationTest {
    private fun fixture(name: String) = javaClass.getResource("/rss/$name")!!.readText()

    private fun List<Int>.startsWith(prefix: List<Int>) = size >= prefix.size && subList(0, prefix.size) == prefix

    /** [source] without the elements at [paths]. */
    private fun without(source: String, parser: () -> Parser, paths: List<List<Int>>): String {
        val document = MarkupMutants.parse(source, parser)
        paths.map { path -> path.fold(document as org.jsoup.nodes.Element) { element, index -> element.child(index) } }.forEach { it.remove() }
        return document.outerHtml()
    }

    /**
     * Runs the mutants of [source] through [read], which answers the ids of
     * what it read and draws it on the way, and fails with the first changes
     * that threw or lost one of [units] (elements by name) they did not
     * touch. A change to the document as a whole may lose anything.
     */
    private fun check(name: String, source: String, parser: () -> Parser = Parser::xmlParser, units: Set<String> = emptySet(), read: (String) -> Set<String>) {
        assertTrue(read(source).isNotEmpty() || units.isEmpty(), "$name reads something to start from")
        val unitPaths = MarkupMutants.parse(source, parser).allElements.drop(1).filter { it.normalName() in units }.map(MarkupMutants::pathOf)
        val untouched = HashMap<List<List<Int>>, Set<String>>()
        val failures = ArrayList<String>()
        var count = 0
        for (m in MarkupMutants.of(source, parser)) {
            count++
            val got = try {
                read(m.text)
            } catch (_: NetworkRequestException) {
                continue
            } catch (t: Throwable) {
                val at = t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative.networks") && !it.className.contains("Test") }
                failures += "$name: $m: threw $t at $at"
                continue
            }
            if (m.path.isEmpty()) continue
            val gone = unitPaths.filter { it.startsWith(m.path) || m.path.startsWith(it) }
            val lost = untouched.getOrPut(gone) { read(without(source, parser, gone)) } - got
            if (lost.isNotEmpty()) failures += "$name: $m: lost $lost"
        }
        println("$name: $count mutants")
        assertTrue(failures.isEmpty(), "${failures.size} of $count changes failed:\n" + failures.take(25).joinToString("\n"))
    }

    /** An article's HTML laid out as the reader lays it out, and as a card's excerpt. */
    private fun drawn(html: String?, base: String?) {
        RssHtml.excerpt(html)
        html?.let { RssHtml.sanitize(it); ReaderHtml.blocks(it, base) }
    }

    /** The ids of a feed's items, each drawn as a card and in the reader. */
    private fun feed(feedUrl: String): (String) -> Set<String> = { text ->
        RssParser.looksLikeFeed(text)
        val channel = RssParser.parse(text, feedUrl)
        channel.items.onEach { item ->
            drawn(item.bodyHtml, item.link)
            item.hasReadableBody
        }.map { it.id }.toSet()
    }

    private val feeds = listOf(
        "slow_boring.xml" to "https://www.slowboring.com/feed",
        "podcast.xml" to "https://podcast.example/feed.xml",
        "rdf.xml" to "https://news.example/rss",
        "atom_example.xml" to "https://example.org/atom.xml",
        "atom_rich.xml" to "https://atom.example/feed.atom",
    )

    @Test
    fun feedsSurviveAnyChange() = feeds.forEach { (name, url) -> check(name, fixture(name), units = setOf("item", "entry"), read = feed(url)) }

    @Test
    fun aPageNamingFeedsSurvivesAnyChange() {
        val page = "https://blog.example/posts/".toHttpUrl()
        check("site.html", fixture("site.html"), Parser::htmlParser, units = setOf("link")) { text ->
            RssParser.commonFeedPaths(page)
            RssParser.discoverFeedUrls(text, page).toSet()
        }
    }

    @Test
    fun articlesSurviveAnyChange() {
        val bodies = feeds.flatMap { (name, url) -> RssParser.parse(fixture(name), url).items.mapNotNull { it.bodyHtml } } + listOf(
            "<h2>Title</h2><blockquote><p>Quoted</p></blockquote><ul><li>One<ul><li>Inner</li></ul></li><li>Two</li></ul><ol><li>First</li></ol>" +
                "<pre>  let x = 1\n  x + 1\n</pre><hr><p>See <a href=\"/about\">this</a>.</p><img src=\"pics/a.png\" alt=\" A cat \">",
            "<script>alert(1)</script><table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr></table><p>a <br> b <code>x()</code> <i>c</i></p>",
        )
        bodies.distinct().forEachIndexed { index, html ->
            check("article $index", html, Parser::htmlParser) { text ->
                drawn(text, "https://blog.example/posts/1")
                emptySet()
            }
        }
    }
}
