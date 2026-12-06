package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.parser.Parser

/**
 * The HTML a server writes a status, a bio and a profile field in, as it
 * might send it broken ([MarkupMutants]): a tag removed, renamed, doubled
 * or nested thousands deep, a link without its address or with one that
 * runs, the text cut short. [MastodonText] reads what is left into a
 * card's text, its parts and a field's link, never a crash, a stack
 * overflow or a read without end.
 */
class MastodonMarkupMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/mastodon/$name")!!.readText()

    /** The HTML of the recorded answers: every status's `content`, account's `note` and field's `value`. */
    private val texts: List<String> = listOf("public_timeline.json", "account_statuses.json", "status_context.json", "search.json", "account_lookup.json", "xta_cases.json")
        .flatMap { name -> JsonMutants.nodes(Json.parseToJsonElement(fixture(name))).toList() }
        .filter { (path, node) -> path.last() in setOf("content", "note", "value") && node is JsonPrimitive && node.isString }
        .map { (_, node) -> (node as JsonPrimitive).content }
        .filter { '<' in it }
        .distinct()

    @Test
    fun statusAndProfileHtmlReshapedNeverCrashes() {
        assertTrue(texts.isNotEmpty(), "the fixtures hold HTML")
        texts.forEach { html ->
            MarkupMutants.assertReads(html, Parser::htmlParser) {
                MastodonText.parts(MastodonText.ofHtml(it), listOf("alice@mastodon.social"))
                MastodonText.singleLink(it)
            }
        }
    }
}
