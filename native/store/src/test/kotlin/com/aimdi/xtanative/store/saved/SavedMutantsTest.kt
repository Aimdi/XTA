package com.aimdi.xtanative.store.saved

import com.aimdi.xtanative.store.Mutated
import com.aimdi.xtanative.store.StoreDir
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Saved posts and likes, as [KeptPosts] keeps them on the disk (an index, a
 * log of changes, a file per post's content, and the single file earlier
 * builds wrote), and every kept post's content: whatever a crash, a newer
 * build or a hand left in any of them, every mutant reads as a library (an
 * index set aside when it cannot be read), every post's content reads as
 * what it is or as nothing, and the next save still lands.
 */
class SavedMutantsTest {
    /** A post with everything XTA's tweet JSON carries: a quote with a card, a repost, a poll, a long note, alt text, a video. */
    private val tweet = """
        {"id_str":"99","created_at":"Sat Jan 01 10:00:00 +0000 2022","full_text":"Hello @a #tag https://t.co/x","lang":"en","display_text_range":[0,28],
        "user":{"id_str":"1","screen_name":"someone","name":"Some One","profile_image_url_https":"https://pbs.twimg.com/a.jpg","verified":true,"protected":false},
        "entities":{"urls":[{"url":"https://t.co/x","expanded_url":"https://example.com","display_url":"example.com","indices":[17,28]}],
        "user_mentions":[{"screen_name":"a","indices":[6,8]}],"hashtags":[{"text":"tag","indices":[9,13]}],"symbols":[]},
        "extended_entities":{"media":[{"id_str":"m1","type":"photo","media_url_https":"https://pbs.twimg.com/media/a.jpg","sizes":{"large":{"w":100,"h":50,"resize":"fit"}}},
        {"id_str":"m2","type":"video","media_url_https":"https://pbs.twimg.com/poster.jpg","video_info":{"duration_millis":1000,"variants":[{"bitrate":832000,"content_type":"video/mp4","url":"https://video.twimg.com/v.mp4"}]}}]},
        "mediaAltText":{"m1":"alt"},"possibly_sensitive":false,
        "reply_count":1,"retweet_count":2,"quote_count":3,"favorite_count":4,"viewCount":5,"in_reply_to_screen_name":"b","conversationIdStr":"98",
        "noteText":"a long note","noteEntities":{"urls":[],"hashtags":[]},
        "card":{"name":"poll2choice_text_only","binding_values":{"choice1_label":{"string_value":"A"},"choice1_count":{"string_value":"3"},
        "choice2_label":{"string_value":"B"},"choice2_count":{"string_value":"1"},"end_datetime_utc":{"string_value":"2022-01-02T00:00:00Z"},"counts_are_final":{"boolean_value":true}}},
        "is_quote_status":true,"quoted_status_id_str":"50",
        "quotedStatusWithCard":{"id_str":"50","full_text":"quoted","user":{"id_str":"2","screen_name":"q","name":"Q"},
        "card":{"name":"summary_large_image","url":"https://t.co/c","binding_values":{"title":{"string_value":"T"},"card_url":{"string_value":"https://t.co/c"},
        "summary_photo_image_large":{"image_value":{"url":"https://pbs.twimg.com/c.jpg","width":10,"height":5}}}}},
        "retweetedStatusWithCard":{"id_str":"60","full_text":"reposted","user":{"id_str":"3","screen_name":"r","name":"R"}}}
    """.trimIndent()

    /** The other networks' posts as their plugins keep them, and a network kept as a link. */
    private val blobs = mapOf(
        "threads" to """{"xtaPlugin":"threads","post":{"id":"3471","handle":"maya","authorName":"Maya","text":"kiln","url":"https://www.threads.com/@maya/post/C9",
            "images":["https://cdn.example/a.jpg","https://cdn.example/b.jpg"],"videoUrls":[null,"https://cdn.example/b.mp4"],"topicTag":"Ceramics",
            "quoted":{"text":"q"},"linkCard":{"title":"t"}}}""",
        "mastodon" to """{"xtaPlugin":"mastodon","post":{"version":1,"id":"123","acct":"artist@studio.example","name":"Artist","text":"<p>A garden</p>",
            "url":"https://studio.example/@artist/123","spoiler":"plants","sensitive":true,"images":["https://studio.example/garden.png"],
            "quote":{"version":1,"id":"5","acct":"b@c.example","url":"https://c.example/@b/5","text":"q"},"card":{"title":"t","description":"d"}}}""",
        "bluesky" to """{"xtaPlugin":"bluesky","post":{"uri":"at://did:plc:a/app.bsky.feed.post/1","handle":"alice.test","authorName":"Alice","text":"thought",
            "images":["https://cdn.test/image.jpg","https://cdn.test/video.jpg"],"imageIsVideo":[false,true],
            "quotedPost":{"uri":"at://did:plc:b/app.bsky.feed.post/2","text":"q"},"linkCard":{"url":"https://example.com","title":"t"}}}""",
        "reddit" to """{"xtaPlugin":"reddit","post":{"id":"abc","title":"Title","subreddit":"pics","permalink":"/r/pics/comments/abc/t/","author":"someone",
            "selfText":"text","url":"https://i.redd.it/a.gifv","galleryImages":["https://i.redd.it/b.jpg"],"videoDashUrl":"https://v.redd.it/d.mpd",
            "videoFallbackUrl":"https://v.redd.it/f.mp4","over18":true,"spoiler":false}}""",
        "link" to """{"xtaPlugin":"link","source":"hackernews","url":"https://news.example/item?id=1","author":"pg","text":"a link","images":["https://news.example/a.png"]}""",
    )

