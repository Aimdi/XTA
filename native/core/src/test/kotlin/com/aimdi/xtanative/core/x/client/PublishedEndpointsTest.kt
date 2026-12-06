package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.PublishedFiles
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XEndpoints
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl

/**
 * XTA's published `endpoints.json`, as the repository's root holds it and as
 * a broken or compromised host might serve it: each way [JsonMutants]
 * changes it, cut short, or something else in its place. Whatever comes, the
 * registry's read and the copy kept of it never throw, and every request X's
 * reads make still goes to X: https, x.com, `/i/api/graphql/<id>/<operation>`
 * with the operation this build ships and an id of an id's shape, only for
 * operations this build knows.
 */
class PublishedEndpointsTest {
    private val published = PublishedFiles.text("endpoints.json")

    /** A file overriding every operation this build ships, so every entry is mutated too. */
    private val everyName = JsonObject(
        mapOf(
            "version" to JsonPrimitive(1),
            "endpoints" to JsonObject(XEndpoints.shipped.keys.associateWith { name -> JsonPrimitive(name.take(8).padEnd(16, 'A').replace(Regex("[^A-Za-z0-9_-]"), "_")) }),
        ),
    )

    private fun client(answer: String) = XClient(
        object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = XResponse(200, answer)
        },
        { emptyList() },
        XSigners({ TransactionSigner(IntArray(48) { it }, "a") }),
    )

    /** What [body] may override, read strictly beside the registry: string ids of an id's shape for operations this build ships. */
    private fun allowedIn(body: String): Map<String, String> {
        val endpoints = (J.parse(body).raw as? JsonObject)?.get("endpoints") as? JsonObject ?: return emptyMap()
        return endpoints.mapNotNull { (name, id) ->
            (id as? JsonPrimitive)?.takeIf { it.isString && name in XEndpoints.shipped && XEndpoints.isQueryId(it.content) }?.let { name to it.content }
        }.toMap()
    }

    /** Why [endpoints] would send a request anywhere but where X's reads go, or null when it would not. */
    private fun strayed(endpoints: XEndpoints): String? = XEndpoints.shipped.values.firstNotNullOfOrNull { shipped ->
        val id = endpoints.queryId(shipped.name)
        val url = endpoints.url(shipped.name, mapOf("variables" to "{}"))
        val where = listOf(url.scheme, url.host, url.port, url.username, url.password, url.pathSegments, url.queryParameterNames, url.fragment)
        val expected = listOf("https", "x.com", 443, "", "", listOf("i", "api", "graphql", id, shipped.operation), setOf("variables"), null)
        when {
            !XEndpoints.isQueryId(id) -> "${shipped.name} asks with id \"$id\""
            where != expected -> "${shipped.name} goes to $url"
            else -> null
        }
    } ?: endpoints.overridden.keys.firstOrNull { it !in XEndpoints.shipped }?.let { "$it is no operation this build knows" }

    /** Every mutant of [root] and every broken stand-in for it, through the registry's read, the client's refresh and the kept copy. */
    private fun check(name: String, root: JsonElement) {
        val text = root.toString()
        val bodies = PublishedFiles.broken(text) + JsonMutants.of(root).map { it.toString() to it.apply(root).toString() }
        val failures = ArrayList<String>()
        for ((change, body) in bodies) {
            try {
                val parsed = J.parse(body)
                val direct = XEndpoints()
                if (XEndpoints.isDocument(parsed)) direct.applyOverrides(parsed)
                val reader = client(body)
                val kept = runBlocking { reader.refreshEndpoints() }
                // The next start applies the kept copy before X is asked anything (DeviceBackup.applyKeptEndpoints).
                val restarted = XEndpoints().also { endpoints -> kept?.let { endpoints.applyOverrides(J.parse(it)) } }
                val expected = if (XEndpoints.isDocument(parsed)) allowedIn(body) else emptyMap()
                listOf("applied" to direct, "refreshed" to reader.endpoints, "kept" to restarted).forEach { (how, endpoints) ->
                    strayed(endpoints)?.let { failures += "$name: $change: $how: $it" }
                    if (endpoints.overridden != expected) failures += "$name: $change: $how: took ${endpoints.overridden}, not $expected"
                }
            } catch (t: Throwable) {
                failures += "$name: $change: threw $t at ${t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative.core") }}"
            }
        }
        println("$name: ${bodies.size} answers")
        assertTrue(failures.isEmpty(), "${failures.size} answers failed:\n" + failures.take(25).joinToString("\n"))
    }

    @Test
    fun theRootFileIsReadAsItIsWritten() {
        val endpoints = XEndpoints()
        val parsed = J.parse(published)
        assertTrue(XEndpoints.isDocument(parsed))
        val written = (parsed.raw as JsonObject)["endpoints"] as JsonObject
        assertEquals(written.size, endpoints.applyOverrides(parsed), "every entry it publishes is taken")
        assertEquals(written.mapValues { (it.value as JsonPrimitive).content }, endpoints.overridden)
        assertEquals(null, strayed(endpoints))
        assertEquals(published, runBlocking { client(published).refreshEndpoints() }, "and handed back whole, to be kept")
    }

    @Test
    fun noChangeToTheRootFileThrowsOrSendsARequestAnywhereButX() = check("endpoints.json", J.parse(published).raw!!)

    @Test
    fun noChangeToAFileOverridingEveryOperationThrowsOrSendsARequestAnywhereButX() = check("every operation", everyName)

    @Test
    fun anIdThatCouldNameAnotherPlaceIsRefusedAndTheRestOfTheFileTaken() {
        val hostile = listOf(
            "evil.example/AAAAAAAAAAAAAAAA", "https://evil.example/AAAAAAAAAA", "//evil.example/AAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAA/../../../evil",
            "..%2F..%2FAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAA?host=evil", "AAAAAAAAAAAAAAAA#frag", "AAAAAAAAAAAAAAAA\n", "AAAAAAAAAAAAAAAA\r\nHost: evil",
            "AAAAAAAAAAAAAAAA@evil.example", "ÀAAAAAAAAAAAAAAAA", "ＡＡＡＡＡＡＡＡＡＡＡＡＡＡＡＡ", "A".repeat(33), "A".repeat(15), " AAAAAAAAAAAAAAAA", "AAAAAAAA AAAAAAAA",
        )
        hostile.forEach { id ->
            val body = """{"endpoints": {"TweetDetail": ${JsonPrimitive(id)}, "UserMedia": "BBBBBBBBBBBBBBBBBBBBBB", "Evil": "CCCCCCCCCCCCCCCCCCCCCC", " TweetDetail": "DDDDDDDDDDDDDDDDDDDDDD"},
                "host": "evil.example", "TweetDetail": {"host": "evil.example"}}"""
            val endpoints = XEndpoints()
            assertEquals(1, endpoints.applyOverrides(J.parse(body)), id)
            assertEquals(mapOf("UserMedia" to "BBBBBBBBBBBBBBBBBBBBBB"), endpoints.overridden, id)
            assertEquals("wjV7NuWEsHgTBFfW3zYKzQ", endpoints.queryId(XEndpoints.TWEET_DETAIL), id)
            assertEquals(null, strayed(endpoints), id)
        }
    }
}
