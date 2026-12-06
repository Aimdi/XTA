package com.aimdi.xtanative.services.article

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.Survival
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * An X article as X might send it changed, made from the recorded one by
 * [JsonMutants]: whatever the change, [ArticleParser] reads what it can,
 * and the reader draws it (spans, list numbers, embeds, the text read
 * aloud, the short form a saved post keeps) without a throw. The article's
 * entity map is also read as X sometimes sends it, as JSON text.
 */
class ArticleMutationTest {
    private val tweet = J.parse(javaClass.getResource("/article/tweet_with_article.json")!!.readText()).raw!!

    /** Everything the reader takes from [article]. */
    private fun drawn(article: Article) {
        article.listNumbers
        article.plainText
        article.blocks.forEach { block ->
            block.text
            article.embedsOf(block)
            block.spans.forEach { it.target }
        }
        article.entities.values.forEach { entity ->
            when (entity) {
                is ArticleEntity.Video -> entity.streamUrl
                is ArticleEntity.Link -> entity.openUrl
                is ArticleEntity.Markdown -> ArticleEntity.Markdown.of(entity.code)
                is ArticleEntity.Image, ArticleEntity.Divider -> Unit
            }
        }
        ArticleParser.fromStored(J(ArticleParser.stored(article))).plainText
    }

    @Test
    fun anArticleSurvivesAnyChangeToItsJson() {
        val survival = Survival("tweet_with_article.json")
        JsonMutants.of(tweet).forEach { mutant ->
            survival.case(mutant.toString()) { ArticleParser.fromTweet(J(mutant.apply(tweet)))?.let(::drawn) }
        }
        survival.check()
    }

    @Test
    fun anEntityMapSentAsJsonTextSurvivesAnyChange() {
        val article = J(tweet)["article"]["article_results"]["result"]
        val asText = JsonObject(mapOf("entityMap" to article["content_state"]["entityMap"].raw!!))
        val media = article["media_entities"]
        assertEquals(ArticleParser.entities(article["content_state"]["entityMap"], media), ArticleParser.entities(J(JsonPrimitive(asText.toString())), media))
        val survival = Survival("an entity map as text")
        JsonMutants.of(asText).forEach { mutant ->
            survival.case(mutant.toString()) {
                val changed = mutant.apply(asText)
                ArticleParser.entities(J(JsonPrimitive(changed.toString())), media)
                ArticleParser.entities(J(changed), media)
            }
        }
        survival.check()
    }

    @Test
    fun hostileArticlesAreReadWithoutAThrow() {
        val emoji = "😀"
        fun block(text: String, ranges: Int, offset: (Int) -> Long, length: (Int) -> Long) = buildJsonObject {
            put("text", text)
            put("type", "unstyled")
            put("inlineStyleRanges", JsonArray(List(ranges) { buildJsonObject { put("offset", offset(it)); put("length", length(it)); put("style", "Bold") } }))
            put("entityRanges", JsonArray(List(ranges) { buildJsonObject { put("key", it); put("offset", offset(it)); put("length", length(it)) } }))
            put("data", buildJsonObject { put("urls", JsonArray(List(ranges) { buildJsonObject { put("fromIndex", offset(it)); put("toIndex", offset(it) + length(it)); put("text", "x") } })) })
        }
        val blocks = mapOf(
            "ranges past every end" to block("short", 50, { Long.MAX_VALUE - it }, { Long.MAX_VALUE }),
            "ranges before the start" to block("short", 50, { -it.toLong() - 1 }, { 3 }),
            "ranges past Int" to block("short", 50, { 2_147_483_647L + it }, { 2_147_483_647L }),
            "ranges ending in an emoji's halves" to block(emoji.repeat(1_000), 1_000, { it.toLong() }, { 1 }),
            "a lone surrogate in the text" to block("a\ud800b\udc00c$emoji", 10, { it.toLong() }, { 2 }),
            "thousands of ranges over a long text" to block("word ".repeat(20_000), 3_000, { it * 30L }, { 25 }),
            "one range over a long text" to block(emoji.repeat(100_000), 1, { 0 }, { 100_000 }),
        )
        val survival = Survival("hostile articles", millis = 15_000)
        blocks.forEach { (name, block) ->
            survival.case(name) {
                val article = buildJsonObject {
                    put("title", name)
                    put("content_state", buildJsonObject { put("blocks", JsonArray(listOf(block))); put("entityMap", JsonArray(emptyList())) })
                }
                drawn(ArticleParser.fromGraphql(J(article)))
            }
        }
        listOf("", "```", "```\n", "``````", "```kotlin", "\n```\n```", "```\ud800\n\udc00```", "`".repeat(100_000), "```x\n" + "a\n".repeat(100_000)).forEach { text ->
            survival.case("markdown ${Survival.short(text)}") { ArticleEntity.Markdown.of(text) }
        }
        survival.check()
    }
}
