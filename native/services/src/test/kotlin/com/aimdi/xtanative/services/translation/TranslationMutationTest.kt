package com.aimdi.xtanative.services.translation

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.mutants.Survival
import com.aimdi.xtanative.services.FakeHttp
import com.aimdi.xtanative.services.HostileText
import com.aimdi.xtanative.services.ai.AiConfig
import com.aimdi.xtanative.services.ai.AiProvider
import com.aimdi.xtanative.services.ai.TranslationCache
import com.aimdi.xtanative.services.ai.XTranslator
import com.aimdi.xtanative.services.response
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The reader's translation service answering anything: each service's
 * answer, and its list of languages, changed every way [JsonMutants] knows;
 * every status with bodies that are no JSON (an HTML error page, nothing,
 * megabytes); the setting and the kept translations as a damaged file
 * holds them; and text that breaks text readers, translated by a server
 * that answers it back. A translation comes, or fails with the
 * [TranslationException] that says why: nothing else is ever thrown.
 */
class TranslationMutationTest {
    private val ai = AiConfig(AiProvider.OPENAI.baseUrl, "sk", "gpt-4o-mini")
    private val libre = TranslationConfig(TranslationService.LIBRE, endpoint = "https://translate.example.org/")
    private val deepl = TranslationConfig(TranslationService.DEEPL, apiKey = "abc:fx")
    private val viaAi = TranslationConfig(TranslationService.AI, ai = ai)
    private val one = "Hallo Welt"
    private val two = "Hallo Welt\nSchau mal"

    private val libreLanguages = """[{"code":"en","name":"English","targets":["de"]},{"code":"de","name":"German"},{"code":"pt-BR","name":"Portuguese"}]"""
    private val deeplLanguages = """[{"language":"DE","name":"German","supports_formality":true},{"language":"EN-US","name":"English (American)"}]"""

    private fun completion(content: JsonElement) = buildJsonObject {
        put("id", "c1")
        putJsonArray("choices") {
            add(buildJsonObject { put("index", 0); putJsonObject("message") { put("role", "assistant"); put("content", content) }; put("finish_reason", "stop") })
        }
        putJsonObject("usage") { put("prompt_tokens", 10) }
    }

