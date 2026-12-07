package com.aimdi.xtanative.networks.websources

import com.aimdi.xtanative.core.x.http.OkHttpXHttp
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.live.Unserved
import com.aimdi.xtanative.networks.live.inconclusive
import com.aimdi.xtanative.networks.live.noteInconclusive
import com.aimdi.xtanative.networks.live.served
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue

/**
 * Every published web source read live, as XTA's
 * test/live/web_sources_smoke_test.dart reads them: the first page of every
 * list, the search when a query is named for the source, and the full text
 * of the first post when the source says where it is. A list that brings no
 * posts fails it: the site changed, and the source's file needs a new rule.
 * A site that does not serve a read (a rate limit, an outage or challenge
 * page, no answer: [Unserved]) is no such sign: its list is logged as
 * inconclusive, and when no list at all was served, the test is.
 *
 * The sources are this checkout's `sources.json` and `sources/` when the test
 * runs inside XTA's repository, else the published list. Skipped unless
 * RUN_LIVE=true.
 */
class WebSourcesLiveTest {
    private val queries = mapOf("devto" to "flutter", "lemmy-world" to "linux", "nasa-images" to "mars")

    @Test
    fun everyPublishedWebSourceBringsPosts() = runBlocking {
        assumeTrue(System.getenv("RUN_LIVE") == "true", "Set RUN_LIVE=true to read the live sites")
        val client = WebSourceClient(OkHttpXHttp())

        val checks = served("the published web sources", "their list") { sources(client) }.flatMap { (id, file) ->
            when (file) {
                is WebSourceFile.Read -> check(client, file.source)
                is WebSourceFile.Refused -> listOf(Check.Problem("$id: refused, ${file.refusal} ${file.detail}"))
            }
        }
        val unserved = checks.filterIsInstance<Check.NotServed>()
        unserved.forEach { noteInconclusive("web sources: ${it.what}") }
        if (checks.isNotEmpty() && unserved.size == checks.size) inconclusive("no web source served a list: ${unserved.joinToString("; ") { it.what }}")

        val problems = checks.filterIsInstance<Check.Problem>().map { it.what }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    /** What one list's read said: posts, a sign the site changed, or nothing, as the site did not serve it. */
    private sealed interface Check {
        data object Read : Check

        data class Problem(val what: String) : Check

        data class NotServed(val what: String) : Check
    }

    private suspend fun sources(client: WebSourceClient): List<Pair<String, WebSourceFile>> {
        val checkout = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }
            .take(4).map { File(it, "sources.json") }.firstOrNull { it.isFile && File(it.parentFile, "sources").isDirectory }
            ?: return client.catalogue().map { it.id to client.sourceFile(it.url) }
        return WebSourceCatalogue.parse(checkout.readText(), WebSourceCatalogue.DEFAULT_URL).map { listing ->
            listing.id to WebSources.read(File(checkout.parentFile, listing.url.encodedPath.substringAfter("/HEAD/")).readText())
        }
    }

    private suspend fun check(client: WebSourceClient, source: WebSourceDefinition): List<Check> {
        val lists = source.feeds + listOfNotNull(source.search?.takeIf { source.id in queries })
        return lists.flatMap { list ->
            val name = "${source.id}/${list.id}"
            read(name) {
                val page = client.list(source, list, query = queries[source.id])
                val first = page.items.firstOrNull()
                println(
                    "LIVE $name: ${page.items.size} posts, next ${page.next != null}; first: ${first?.title ?: first?.text} | " +
                        "${first?.link} | ${first?.date} | ${first?.author} | score ${first?.score} | comments ${first?.comments} | pictures ${first?.pictures?.size}",
                )
                when {
                    first == null -> listOf(Check.Problem("$name: no posts"))
                    list == source.feeds.first() -> listOf(Check.Read) + read("${source.id} article") { article(client, source, first) }
                    else -> listOf(Check.Read)
                }
            }
        }
    }

    /** [checks]' outcome, or what its failure says: nothing served ([Unserved]), or a sign the site or its rule changed. */
    private suspend fun read(name: String, checks: suspend () -> List<Check>): List<Check> = try {
        checks()
    } catch (failure: Exception) {
        val unserved = Unserved.reason(failure)
        when {
            unserved != null -> listOf(Check.NotServed("$name: $unserved"))
            failure is NetworkRequestException -> listOf(Check.Problem("$name: answered ${failure.code}"))
            failure is WebSourceLimitException -> listOf(Check.Problem("$name: $failure"))
            else -> throw failure
        }
    }

    private suspend fun article(client: WebSourceClient, source: WebSourceDefinition, item: WebSourceItem): List<Check> {
        val article = source.article ?: return emptyList()
        val url = WebSourcePages.articleUrl(article, item) ?: return listOf(Check.Problem("${source.id}: no article address for ${item.id}"))
        val html = WebSourcePages.articleHtml(article, client.page(source, url, article.type))
        println("LIVE ${source.id} article: ${html?.length ?: 0} characters")
        return if (html.isNullOrEmpty()) listOf(Check.Problem("${source.id}: the article rule found no text")) else emptyList()
    }
}
