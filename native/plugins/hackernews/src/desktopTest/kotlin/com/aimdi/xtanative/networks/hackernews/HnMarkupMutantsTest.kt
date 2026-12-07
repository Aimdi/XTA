package com.aimdi.xtanative.networks.hackernews

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.parser.Parser

/**
 * The HTML Hacker News writes a story's, a comment's and a profile's text
 * in, as either API might send it broken ([MarkupMutants]): a tag removed,
 * renamed, doubled or nested thousands deep, a link without its address
 * or with one that runs, the text cut short. [HnHtml] reads what is left,
 * never a crash, a stack overflow or a read without end.
 */
class HnMarkupMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/hackernews/$name")!!.readText()

    /** The HTML texts of the recorded answers: every `text`, `story_text`, `comment_text` and `about`. */
    private val texts: List<String> = listOf("thread.json", "front_page.json", "item_1.json", "user_pg.json")
        .flatMap { name -> JsonMutants.nodes(Json.parseToJsonElement(fixture(name))).toList() }
        .filter { (path, node) -> path.last() in setOf("text", "story_text", "comment_text", "about") && node is JsonPrimitive && node.isString }
        .map { (_, node) -> (node as JsonPrimitive).content }
        .filter { '<' in it }
        .distinct()

    @Test
    fun textsReshapedNeverCrash() {
        assertTrue(texts.isNotEmpty(), "the fixtures hold HTML texts")
        texts.forEach { html -> MarkupMutants.assertReads(html, Parser::htmlParser) { HnHtml.read(it) } }
    }
}
