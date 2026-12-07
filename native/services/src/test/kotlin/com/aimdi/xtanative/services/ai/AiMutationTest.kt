package com.aimdi.xtanative.services.ai

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.Survival
import com.aimdi.xtanative.core.x.model.XEntity
import com.aimdi.xtanative.core.x.model.XTranslation
import com.aimdi.xtanative.services.FakeHttp
import com.aimdi.xtanative.services.HostileText
import com.aimdi.xtanative.services.response
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement

/**
 * The reader's AI provider answering anything: its completions changed
 * every way [JsonMutants] knows and as statuses with bodies that are no
 * JSON; the model's rankings and groupings changed likewise and wrapped in
 * prose; prompts built from accounts whose names and posts break text
 * readers; addresses of every shape typed as the provider's; and X's kept
 * translations as a damaged cache holds them. Each read answers (possibly
 * empty or null), or fails with the [AiException] that says why.
 */
class AiMutationTest {
    private val config = AiConfig(AiProvider.OPENROUTER.baseUrl, "key", AiProvider.OPENROUTER.model)

    private fun survival(name: String, millis: Long = 5_000) = Survival(name, millis) { it is AiException }

    private val completions = listOf(
        """{"id":"c1","object":"chat.completion","choices":[{"index":0,"message":{"role":"assistant","content":"Hello"},"finish_reason":"stop"}],"usage":{"total_tokens":3}}""",
        """{"choices":[{"message":{"content":[{"type":"text","text":"Hello"},{"type":"image_url","image_url":{"url":"data:,"}},{"type":"text","text":"again"}]}}]}""",
        """{"choices":[{"text":"Hello"}]}""",
    ).map { J.parse(it).raw!! }

    @Test
    fun aCompletionSurvivesAnyChange() {
        completions.forEach { recorded ->
            assertEquals(true, AiClient.completionText(recorded.toString()).startsWith("Hello"))
            val survival = survival("a completion")
            JsonMutants.of(recorded).forEach { mutant ->
                survival.case(mutant.toString()) {
                    val body = mutant.apply(recorded).toString()
                    AiClient.completionText(body)
                    runBlocking { AiClient(FakeHttp { response(200, body) }).complete(config, "ping") }
                }
            }
            survival.check()
        }
    }

    @Test
    fun anyStatusWithABodyThatIsNoJsonGivesTextOrAFailureThatSaysWhy() {
        val bodies = HostileText.all.map { it.second } + listOf(
            "<html><body><h1>502 Bad Gateway</h1></body></html>", "{\"error\":{\"message\":\"Invalid key\",\"code\":401}}", "null", "[]",
            "{\"choices\":" + "[".repeat(100_000), "{\"choices\":[" + "{\"choices\":[".repeat(20_000),
        )
        val survival = survival("statuses and bodies", millis = 20_000)
        listOf(200, 204, 301, 400, 401, 429, 500, 503, -1).forEach { status ->
            bodies.forEach { body ->
                survival.case("$status ${Survival.short(body, 40)}") {
                    AiClient.completionText(body)
                    runBlocking { AiClient(FakeHttp { response(status, body) }).complete(config, body, AiPrompts.imageDataUrl(body.toByteArray())) }
                }
            }
        }
        survival.check()
    }

    private val ranking = J.parse("""{"ids":["x:1","bluesky:2","x:3"]}""").raw!!
    private val grouping = J.parse("""{"assign":[{"id":"a","groupId":"g"},{"id":"b","groupId":"h"}],"suggest":[{"name":"Cats","ids":["c","d"]}]}""").raw!!

    /** The model's [reply] read as a ranking and as a grouping, and the grouping merged as the screen merges it. */
    private fun readReplies(reply: String) {
        AiPrompts.ranked(reply, listOf("x:1", "bluesky:2", "x:3", "x:4"))
        val plan = AiPrompts.groupingPlan(reply, setOf("a", "b", "c", "d", "e"), setOf("g", "h"))
        GroupingPlan(leftoverIds = listOf("e")).mergedWith(plan).isEmpty
    }

    @Test
    fun theModelsRankingsAndGroupingsSurviveAnyChange() {
        listOf(ranking, grouping).forEach { recorded ->
            val survival = survival("a reply")
            JsonMutants.of(recorded).forEach { mutant ->
                survival.case(mutant.toString()) {
                    val reply = mutant.apply(recorded).toString()
                    readReplies(reply)
                    readReplies("Here is the JSON you asked for:\n```json\n$reply\n```\nAnything else?")
                }
            }
            survival.check()
        }
    }