    /** Each service's recorded answer, with the config and text it answers. */
    private val answers: List<Triple<String, TranslationConfig, Pair<String, JsonElement>>> = listOf(
        Triple("DeepL", deepl, two to J.parse("""{"translations":[{"detected_source_language":"DE","text":"Hello world"},{"detected_source_language":"DE","text":"Look"}]}""").raw!!),
        Triple("LibreTranslate, one text", libre, one to J.parse("""{"translatedText":"Hello world","detectedLanguage":{"confidence":90,"language":"de"}}""").raw!!),
        Triple(
            "LibreTranslate, two texts", libre,
            two to J.parse("""{"translatedText":["Hello world","Look"],"detectedLanguage":[{"confidence":90,"language":"de"},{"language":"de"}],"alternatives":[]}""").raw!!,
        ),
        Triple("an AI, one text", viaAi, one to completion(JsonPrimitive("Hello world"))),
        Triple("an AI, two texts", viaAi, two to completion(JsonPrimitive("""Here: ["Hello world","Look"]"""))),
        Triple("an AI, in parts", viaAi, one to completion(JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", "Hello") }, buildJsonObject { put("type", "image") })))),
        Triple("an AI, as a completion", viaAi, one to J.parse("""{"choices":[{"text":"Hello world"}]}""").raw!!),
    )

    private fun survival(name: String, millis: Long = 5_000) = Survival(name, millis) { it is TranslationException }

    /** A server that answers [body] with [code] to a translation, and [languages] to its list. */
    private fun server(body: String, code: Int = 200, languages: String = libreLanguages, type: String = "application/json") = FakeHttp { asked ->
        if (asked.url.encodedPath.endsWith("/languages")) response(200, languages) else response(code, body, mapOf("content-type" to type))
    }

    private fun translate(config: TranslationConfig, text: String, http: FakeHttp): Translated = runBlocking { Translator(http).translate(text, config, "en") }

    @Test
    fun eachServicesAnswerSurvivesAnyChange() {
        answers.forEach { (name, config, recorded) ->
            val (text, answer) = recorded
            assertTrue(translate(config, text, server(answer.toString())).text.isNotBlank(), "$name translates as recorded")
            val survival = survival(name)
            JsonMutants.of(answer).forEach { mutant -> survival.case(mutant.toString()) { translate(config, text, server(mutant.apply(answer).toString())) } }
            survival.check()
        }
    }

    @Test
    fun anAisListOfTranslationsSurvivesAnyChange() {
        val list = J.parse("""["Hello world","Look"]""").raw!!
        val survival = survival("an AI's list")
        JsonMutants.of(list).forEach { mutant ->
            survival.case(mutant.toString()) { translate(viaAi, two, server(completion(JsonPrimitive("Sure! ${mutant.apply(list)} Done.")).toString())) }
        }
        listOf("[", "]", "][", "[[[[", "[" + "[".repeat(100_000), "[\"a\",", "[\"a\"] [\"b\"]", "[1,2]", "[null,null]", "[\"\",\" \"]").forEach { reply ->
            survival.case("a reply of ${Survival.short(reply, 40)}") { translate(viaAi, two, server(completion(JsonPrimitive(reply)).toString())) }
        }
        survival.check()
    }

    @Test
    fun theLanguageListsSurviveAnyChange() {
        listOf(libre to libreLanguages, deepl to deeplLanguages).forEach { (config, languages) ->
            val list = J.parse(languages).raw!!
            val survival = survival("${config.service}'s languages")
            JsonMutants.of(list).forEach { mutant ->
                survival.case(mutant.toString()) {
                    val changed = mutant.apply(list).toString()
                    runBlocking { Translator(server("", languages = changed)).languages(config) }
                    if (config == libre) translate(libre, one, server(answers[1].third.second.toString(), languages = changed))
                }
            }
            survival.check()
        }
    }

    @Test
    fun anyStatusWithABodyThatIsNoJsonIsAFailureThatSaysWhy() {
        val bodies = listOf(
            "", " ", "null", "[]", "{}", "\"text\"", "0", "<html><head><title>502 Bad Gateway</title></head><body><h1>Bad Gateway</h1></body></html>",
            "<!DOCTYPE html><html><body>" + "<div>".repeat(50_000) + "language not supported, api key", "{\"error\":{\"message\":\"Invalid API key\"}}",
            "{\"message\":\"Quota exceeded\"}", "\u0000".repeat(1_000), "�\ud800", "{" + "\"a\":{".repeat(50_000), "[" .repeat(100_000),
            "x".repeat(5_000_000), "{\"translations\":" + "[".repeat(10_000),
        )
        val statuses = listOf(200, 201, 204, 301, 400, 401, 403, 404, 413, 429, 456, 500, 502, 503, -1, 999)
        val survival = survival("statuses and bodies", millis = 20_000)
        listOf(libre, deepl, viaAi).forEach { config ->
            statuses.forEach { status ->
                bodies.forEach { body ->
                    survival.case("${config.service} $status ${Survival.short(body, 40)}") {
                        translate(config, two, server(body, status, languages = body, type = "text/html"))
                        if (config != viaAi) runBlocking { Translator(server(body, status, languages = body)).languages(config) }
                    }
                }
            }
        }
        survival.check()
    }

    @Test
    fun theKeptSettingSurvivesAnyChange() {
        val kept = J.parse(TranslationConfig(TranslationService.LIBRE, "https://lt.example.org/v2", target = "pt_BR").toJson()).raw!!
        val odd = listOf(
            "", " ", "x", "-", "_", "en-", "en__US", "zh-Hant-TW", "ab" + "-aa".repeat(5_000), "ab" + "_a1b2".repeat(3_000), "😀", "\u0000",
            "https://[::1", "https://lt.example.org:99999999999", "https://user@lt.example.org", "javascript:alert(1)", "https://lt.example.org/" + "a/".repeat(5_000),
            "https://lt.example.org/?q#f", "lt.example.org", "https://例え.テスト/",
        )
        val survival = survival("the kept setting")
        fun use(config: TranslationConfig) {
            config.isValid
            config.url()
            config.url("languages")
            config.translatorName
            config.fingerprint("text", config.target)
            config.language(config.target)
            TranslationConfig.read(config.toJson(), config.apiKey, config.ai)
        }
        JsonMutants.of(kept).forEach { mutant -> survival.case(mutant.toString()) { use(TranslationConfig.read(mutant.apply(kept).toString(), "key:fx", ai)) } }
        TranslationService.entries.forEach { service ->
            odd.forEach { value ->
                survival.case("$service with ${Survival.short(value, 40)} everywhere") {
                    use(TranslationConfig(service, value, value, value, AiConfig(value, value, value)))
                    use(TranslationConfig.read("""{"version":1,"provider":"${service.stored}","endpoint":${JsonPrimitive(value)},"target":${JsonPrimitive(value)}}""", value, ai))
                }
            }
        }
        survival.check()
    }

    @Test
    fun theKeptTranslationsSurviveAnyChangeToTheirFile() {
        val file = J.parse("""{"version":1,"entries":{"k":{"value":"{\"text\":\"Hello\",\"source\":\"de\",\"by\":\"DeepL\"}","until":9999999999999},"old":{"value":"x","until":1}}}""").raw!!
        val survival = survival("the kept translations")
        JsonMutants.of(file).forEach { mutant ->
            survival.case(mutant.toString()) {
                runBlocking {
                    val kept = KeptTranslations(load = { mutant.apply(file).toString() }, save = {})
                    kept.read("k")
                    Translator(server(answers[1].third.second.toString()), kept).translate(one, libre, "en")
                    kept.write("k", "v", Long.MAX_VALUE)
                    kept.clear()
                }
            }
        }
        survival.check()
    }

    /** The translation the cache hands back for the text asked, reshaped: it is read, or the server asked again, never a throw. */
    @Test
    fun aCachedTranslationSurvivesAnyChange() {
        val cached = J.parse("""{"text":"Hello world","source":"de","by":"DeepL"}""").raw!!
        val survival = survival("a cached translation")
        JsonMutants.of(cached).forEach { mutant ->
            survival.case(mutant.toString()) {
                val cache = object : TranslationCache {
                    override suspend fun read(key: String) = mutant.apply(cached).toString()

                    override suspend fun write(key: String, value: String, ttlMillis: Long) = Unit
                }
                runBlocking { Translator(server(answers[1].third.second.toString()), cache).translate(one, libre, "en") }
            }
        }
        survival.check()
    }

    /** A server that answers each text it is sent with that text: a translation that changes nothing. */
    private fun echo(service: TranslationService) = FakeHttp { asked ->
        if (asked.url.encodedPath.endsWith("/languages")) return@FakeHttp response(200, libreLanguages)
        val body = J.parse(asked.body.orEmpty())
        when (service) {
            TranslationService.DEEPL -> response(200, buildJsonObject { putJsonArray("translations") { body["text"].list.forEach { add(buildJsonObject { put("text", it.string) }) } } }.toString())
            else -> response(200, buildJsonObject { put("translatedText", body["q"].raw ?: JsonPrimitive("")) }.toString())
        }
    }

    @Test
    fun textThatBreaksTextReadersIsCutAndJoinedBackWhole() {
        val survival = survival("hostile text", millis = 20_000)
        HostileText.all.forEach { (name, text) ->
            listOf(1, 2, 3, 7, TranslationPieces.CHUNK).forEach { max ->
                survival.case("$name in pieces of $max") {
                    val pieces = TranslationPieces.of(text, max)
                    assertEquals(text, pieces.joinToString("") { it.text }, "the pieces join to the text")
                    assertTrue(pieces.all { it.text.isNotEmpty() && (!it.translate || it.text.length <= max) }, "every piece is of at most $max")
                }
            }
            listOf(libre, deepl).forEach { config ->
                survival.case("$name through ${config.service}") {
                    val translated = runBlocking { Translator(echo(config.service)).translate(text, config, "en") }
                    assertEquals(text, translated.text, "a translation that changes nothing gives the text back")
                }
            }
        }
        survival.check()
    }

    @Test
    fun languageCodesOfAnyShapeAreNamed() {
        val survival = survival("language codes")
        (HostileText.all.map { it.second } + listOf("_", "-", "__", "zh-", "-zh", "pt_BR_br", "nb_NO", "en-GB-oxendict", "zh_Hant")).forEach { code ->
            survival.case("code ${Survival.short(code, 40)}") {
                TranslationLanguages.deepl(code)
                TranslationLanguages.libre(code)
                TranslationLanguages.name(code)
                TranslationLanguages.plain(code)
                XTranslator.target(code, code)
                XTranslator.target(null, code)
                XTranslator.offers(code, code)
                XTranslator.cacheKey(code, code, code)
                XTranslator.decodeCached(code)
            }
        }
        survival.check()
    }
}