    @Test
    fun everyMutantOfAKeptPostReadsAsWhatItIsOrAsNothing() = Mutated.assertNoCrashes(
        Mutated.run("x post", tweet) { readEveryPart(json(it)) },
        *blobs.map { (network, blob) -> Mutated.run(network, blob) { readEveryPart(json(it)) } }.toTypedArray(),
    )

    @Test
    fun everyMutantOfTheSavedIndexReadsAsALibrary() {
        val seed = seed()
        Mutated.assertNoCrashes(
            Mutated.run("library.index.json", seed.index, cap = Mutated.ON_DISK, typed = ::refused) { text ->
                saved(seed.with(INDEX to text))
            },
            Mutated.run("library.json", seed.legacy, cap = Mutated.ON_DISK, typed = ::refused) { text ->
                saved(mapOf(LEGACY to text))
            },
            Mutated.run("library/99.json", tweet, cap = Mutated.ON_DISK, typed = ::refused) { text ->
                saved(seed.with("saved/library/99.json" to text))
            },
        )
    }

    @Test
    fun everyMutantOfALineOfTheLogIsAChangeOrNone() {
        val seed = seed()
        val lines = seed.files.getValue(LOG).lines().filter { it.isNotBlank() }
        assertTrue(lines.size >= 3, "a header and changes")
        Mutated.assertNoCrashes(
            *lines.mapIndexed { at, line ->
                Mutated.run("library.log line $at", line, cap = Mutated.ON_DISK, typed = ::refused) { text ->
                    saved(seed.with(LOG to lines.mapIndexed { i, it -> if (i == at) text else it }.joinToString("\n", postfix = "\n")))
                }
            }.toTypedArray(),
        )
    }

    @Test
    fun everyMutantOfTheLikesReadsAsLikes() {
        val seed = likesSeed()
        Mutated.assertNoCrashes(
            Mutated.run("likes.index.json", seed.files.getValue(LIKES_INDEX), cap = Mutated.ON_DISK, typed = ::refused) { text ->
                likes(seed.with(LIKES_INDEX to text))
            },
            Mutated.run("likes.json", SavedCodec.likes(seed.likes).toString(), cap = Mutated.ON_DISK, typed = ::refused) { text ->
                likes(mapOf("saved/likes.json" to text))
            },
        )
    }

    /** What the library's files held once a few posts were saved, filed, noted and moved. */
    private class Seed(val files: Map<String, String>, val legacy: String, val likes: List<LikedPost> = emptyList()) {
        val index: String get() = files.getValue(INDEX)

        fun with(file: Pair<String, String>): Map<String, String> = files + file
    }

    private fun seed(): Seed = Mutated.inFreshDir { dir ->
        runBlocking {
            val saved = SavedStore(dir)
            val folder = saved.createFolder("Art", autoDownload = true)!!
            saved.file("99", "1", json(tweet), folder.id)
            blobs.forEach { (network, blob) -> saved.file("$network:1", network, json(blob)) }
            saved.setNote("99", "a note")
            saved.setFolder(listOf("reddit:1"), folder.id)
            saved.file("100", "1", null)
            Seed(files(dir), SavedCodec.library(saved.library()).toString())
        }
    }

    private fun likesSeed(): Seed = Mutated.inFreshDir { dir ->
        runBlocking {
            val likes = LikesStore(dir)
            likes.like("99", "1", json(tweet))
            blobs.forEach { (network, blob) -> likes.like("$network:1", network, json(blob)) }
            likes.unlike("link:1")
            Seed(files(dir), "", likes.likes())
        }
    }

    /** The library as [files] leave it: read bare and whole, each post's content alone, and saved into once more. */
    private fun saved(files: Map<String, String>) = Mutated.inFreshDir { dir ->
        files.forEach { (name, text) -> Mutated.place(dir, name, text) }
        runBlocking {
            val saved = SavedStore(dir)
            saved.index().posts.forEach { saved.contentOf(it.id) }
            readEveryPost(saved.library())
            saved.file("new", "u", json("""{"id_str":"new"}"""))
            readEveryPost(SavedStore(dir).library())
        }
    }

    private fun likes(files: Map<String, String>) = Mutated.inFreshDir { dir ->
        files.forEach { (name, text) -> Mutated.place(dir, name, text) }
        runBlocking {
            val likes = LikesStore(dir)
            likes.index().forEach { likes.contentOf(it.id) }
            likes.likes().forEach { readEveryPart(it.content) }
            likes.like("new", "u", null)
            LikesStore(dir).likes().forEach { readEveryPart(it.content) }
        }
    }

    /** What [KeptPosts] says when what it cannot read cannot be set aside either: no change is written over it. */
    private fun refused(error: Throwable) = error is IOException

    private fun files(dir: StoreDir): Map<String, String> =
        dir.root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(dir.root).path.replace(File.separatorChar, '/') to it.readText() }

    private companion object {
        const val INDEX = "saved/library.index.json"
        const val LOG = "saved/library.log"
        const val LEGACY = "saved/library.json"
        const val LIKES_INDEX = "saved/likes.index.json"
    }
}
