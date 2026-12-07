package com.aimdi.xtanative.plugins.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.threads.ThreadsBioLink
import com.aimdi.xtanative.networks.threads.ThreadsCommunityBadge
import com.aimdi.xtanative.networks.threads.ThreadsConversation
import com.aimdi.xtanative.networks.threads.ThreadsFediverse
import com.aimdi.xtanative.networks.threads.ThreadsForYouSource
import com.aimdi.xtanative.networks.threads.ThreadsGhost
import com.aimdi.xtanative.networks.threads.ThreadsGuardKept
import com.aimdi.xtanative.networks.threads.ThreadsImage
import com.aimdi.xtanative.networks.threads.ThreadsKept
import com.aimdi.xtanative.networks.threads.ThreadsLinkCard
import com.aimdi.xtanative.networks.threads.ThreadsMedia
import com.aimdi.xtanative.networks.threads.ThreadsMusic
import com.aimdi.xtanative.networks.threads.ThreadsParser
import com.aimdi.xtanative.networks.threads.ThreadsPodcast
import com.aimdi.xtanative.networks.threads.ThreadsPoll
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.networks.threads.ThreadsPostFacts
import com.aimdi.xtanative.networks.threads.ThreadsProfileFacts
import com.aimdi.xtanative.networks.threads.ThreadsProfilePage
import com.aimdi.xtanative.networks.threads.ThreadsReplyAudience
import com.aimdi.xtanative.networks.threads.ThreadsSearchTerms
import com.aimdi.xtanative.networks.threads.ThreadsSessionHeaders
import com.aimdi.xtanative.networks.threads.ThreadsSticker
import com.aimdi.xtanative.networks.threads.ThreadsTextAttachment
import com.aimdi.xtanative.networks.threads.ThreadsTextFragment
import com.aimdi.xtanative.networks.threads.ThreadsTopic
import com.aimdi.xtanative.networks.threads.ThreadsTrend
import com.aimdi.xtanative.networks.threads.ThreadsVideoRendition
import com.aimdi.xtanative.networks.threads.fixture
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.backup.ProfileSubscriptionRow
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.ThreadsPrefs
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What the plugin keeps on the device as JSON (posts, the tab's snapshot,
 * For you, profiles and conversations and the shelf that holds them, the
 * follows, likes, topics, notes, filters, places and what the client and its
 * account guard remember) reshaped one field at a time ([JsonMutants]): a
 * file damaged, written by another version or restored from a backup reads
 * as what is left or as nothing kept, never a throw. Every fixture is what
 * the plugin's own encoder writes.
 */
class ThreadsKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-01T09:30:00Z")

    private val facts = ThreadsPostFacts(
        topicEmoji = "📚", topicIconUrl = "https://cdn.example/icon.png", community = true, communityId = "77", communityUrl = "https://www.threads.com/community/77",
        shareCount = 4, aiLabel = true, pinnedToProfile = true, pinnedToParent = true, sharingFriction = true,
        poll = ThreadsPoll(listOf(ThreadsPoll.Option("Yes", 3), ThreadsPoll.Option("No", 1)), at.plusSeconds(3600)),
        edited = true, likedByAuthor = true, replyAudience = ThreadsReplyAudience.FOLLOWERS,
        music = ThreadsMusic(
            "Song", "Singer", "https://cdn.example/cover.jpg", "https://cdn.example/cover_big.jpg", "https://cdn.example/song.m4a",
            180_000, 15_000, 30_000, explicit = true, pageUrl = "https://www.threads.com/music/1", lyrics = listOf("la", "la la"),
        ),
        language = "en", canTranslate = true, captionId = "991", viewCount = 1200, ghost = ThreadsGhost(at.plusSeconds(7200)),
        attachment = ThreadsTextAttachment("A longer text", "Its title", "https://example.com/more"),
        trends = listOf(ThreadsTrend("Books", ThreadsSearchTerms("books", tag = true, profile = "zuck"), "Trending", "People read")),
        communityBadge = ThreadsCommunityBadge.MODERATOR, quoteUnavailable = true, playCount = 900,
    )

    private val made = ThreadsPost(
        id = "3456",
        handle = "zuck",
        authorName = "Mark",
        text = "Hello @mosseri https://example.com",
        avatarUrl = "https://cdn.example/zuck.jpg",
        media = listOf(
            ThreadsMedia("https://cdn.example/photo.jpg", 1.5, "A dog", images = listOf(ThreadsImage("https://cdn.example/photo.jpg", 1440, 960), ThreadsImage("https://cdn.example/small.jpg", 320, 213))),
            ThreadsMedia("https://cdn.example/poster.jpg", 0.5625, null, listOf(ThreadsVideoRendition("https://cdn.example/1080.mp4", 1080, 1920), ThreadsVideoRendition("https://cdn.example/720.mp4", 720, 1280))),
        ),
        publishedAt = at,
        url = "https://www.threads.com/@zuck/post/ABC",
        likeCount = 12,
        replyCount = 3,
        repostCount = 2,
        quoteCount = 1,
        linkCard = ThreadsLinkCard("https://example.com", "Example", "About it", "https://example.com/card.jpg", "example.com"),
        quoted = ThreadsPost(id = "9", handle = "meta", authorName = "Meta", text = "quoted", media = listOf(ThreadsMedia("https://cdn.example/q.jpg", 1.0, "Quoted"))),
        topicTag = "Books",
        fragments = listOf(
            ThreadsTextFragment(ThreadsTextFragment.Kind.TEXT, "Hello "),
            ThreadsTextFragment(ThreadsTextFragment.Kind.MENTION, "@mosseri", "mosseri", spoiler = true),
            ThreadsTextFragment.sticker(ThreadsSticker("https://cdn.example/sticker.webp", 64, 64, "wave")),
        ),
        selfThreadCount = 2,
        repostedByHandle = "mosseri",
        repostedByName = "Adam",
        isVerified = true,
        replyToHandle = "meta",
        isReply = true,
        facts = facts,
        mediaCovered = true,
        mediaCoverWords = "Graphic",
    )

    /** A post with everything a kept one can hold, and two as Meta's timeline gives them. */
    private val posts: List<ThreadsPost> = listOf(made) + ThreadsParser.feed(J.parse(fixture("app_timeline.json"))).take(2)

    private val profile = ThreadsParser.profile(J.parse(fixture("user_info.json"))["user"])!!.let { read ->
        read.copy(
            hdPictureUrl = "https://cdn.example/zuck_1080.jpg",
            pictureSizes = listOf(ThreadsImage("https://cdn.example/zuck_1080.jpg", 1080, 1080), ThreadsImage("https://cdn.example/zuck_320.jpg", 320, 320)),
            facts = ThreadsProfileFacts(
                bioFragments = made.fragments,
                links = listOf(ThreadsBioLink("https://about.meta.com", "Meta")),
                roundedFollowers = true,
                roundedPosts = true,
                tags = topics,
                podcast = ThreadsPodcast("A show", "https://podcasts.example/show", "Spotify"),
                fediverse = ThreadsFediverse("@zuck@threads.net"),
            ),
        )
    }

    private val topics: List<ThreadsTopic>
        get() = listOf(
            ThreadsTopic("Books", "📚", "https://cdn.example/icon.png", community = true, url = "https://www.threads.com/community/77"),
            ThreadsTopic("Dogs"),
        )

    private val page = ThreadsProfilePage(profile, posts.take(2))

    @Test
    fun keptPostsReshapedNeverCrash() {
        JsonMutants.assertReads(ThreadsPostJson.listText(posts), never) { text ->
            ThreadsPostJson.list(text)
            ThreadsLikes.posts(Settings().with(ThreadsPrefs.likedPosts, text))
        }
    }

    @Test
    fun theTabsSnapshotAndForYouReshapedNeverCrash() {
        val snapshot = ThreadsFeedSnapshot(posts, mapOf("zuck" to at, "mosseri" to at.minusSeconds(60)))
        JsonMutants.assertReads(snapshot.encode(), never) { ThreadsFeedSnapshot.decode(it).followedBy(setOf("zuck")).postsOf("zuck") }
        val kept = ThreadsForYouKept(posts, ThreadsForYouSource.GUEST, at, ThreadsPlace(posts[1].id, 48), ThreadsSection.FOR_YOU)
        JsonMutants.assertReads(kept.encode(), never) { text ->
            ThreadsForYouKept.decode(text).let { ThreadsForYouKept.kept(it.posts, it.place) }
            ThreadsForYouKept.openingSection(text, follows = false)
        }
    }

    @Test
    fun aKeptProfileAndTheOneFileOfEarlierVersionsReshapedNeverCrash() {
        JsonMutants.assertReads(ThreadsProfilesKept.json(page).toString(), never) { ThreadsProfilesKept.pageOf(J.parse(it)) }
        val row = JsonObject(ThreadsProfilesKept.json(page) + mapOf("handle" to JsonPrimitive("Zuck"), "readAt" to JsonPrimitive(XtaTime.iso(at))))
        val legacy = JsonObject(mapOf("v" to JsonPrimitive(1), "profiles" to JsonArray(listOf(row)))).toString()
        JsonMutants.assertReads(legacy, never) { ThreadsProfilesKept.legacy(it) }
    }

    @Test
    fun aKeptConversationReshapedNeverCrashes() {
        val conversation = ThreadsConversation(
            focus = made,
            ancestors = posts.drop(1).take(1),
            continuation = posts.drop(2),
            replies = listOf(listOf(reply("r1"), reply("r2")), listOf(reply("r3"))),
            loaded = true,
            levels = mapOf("r2" to 1),
            unfinished = setOf("r3"),
            moreReplies = true,
            fromAuthor = listOf(reply("a1")),
        )
        val kept = ThreadsConversationsKept.trimmed(conversation)!!
        JsonMutants.assertReads(ThreadsConversationsKept.json(kept).toString(), never) { ThreadsConversationsKept.conversationOf(J.parse(it)) }
    }

    @Test
    fun theShelfsIndexAndItsFilesReshapedNeverCrash() = runBlocking {
        val dir = StoreDir(Files.createTempDirectory("threads-shelf-mutants").toFile())
        fun shelf() = ThreadsProfileShelf(dir::file) { at }
        shelf().keep("zuck", ThreadsProfilePage(profile, posts.drop(1).take(1)), at)
        val index = dir.file("kept_profiles/index.json")
        val entry = dir.file("kept_profiles/" + ThreadsKeptShelf.fileName("zuck"))
        val (indexText, entryText) = index.read()!! to entry.read()!!
        JsonMutants.assertReads(indexText, never) { text ->
            runBlocking {
                index.write(text)
                shelf().of("zuck")
            }
        }
        index.write(indexText)
        JsonMutants.assertReads(entryText, never) { text ->
            runBlocking {
                entry.write(text)
                shelf().of("zuck")
            }
        }
        Unit
    }

    @Test
    fun theFollowsLikesTopicsAndNotesReshapedNeverCrash() {
        val follows = listOf(ProfileSubscriptionRow("zuck", "Mark", "https://cdn.example/zuck.jpg", createdAt = XtaTime.iso(at)), ProfileSubscriptionRow("mosseri", "Adam", inFeed = false))
        JsonMutants.assertReads(ThreadsAccounts.encode(follows), never) { text ->
            ThreadsAccounts.decode(text).let { ThreadsAccounts.current(ThreadsAccounts.ordered(it), posts) }
            ThreadsAccounts.handlesIn(text)
        }
        JsonMutants.assertReads(ThreadsLikes.encode(setOf("3456", "9")), never) { ThreadsLikes.decode(it) }
        JsonMutants.assertReads(ThreadsTopics.encode(topics), never) { ThreadsTopics.decode(it) }
        JsonMutants.assertReads(ThreadsAccountNotes.encode(mapOf("zuck" to "Met once", "mosseri" to "Instagram")), never) { ThreadsAccountNotes.decode(it) }
        JsonMutants.assertReads(ThreadsSuggestedRules.encode(listOf("zuck", "mosseri")), never) { ThreadsSuggestedRules.decode(it) }
    }

    @Test
    fun theFiltersAndThePlaceReshapedNeverCrash() {
        val options = ThreadsFeedOptions(content = ThreadsFeedContent.MEDIA, hideReplies = true, hideReposts = true, maxPostsPerAccount = 3, sort = ThreadsFeedSort.MOST_LIKED)
            .muting("spoiler", at.toEpochMilli() + 60_000, at.toEpochMilli()).muting("politics").mutingAccount("@Meta").hiding("9")
        JsonMutants.assertReads(options.encode(), never) { text ->
            ThreadsFeedOptions.decode(text).let { it.pruningExpired(at.toEpochMilli()).shown(posts, at.toEpochMilli()) }
        }
        JsonMutants.assertReads(ThreadsHomePlace.encode(ThreadsPlace("3456", 120)), never) { ThreadsHomePlace.decode(it) }
    }

    @Test
    fun whatTheClientAndItsGuardRememberReshapedNeverCrash() {
        val guard = ThreadsGuardKept(
            sent = listOf(at.toEpochMilli(), at.toEpochMilli() + 1_000), signals = listOf(at.toEpochMilli()), signedOut = true,
            headers = ThreadsSessionHeaders("Mozilla/5.0", "Barcelona 1.0", "238260118697367", "129477"), rung = 2, restEnd = at.toEpochMilli() + 60_000,
        )
        JsonMutants.assertReads(guard.encode(), never) { ThreadsGuardKept.decode(it) }
        val written = ThreadsSettingsMemory.written(Settings(), ThreadsKept(deviceId = "android-1", userIds = mapOf("zuck" to "314216", "mosseri" to "95561"), guard = guard))
        JsonMutants.assertReads(written[ThreadsPrefs.userIds], never) { ThreadsSettingsMemory.read(written.with(ThreadsPrefs.userIds, it)) }
    }

    private fun reply(id: String) = ThreadsPost(id = id, handle = "zuck", authorName = "Mark", text = "t$id", url = "https://www.threads.com/@zuck/post/C$id", replyToHandle = "zuck", isReply = true)
}
