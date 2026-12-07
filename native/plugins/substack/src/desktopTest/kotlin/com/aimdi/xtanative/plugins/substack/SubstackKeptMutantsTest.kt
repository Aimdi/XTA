package com.aimdi.xtanative.plugins.substack

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.substack.SubstackArticleCache
import com.aimdi.xtanative.networks.substack.SubstackFeedMemory
import com.aimdi.xtanative.networks.substack.SubstackHighlights
import com.aimdi.xtanative.networks.substack.SubstackKept
import com.aimdi.xtanative.networks.substack.SubstackPost
import com.aimdi.xtanative.networks.substack.SubstackPostJson
import com.aimdi.xtanative.networks.substack.SubstackPostShelf
import com.aimdi.xtanative.networks.substack.SubstackPublication
import com.aimdi.xtanative.networks.substack.SubstackReadMarks
import com.aimdi.xtanative.networks.substack.SubstackRememberedPage
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.SettingsStore
import com.aimdi.xtanative.store.settings.SubstackPrefs
import com.aimdi.xtanative.ui.plugins.PluginPostArchive
import com.aimdi.xtanative.ui.plugins.PluginSettings
import java.nio.file.Files
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * What the plugin keeps on the device as JSON (liked and saved posts, read
 * marks, highlights, the feed as it last stood, the follows and the ones XTA
 * kept in a preference, the kept article bodies with their index, a post in
 * the offline library and Saved's record of one) reshaped one field at a time ([JsonMutants]): a
 * file damaged, written by another version or restored from a backup reads
 * as what is left or as nothing kept, never a throw. Every fixture is what
 * the plugin's own writer keeps.
 */
class SubstackKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val astral = SubstackPublication("astral", "https://astral.substack.com", "Astral", "On the stars", "https://cdn.example/logo.png")

    private val post = SubstackPost(
        id = "1001", title = "On reading", slug = "on-reading", publicationBaseUrl = astral.baseUrl, publicationName = astral.name,
        subtitle = "A subtitle", description = "What it is about", postDate = "2026-11-01T10:00:00.000Z", canonicalUrl = "https://astral.substack.com/p/on-reading",
        coverImage = "https://cdn.example/cover.jpg", bodyHtml = "<p>The body</p>", audience = "everyone", authorName = "Ada", type = "podcast",
        hasVideoUpload = true, audioUrl = "https://cdn.example/episode.mp3", reactionCount = 12, commentCount = 3, wordCount = 900,
    )
    private val posts = listOf(post, post.copy(id = "1002", slug = "second", title = "Second", audience = "only_paid", bodyHtml = null))

    /** A text held in memory, as a preference or a file holds one. */
    private class Held(var text: String?) : SubstackKept {
        override suspend fun read(): String? = text

        override suspend fun write(text: String) {
            this.text = text
        }
    }

    @Test
    fun keptPostsAndReadMarksReshapedNeverCrash() {
        JsonMutants.assertReads(SubstackPostJson.listText(posts), never) { text ->
            runBlocking { SubstackPostShelf(Held(text), SubstackPostShelf.SAVES).apply { load() }.toggle(post) }
        }
        val marks = Held(null).also { runBlocking { SubstackReadMarks(it).markRead(posts) } }.text!!
        JsonMutants.assertReads(marks, never) { text -> runBlocking { SubstackReadMarks(Held(text)).apply { load() }.markUnread(post) } }
    }

    @Test
    fun theHighlightsReshapedNeverCrash() {
        val kept = Held(null).also {
            runBlocking { SubstackHighlights(it).apply { add(posts[0], listOf("a first quote", "a second")); add(posts[1], listOf("another")) } }
        }.text!!
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                val highlights = SubstackHighlights(Held(text)).apply { load() }
                SubstackHighlights.markdown(post, highlights.of(post))
                highlights.add(post, listOf("one more"))
                highlights.remove(post, "a first quote")
            }
        }
    }

    @Test
    fun theFeedAsItLastStoodReshapedNeverCrashes() {
        val pages = mapOf("https://astral.substack.com" to SubstackRememberedPage(1_793_527_200_000, posts), "https://field.example" to SubstackRememberedPage(1_793_530_800_000, emptyList()))
        JsonMutants.assertReads(SubstackFeedMemory.encode(pages), never) { SubstackFeedMemory.decode(it) }
    }

    @Test
    fun theFollowsAndTheOnesXtaKeptInAPreferenceReshapedNeverCrash() = runBlocking {
        val store = StoreDir(Files.createTempDirectory("substack-follow-mutants").toFile())
        val app = SettingsStore(store).also { it.load() }
        val settings = PluginSettings("substack", app.state) { change -> app.update(change) }
        val file = store.file("follows.json")
        SubstackFollowStore(file, settings).apply {
            follow(astral)
            follow(SubstackPublication("field", "https://www.field.example", "Field Notes"))
        }
        JsonMutants.assertReads(file.read()!!, never) { text ->
            runBlocking {
                file.write(text)
                SubstackFollowStore(file, settings).apply { load() }.refresh(astral.copy(name = "Astral Codex"))
                SubstackFollowStore(file, settings).import(text)
            }
        }
        val legacy = """[{"subdomain":"astral","baseUrl":"https://astral.substack.com","name":"Astral","description":"On the stars","logoUrl":"https://cdn.example/logo.png"}]"""
        JsonMutants.assertReads(legacy, never) { text ->
            runBlocking {
                file.delete()
                settings.set(SubstackPrefs.publications, text)
                SubstackFollowStore(file, settings).load()
            }
        }
        Unit
    }

    @Test
    fun aKeptArticleAndTheCachesIndexReshapedNeverCrash() = runBlocking {
        val store = StoreDir(Files.createTempDirectory("substack-cache-mutants").toFile())
        val files = PluginFiles(store)
        fun cache() = SubstackArticleCache(files, clock = { 1_793_527_200_000 })
        cache().put(post)
        cache().put(posts[1].copy(bodyHtml = "<p>Second</p>"))
        val index = "articles/index.json"
        val article = store.root.resolve("articles").list()!!.filter { it != "index.json" }.map { "articles/$it" }
            .first { J.parse(files.read(it).orEmpty())["slug"].string == post.slug }
        val (indexText, articleText) = files.read(index)!! to files.read(article)!!
        JsonMutants.assertReads(indexText, never) { text ->
            runBlocking {
                files.write(index, text)
                cache().get(astral, post.slug)
                cache().put(post)
                files.write(article, articleText)
            }
        }
        files.write(index, indexText)
        JsonMutants.assertReads(articleText, never) { text ->
            runBlocking {
                files.write(article, text)
                cache().get(astral, post.slug)
            }
        }
        Unit
    }

    @Test
    fun aPostInTheOfflineLibraryReshapedNeverCrashes() {
        val article = SubstackOffline.articleOf(post)
        JsonMutants.assertReads(article.payload.toString(), never) { text ->
            (J.parse(text).raw as? JsonObject)?.let { SubstackOffline.postOf(article.copy(payload = it)) }
        }
    }

    @Test
    fun savedsRecordOfAPostReshapedNeverCrashes() {
        JsonMutants.assertReads(SubstackShared.archive(post).content.toString(), never) { text ->
            J.parse(text).raw?.let { PluginPostArchive.ofLink(it, SubstackShared.SOURCE) }?.let(SubstackShared::saved)
        }
    }
}
