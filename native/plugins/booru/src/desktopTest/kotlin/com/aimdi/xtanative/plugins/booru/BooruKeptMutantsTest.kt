package com.aimdi.xtanative.plugins.booru

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.booru.BooruEngine
import com.aimdi.xtanative.networks.booru.BooruImageVariant
import com.aimdi.xtanative.networks.booru.BooruPost
import com.aimdi.xtanative.networks.booru.BooruPreset
import com.aimdi.xtanative.networks.booru.BooruPresets
import com.aimdi.xtanative.networks.booru.BooruRating
import com.aimdi.xtanative.networks.booru.BooruTagCategory
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.BooruPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.PluginPostArchive
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (the sites added and what each
 * site kept, the blacklist, the followed tags, a feed's kept first page, Saved's
 * record of a post and what was seen of Following) reshaped one field at a time ([JsonMutants]):
 * a file damaged, written by another version or restored from a backup reads
 * as what is left or as nothing kept, never a throw. Every fixture is what
 * the plugin's own writer keeps.
 */
class BooruKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-01T10:00:00Z")
    private val own = BooruPreset("", "My booru", BooruEngine.MOEBOORU, "https://booru.example")

    private val post = BooruPost(
        id = "9001", host = "https://danbooru.donmai.us", engine = BooruEngine.DANBOORU, tags = listOf("1girl", "cat", "artist_name"), rating = BooruRating.SENSITIVE,
        score = 12, width = 1200, height = 1600, previewUrl = "https://cdn.example/preview.jpg", sampleUrl = "https://cdn.example/sample.jpg",
        fileUrl = "https://cdn.example/file.png", fileExt = "png", source = "https://www.pixiv.net/artworks/1", createdAt = at, updatedAt = at.plusSeconds(60),
        tagCategories = mapOf("artist_name" to BooruTagCategory.ARTIST, "cat" to BooruTagCategory.GENERAL), fileSize = 2_000_000, md5 = "abcdef0123456789",
        favCount = 30, upScore = 14, downScore = 2, parentId = "9000", hasChildren = true, uploader = "someone",
        variants = listOf(BooruImageVariant("https://cdn.example/360.jpg", 360), BooruImageVariant("https://cdn.example/720.jpg", 720)),
    )
    private val posts = listOf(post, post.copy(id = "9002", rating = null, score = null, variants = emptyList(), tagCategories = emptyMap()))

    @Test
    fun theSitesAddedReshapedNeverCrash() {
        val added = BooruSites.withCustom(BooruSites.withCustom(Settings(), own), BooruPreset("custom:other", "Other", BooruEngine.GELBOORU_V2, "https://other.example"))
        JsonMutants.assertReads(added[BooruPrefs.customSites], never) { text ->
            val kept = added.with(BooruPrefs.customSites, text)
            BooruSites.known(kept)
            BooruSites.withoutCustom(BooruSites.withCustom(kept, own), own)
        }
    }

    @Test
    fun whatEachSiteKeptReshapedNeverCrash() {
        val signedIn = BooruConfig.withMuted(Settings().with(BooruPrefs.login, "ada").with(BooruPrefs.apiKey, "key-1"), "gore")
        val moved = BooruSites.choose(BooruSites.choose(signedIn, BooruPresets.ALL[1]).first, BooruPresets.DEFAULT).first
        listOf(BooruPrefs.siteSettings, BooruPrefs.siteCredentials).forEach { pref ->
            JsonMutants.assertReads(moved[pref], never) { text ->
                val kept = moved.with(pref, text)
                BooruPresets.ALL.take(3).fold(kept) { settings, preset -> BooruSites.choose(settings, preset).first }
                BooruSites.forget(kept, BooruConfig.host(kept))
            }
        }
    }

    @Test
    fun theBlacklistAndTheFollowedTagsReshapedNeverCrash() = runBlocking {
        val muted = BooruConfig.withMuted(BooruConfig.withMuted(Settings(), "gore"), "rating:e")
        JsonMutants.assertReads(muted[BooruPrefs.mutedTags], never) { text ->
            val kept = muted.with(BooruPrefs.mutedTags, text)
            BooruConfig.client(kept)
            BooruConfig.withoutMuted(BooruConfig.withMuted(kept, "spoilers"), "gore")
        }
        val file = StoreDir(Files.createTempDirectory("booru-follow-mutants").toFile()).file("follows.json")
        BooruFollows(file) { at }.apply {
            add("cat")
            add("1girl solo")
        }
        val rows = file.read()!!
        JsonMutants.assertReads(rows, never) { text ->
            runBlocking {
                file.write(text)
                BooruFollows(file) { at }.apply { load() }.add("dog")
                BooruFollows(file) { at }.import(text)
            }
        }
        JsonMutants.assertReads("""{"rows":$rows}""", never) { text ->
            runBlocking {
                file.write(text)
                BooruFollows(file) { at }.load()
            }
        }
        Unit
    }

    @Test
    fun aFeedsKeptPageReshapedNeverCrashes() = runBlocking {
        val dir = StoreDir(Files.createTempDirectory("booru-feed-mutants").toFile())
        val cache = BooruFeedCache(dir) { at }
        cache.write("latest", KeptPage(posts, 2, hasMore = true))
        val file = dir.file(BooruFeedCache.fileName("latest"))
        JsonMutants.assertReads(file.read()!!, never) { text ->
            J.parse(text)["posts"].list.mapNotNull(BooruPostJson::decode).map(BooruShared::media)
            runBlocking {
                file.write(text)
                cache.read("latest")
            }
        }
        Unit
    }

    @Test
    fun savedsRecordOfAPostReshapedNeverCrashes() {
        JsonMutants.assertReads(BooruArchive.of(post).content.toString(), never) { text ->
            J.parse(text).raw?.let { PluginPostArchive.ofLink(it, BooruArchive.SOURCE) }?.let { BooruShared.saved(it, BooruPresets.ALL) { id -> "#$id" } }
        }
    }

    @Test
    fun whatWasSeenOfFollowingReshapedNeverCrashes() {
        val seen = BooruVisits.encode(BooruVisits.marked(emptyMap(), posts + post.copy(id = "77", host = "https://safebooru.org")))
        JsonMutants.assertReads(seen, never) { text -> BooruVisits.seen(text).let { BooruVisits.encode(BooruVisits.marked(it, posts)) + BooruVisits.isNew(it, post) } }
    }
}
