package com.aimdi.xtanative.plugins.reddit

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.reddit.RedditPost
import com.aimdi.xtanative.store.StoreFile
import com.aimdi.xtanative.store.backup.NamedSubscriptionRow
import com.aimdi.xtanative.store.settings.RedditPrefs
import com.aimdi.xtanative.store.settings.Settings
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (saved posts and the archive's
 * record of one, the credentials, the communities followed and the list XTA
 * kept in a preference, the upvotes, the thread visits and the communities'
 * pictures) reshaped one field at a time ([JsonMutants]): a file damaged,
 * written by another version or restored from a backup reads as what is left
 * or as nothing kept, never a throw. Every fixture is what the plugin's own
 * writer keeps.
 */
class RedditKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-04T09:30:00Z")
    private val folder: File = Files.createTempDirectory("reddit-kept-mutants").toFile()

    private fun file(name: String) = StoreFile(File(folder, name))

    private val post = RedditPost(
        id = "abc123", title = "A video", subreddit = "kotlin", permalink = "/r/kotlin/comments/abc123/a_video/", author = "ada", score = 420, commentCount = 37,
        createdAt = at, url = "https://v.redd.it/xyz", isSelf = false, selfText = "Some words", over18 = true, spoiler = true, stickied = true,
        thumbnail = "https://b.thumbs.redditmedia.com/t.jpg", flair = "Discussion", domain = "v.redd.it",
        galleryImages = listOf("https://i.redd.it/one.jpg", "https://i.redd.it/two.jpg"), previewImage = "https://preview.redd.it/p.jpg",
        videoManifestUrl = "https://v.redd.it/xyz/DASHPlaylist.mpd", videoFallbackUrl = "https://v.redd.it/xyz/DASH_720.mp4", videoAspectRatio = 1.7777,
    )
    private val posts = listOf(post, RedditPost(id = "def456", title = "A question", subreddit = "AskReddit", permalink = "/r/AskReddit/comments/def456/a_question/", isSelf = true))

    private fun preferences(start: Settings = Settings()): RedditPreferences {
        val state = MutableStateFlow<Settings?>(start)
        return RedditPreferences(state) { change -> state.value = change(state.value ?: Settings()) }
    }

    @Test
    fun savedPostsAndTheArchivesRecordReshapedNeverCrash() {
        JsonMutants.assertReads(RedditPostJson.listText(posts), never) { text ->
            val saved = RedditSaved.posts(Settings().with(RedditPrefs.savedPosts, text))
            RedditSaved.with(Settings(), RedditSaved.toggled(saved, post))
        }
        JsonMutants.assertReads(RedditArchive.of(post).content.toString(), never) { text -> J.parse(text).raw?.let(RedditArchive::post) }
    }

    @Test
    fun theCredentialsReshapedNeverCrash() {
        val kept = RedditCredentials.encode(Settings().with(RedditPrefs.clientId, "client-1").with(RedditPrefs.refreshToken, "token-1"))
        JsonMutants.assertReads(kept, never) { text -> RedditCredentials.decode(text).let { it[RedditPrefs.clientId] + it[RedditPrefs.refreshToken] } }
    }

    @Test
    fun theCommunitiesFollowedAndTheListXtaKeptReshapedNeverCrash() {
        val rows = listOfNotNull(RedditSubscriptions.rowFor("r/Kotlin", at), RedditSubscriptions.rowFor("AskReddit", at), NamedSubscriptionRow("android", "android", inFeed = false))
        JsonMutants.assertReads(RedditSubscriptions.encode(rows), never) { text ->
            RedditSubscriptions.ordered(RedditSubscriptions.decode(text)).let { RedditSubscriptions.isFollowed(it, "kotlin") }
        }
        val subscriptions = file("subscriptions.json")
        JsonMutants.assertReads("""["kotlin","r/AskReddit","android"]""", never) { text ->
            runBlocking {
                subscriptions.delete()
                RedditSubscriptions(subscriptions, preferences(Settings().with(RedditPrefs.subreddits, text))) { at }.load()
            }
        }
    }

    @Test
    fun theUpvotesAndThreadVisitsReshapedNeverCrash() {
        JsonMutants.assertReads(RedditVotes.encode(setOf("abc123", RedditVotes.commentId("c1"))), never) { RedditVotes.decode(it) }
        val visits = RedditVisits.recorded(RedditVisits.recorded("{}", post.permalink, at), posts[1].permalink, at.plusSeconds(60))
        JsonMutants.assertReads(visits, never) { text ->
            RedditVisits.last(text, post.permalink)
            RedditVisits.recorded(text, "/r/kotlin/comments/ghi789/another", at)
        }
    }

    @Test
    fun theCommunitiesPicturesReshapedNeverCrash() {
        val icons = file("icons.json")
        val kept = runBlocking {
            RedditIconCache(icons) { at.toEpochMilli() }.apply {
                put("Kotlin", "https://styles.redditmedia.com/kotlin.png")
                put("AskReddit", "https://styles.redditmedia.com/ask.png")
            }
            icons.read()!!
        }
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                icons.write(text)
                RedditIconCache(icons) { at.toEpochMilli() + 1 }.apply { get("kotlin") }.put("android", "https://styles.redditmedia.com/android.png")
            }
        }
    }
}
