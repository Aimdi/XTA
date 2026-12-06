package com.aimdi.xtanative.store.offline

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.store.Mutated
import com.aimdi.xtanative.store.saved.json
import java.io.IOException
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The offline library's manifest and the articles it keeps, which a crash
 * or a newer build may have left in any shape: every mutant reads as the
 * copies it still names whole (a damaged row refused, the rest kept), and
 * only a manifest this build cannot read at all shows as a storage error.
 */
class OfflineMutantsTest {
    private val article = OfflineArticle(
        id = "rss:1",
        title = "A title",
        source = "Example",
        bodyHtml = """<p>Hello <img src="https://example.com/a.png"> <img data-src="/b.png"></p>""",
        payload = json("""{"kind":"rss","imageUrl":"https://example.com/c.png","item":{"guid":"1"}}""") as JsonObject,
        url = "https://example.com/post",
    )
    private val articleText = article.toJson().toString()

    @Test
    fun everyMutantOfTheManifestReadsAsTheCopiesItNames() = Mutated.assertNoCrashes(
        Mutated.run("manifest.json", manifest(articleText.toByteArray().size.toLong()), cap = Mutated.ON_DISK) { text -> library(text, articleText) },
    )

    @Test
    fun everyMutantOfAKeptArticleReadsAsTheArticleOrAsNone() = Mutated.assertNoCrashes(
        Mutated.run("article.json", articleText, cap = Mutated.ON_DISK) { text ->
            OfflineArticle.fromJson(J.parse(text))?.let { it.kind; articleImageSources(it) }
            library(manifest(text.toByteArray().size.toLong()), text)
        },
    )

    /** A manifest naming the article (of [articleBytes]) and the pictures of a saved post, both whole on the disk. */
    private fun manifest(articleBytes: Long): String = buildJsonObject {
        put("version", 1)
        put(
            "entries",
            JsonArray(
                listOf(
                    OfflineEntry(article.id, ARTICLE_DIR, article.title, article.source, OfflineKind.ARTICLE, 1, listOf(OfflineFile("media-0", "https://example.com/a.png", "image/png", 3)), 10, article.url, articleBytes).toJson(),
                    OfflineEntry("saved:99", MEDIA_DIR, "A post", "someone", OfflineKind.MEDIA, 2, listOf(OfflineFile("media-0", "https://pbs.twimg.com/a.jpg", "image/jpeg", 3)), 20, sensitive = true).toJson(),
                ),
            ),
        )
    }.toString()

    /** The library as [manifest] and [articleText] leave it, read as its screens and the article reader read it. */
    private fun library(manifest: String, articleText: String) = Mutated.inFreshDir { dir ->
        Mutated.place(dir, "offline/manifest.json", manifest)
        Mutated.place(dir, "offline/$ARTICLE_DIR/article.json", articleText)
        Mutated.place(dir, "offline/$ARTICLE_DIR/media-0", "abc")
        Mutated.place(dir, "offline/$MEDIA_DIR/media-0", "abc")
        runBlocking {
            val store = OfflineStore(dir, { _, _ -> throw IOException("offline") })
            store.load()
            val state = store.state.value
            if (state.storageError && readable(manifest)) error("a manifest this build reads showed as a storage error")
            state.bytes
            state.entries.forEach { entry ->
                entry.availability
                entry.files.forEach { store.mediaFile(entry, it) }
            }
            store.article(article.id, article.url)
            store.articleImages(article.id)
            store.renderArticle(article.id, "<html><body><img src=\"https://example.com/a.png\"></body></html>")
            store.remove("saved:99")
        }
    }

    /** What the store itself refuses whole, as [OfflineStore] does: another version, no list of entries, or one too big or too long. */
    private fun readable(manifest: String): Boolean {
        val root = J.parse(manifest)
        return root["version"].int == 1 && root["entries"].raw is JsonArray && root["entries"].list.size <= OfflineStore.MAX_ITEMS
    }

    private companion object {
        val ARTICLE_DIR = "a".repeat(64) + "-1"
        val MEDIA_DIR = "b".repeat(64) + "-2"
    }
}