    @Test
    fun repliesThatAreHardlyJsonAreNoPlan() {
        val replies = HostileText.all.map { it.second } + listOf(
            "{", "}", "}{", "{]", "{{{{", "{" + "{".repeat(100_000), "{\"ids\":" + "[".repeat(100_000) + "}", "{} {}", "{\"ids\":[1,2,null]}",
            "{\"assign\":{\"id\":\"a\"}}", "{\"suggest\":[{\"name\":\"\",\"ids\":\"a\"}]}", "{" + "\"a\":1,".repeat(100_000) + "\"ids\":[\"x:1\"]}",
        )
        val survival = survival("replies", millis = 20_000)
        replies.forEach { reply -> survival.case(reply) { readReplies(reply) } }
        survival.check()
    }

    @Test
    fun promptsAreBuiltFromAccountsOfAnyText() {
        val survival = survival("prompts")
        HostileText.all.forEach { (name, text) ->
            survival.case(name) {
                // Each account's text cut to a long post's, as a hundred of them each hundreds of thousands long only cost time.
                val post = text.take(5_000)
                AiPrompts.ranking(post, List(70) { RankingCandidate("x:$it", post, post, it, listOf(post, "repost", post), post) })
                AiPrompts.grouping(List(90) { GroupingAccount("$it", post, post) }, List(3) { GroupingGroup(post, post, List(20) { GroupingAccount(post, post, post) }) })
                AiPrompts.imageDataUrl(text.toByteArray())
                AiConfig(text, text, text).let { it.isConfigured; it.isGrok; it.host; it.provider; it.withPreset(AiProvider.GROK) }
                runCatching { AiClient.chatUrl(text) }.exceptionOrNull()?.let { if (it !is AiException) throw it }
                AiClient.request(text, text, text)
            }
        }
        listOf(byteArrayOf(), byteArrayOf(0x89.toByte()), byteArrayOf(0x89.toByte(), 0x50, 0, 0), byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0, 0)).forEach { bytes ->
            survival.case("a picture of ${bytes.size} bytes") { AiPrompts.imageDataUrl(bytes) }
        }
        survival.check()
    }

    @Test
    fun addressesOfEveryShapeAreAnEndpointOrRefused() {
        val addresses = listOf(
            "", " ", "api.x.ai", "https://", "https://api.x.ai", "https://api.x.ai/v1/", "https://openrouter.ai", "https://openrouter.ai/api",
            "https://user:pw@api.x.ai", "https://@api.x.ai", "https://api.x.ai:99999999999", "https://api.x.ai:0/v1", "https://[::1]:8080/v1",
            "https://[::1", "http://localhost:11434/v1#frag", "https://api.x.ai/v1/chat/completions?x=%ZZ", "javascript:alert(1)", "file:///v1",
            "ftp://api.x.ai", "https://例え.テスト/v1", "https://api.x.ai/" + "a/".repeat(50_000), "https://" + "a".repeat(100_000),
        )
        val survival = survival("addresses")
        addresses.forEach { address ->
            survival.case(address) {
                AiConfig(address, "k", "m").let { it.host; it.provider; it.withPreset(AiProvider.OPENAI) }
                AiClient.chatUrl(address)
            }
        }
        survival.check()
    }

    @Test
    fun aKeptXTranslationSurvivesAnyChange() {
        val recorded = Translation(
            "Hello @jack, see https://t.co/a #tag \$TSLA 😀",
            listOf(XEntity.Mention(6, 11, "jack"), XEntity.Link(17, 30, "https://t.co/a", "https://example.com", "example.com"), XEntity.Hashtag(31, 35, "tag"), XEntity.Cashtag(36, 41, "TSLA")),
        )
        val kept: JsonElement = J.parse(XTranslator.encodeCached(recorded)).raw!!
        assertEquals(recorded.entities.toSet(), XTranslator.decodeCached(kept.toString())?.entities?.toSet())
        val survival = Survival("a kept X translation")
        JsonMutants.of(kept).forEach { mutant ->
            survival.case(mutant.toString()) {
                val changed = mutant.apply(kept).toString()
                XTranslator.decodeCached(changed)
                runBlocking {
                    val cache = object : TranslationCache {
                        override suspend fun read(key: String) = changed

                        override suspend fun write(key: String, value: String, ttlMillis: Long) = Unit
                    }
                    XTranslator({ _, _ -> XTranslation(recorded.text, recorded.entities) }, cache).translate("1", "de", "en")
                }
            }
        }
        survival.check()
    }
}
