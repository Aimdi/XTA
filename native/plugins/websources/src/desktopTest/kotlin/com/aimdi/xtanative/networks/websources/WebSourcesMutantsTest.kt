package com.aimdi.xtanative.networks.websources

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import com.aimdi.xtanative.networks.websources.WebSourceFixtures.source
import com.aimdi.xtanative.networks.websources.WebSourceFixtures.text
import java.time.Instant
import kotlin.test.Test
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * What a web source reads, reshaped one field at a time ([JsonMutants]):
 * the published list, each source file, and the pages a JSON source reads.
 * A field removed, null or of another type reads as what is left, as a
 * refused file, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 */
class WebSourcesMutantsTest {
    private val files = listOf("lemmy.json", "lobsters.json", "nasa.json", "tildes.json") +
        listOf("devto.json", "lemmy-world.json", "lobsters.json", "nasa-images.json", "tildes.json").map { "published/sources/$it" }

    /** [body], a page of [definition]'s first list, read as that list reads it. */
    private fun readPage(definition: WebSourceDefinition, body: String) {
        val list = definition.feeds.firstOrNull() ?: return
        val url = WebSourcePages.listUrl(list, query = "dart") ?: return
        WebSourcePages.read(definition, list, body, url, page = 1, query = "dart")
    }

    @Test
    fun thePublishedListReshapedNeverCrashes() {
        JsonMutants.assertReads(text("published/sources.json")) { WebSourceCatalogue.parse(it, "https://raw.githubusercontent.com/Aimdi/XTA/HEAD/".toHttpUrl()) }
    }

    @Test
    fun aSourceFileReshapedIsReadOrRefusedNeverACrash() {
        files.forEach { name -> JsonMutants.assertReads(text(name)) { WebSources.read(it) } }
    }

    @Test
    fun theInstalledSourcesAndFollowedListsReshapedNeverCrash() {
        val lemmy = source(WebSourceFixtures.posts())
        val installed = WebSourcesInstalled.installed(emptyList(), lemmy, "https://raw.githubusercontent.com/Aimdi/XTA/HEAD/sources/lemmy-world.json")
        JsonMutants.assertReads(WebSourcesInstalled.encode(installed), { false }) { text ->
            WebSourcesInstalled.decode(text).forEach { WebSourcesInstalled.agreed(listOf(it), it.source.id) }
        }
        val follows = WebSourceFollows.followed(emptyList(), lemmy, lemmy.feeds.first(), Instant.parse("2026-11-01T10:00:00Z"))
        JsonMutants.assertReads(WebSourceFollows.encode(follows), { false }) { text ->
            WebSourceFollows.decode(text).forEach { listOf(it.sourceId, it.listId, it.listName, it.iconUrl, it.createdAt, it.subscriptionId) }
        }
    }

    @Test
    fun aJsonArticleReshapedNeverCrashes() {
        val article = source(WebSourceFixtures.posts()).article!!
        val answer = """{"post_view": {"post": {"id": 7, "name": "A post", "body": "<p>Full</p>", "url": null}, "counts": {"comments": 3}}}"""
        JsonMutants.assertReads(answer) { WebSourcePages.articleHtml(article, it) }
    }

    @Test
    fun aJsonListsPageReshapedNeverCrashes() {
        JsonMutants.assertReads(text("lobsters_page.json")) { readPage(source(WebSourceFixtures.links()), it) }
        JsonMutants.assertReads(text("lemmy_page.json")) { readPage(source(WebSourceFixtures.posts()), it) }
    }

    @Test
    fun aSourceFileReshapedReadsItsPageWithoutACrash() {
        mapOf("lemmy.json" to "lemmy_page.json", "lobsters.json" to "lobsters_page.json").forEach { (file, page) ->
            JsonMutants.assertReads(text(file)) { json -> (WebSources.read(json) as? WebSourceFile.Read)?.let { readPage(it.source, text(page)) } }
        }
    }
}
