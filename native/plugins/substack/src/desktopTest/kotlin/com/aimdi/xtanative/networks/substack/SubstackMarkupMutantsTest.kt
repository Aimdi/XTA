package com.aimdi.xtanative.networks.substack

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.parser.Parser

/**
 * What Substack and Beehiiv send as HTML or XML (a post's body, a
 * publication's feed, its homepage and recommendations, a post's page, an
 * OPML file) as they might send it broken ([MarkupMutants]): an element
 * removed, renamed, doubled or nested thousands deep, an attribute missing
 * or holding what a reader trips on, the page cut short. The article, its
 * blocks and speech text, the feed, the pages and the import read what is
 * left, never a crash, a stack overflow or a read without end.
 */
class SubstackMarkupMutantsTest {
    private val garbageDay = "https://www.garbageday.email".toHttpUrl()

    /** The posts' bodies as the API sends them (`body_html`). */
    private val bodies: List<String> = listOf("post.json", "archive.json", "reader_feed.json")
        .flatMap { name -> JsonMutants.nodes(Json.parseToJsonElement(fixture(name))).toList() }
        .filter { (path, node) -> path.last() == "body_html" && node is JsonPrimitive && node.isString && '<' in node.content }
        .map { (_, node) -> (node as JsonPrimitive).content }
        .distinct()

    @Test
    fun postBodiesReshapedNeverCrash() {
        assertTrue(bodies.isNotEmpty(), "the fixtures hold post bodies")
        bodies.forEach { html ->
            MarkupMutants.assertReads(html, Parser::htmlParser) { body ->
                SubstackArticle.parse(body).contents("a")
                SubstackHtml.speakText("Title", bodyHtml = body)
                SubstackBodySearch.bodyText(body)
            }
        }
    }

    @Test
    fun aFeedReshapedNeverCrashes() {
        MarkupMutants.assertReads(fixture("feed.xml"), Parser::xmlParser) { xml ->
            SubstackRss.looksLikeSubstack(xml)
            SubstackRss.parse(xml, "https://www.fieldnotes.example", "Field Notes").posts.forEach { post ->
                post.bodyHtml?.let { SubstackArticle.parse(it) }
            }
        }
    }

    @Test
    fun anOpmlFileReshapedNeverCrashes() {
        MarkupMutants.assertReads(fixture("opml.xml"), Parser::xmlParser) { SubstackOpml.sites(it) }
    }

    @Test
    fun pagesReshapedNeverCrash() {
        MarkupMutants.assertReads(fixture("recommendations.html"), Parser::htmlParser) { SubstackPages.recommendations(it) }
        listOf("beehiiv_home.html", "beehiiv_remix.html", "beehiiv_post.html").forEach { name ->
            MarkupMutants.assertReads(fixture(name), Parser::htmlParser) { html ->
                SubstackPages.looksLikeBeehiiv(html)
                SubstackPages.publicationOfHomepage(html, garbageDay)
                SubstackPages.publicationOfBeehiivHomepage(html, garbageDay)
                SubstackPages.beehiivPost(html, "microdramas", garbageDay.toString(), "Garbage Day")
            }
        }
    }
}
