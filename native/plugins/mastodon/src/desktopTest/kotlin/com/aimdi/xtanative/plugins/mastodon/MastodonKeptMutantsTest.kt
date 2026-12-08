package com.aimdi.xtanative.plugins.mastodon

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mastodon.MastodonAccountIdCodec
import com.aimdi.xtanative.networks.mastodon.MastodonAccountIds
import com.aimdi.xtanative.networks.mastodon.MastodonFollow
import com.aimdi.xtanative.networks.mastodon.MastodonLinkCard
import com.aimdi.xtanative.networks.mastodon.MastodonMedia
import com.aimdi.xtanative.networks.mastodon.MastodonParser
import com.aimdi.xtanative.networks.mastodon.MastodonPoll
import com.aimdi.xtanative.networks.mastodon.MastodonPost
import com.aimdi.xtanative.networks.mastodon.MastodonReadPoint
import com.aimdi.xtanative.networks.mastodon.MastodonReadingCodec
import com.aimdi.xtanative.networks.mastodon.MastodonReadingPlaces
import com.aimdi.xtanative.networks.mastodon.MastodonSnapshot
import com.aimdi.xtanative.networks.mastodon.MastodonTag
import com.aimdi.xtanative.networks.mastodon.MastodonTimeline
import com.aimdi.xtanative.networks.mastodon.MastodonTimelineFilter
import com.aimdi.xtanative.networks.mastodon.MastodonTimelineOptions
import com.aimdi.xtanative.store.StoreFile
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (a post's snapshot and Saved's
 * record of one, where each timeline was left, each timeline's filters, and
 * the follows) reshaped one field at a time ([JsonMutants]): a file damaged,
 * written by another version or restored from a backup reads as what is left
 * or as nothing kept, never a throw. Every fixture is what the plugin's own
 * encoder writes.
 */
class MastodonKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val scope = "https://mastodon.social|https://example.social"

    private val made = MastodonPost(
        id = "110",
        acct = "alice@example.social",
        authorName = "Alice",
        text = "Hello #fediverse",
        url = "https://example.social/@alice/110",
        timelineId = "990",
        timelineAt = Instant.parse("2026-05-02T10:00:00Z"),
        avatarUrl = "https://example.social/a.png",
        spoilerText = "spoilers",
        sensitive = true,
        media = listOf(
            MastodonMedia(MastodonMedia.Kind.IMAGE, "https://example.social/1.jpg", "https://example.social/1-full.jpg", "a cat", 1.5),
            MastodonMedia(MastodonMedia.Kind.GIFV, "https://example.social/2.jpg", "https://example.social/2.mp4"),
        ),
        publishedAt = Instant.parse("2026-05-01T09:00:00Z"),
        editedAt = Instant.parse("2026-05-01T09:30:00Z"),
        boosted = true,
        boostedBy = "Bob",
        boostedByAcct = "bob@other.social",
        replyToAcct = "carol@example.social",
        replyToId = "100",
        mentionAccts = listOf("carol@example.social"),
        repliesCount = 3,
        reblogsCount = 4,
        favouritesCount = 5,
        quote = MastodonPost(id = "7", acct = "dan@example.social", authorName = "Dan", text = "quoted", url = "https://example.social/@dan/7"),
        linkCard = MastodonLinkCard("https://news.example/a", "A title", "A line", "https://news.example/a.png", "News", "link"),
        poll = MastodonPoll(listOf(MastodonPoll.Option("Yes", 2), MastodonPoll.Option("No", 1)), votesCount = 3, multiple = true, votersCount = 2, expiresAt = Instant.parse("2026-06-01T00:00:00Z")),
    )

    /** A post with everything a snapshot can hold, and two as an instance gives them. */
    private val posts: List<MastodonPost> =
        listOf(made) + MastodonParser.statuses(J.parse(javaClass.getResource("/mastodon/account_statuses.json")!!.readText())).take(2)

    @Test
    fun aSnapshotAndSavedsRecordReshapedNeverCrash() {
        posts.forEach { post ->
            JsonMutants.assertReads(MastodonSnapshot.encode(post).toString(), never) { text -> MastodonSnapshot.decode(J.parse(text).raw) }
        }
        JsonMutants.assertReads(MastodonSnapshot.archive(made).toString(), never) { text -> MastodonSnapshot.fromArchive(J.parse(text).raw) }
    }

    @Test
    fun whereEachTimelineWasLeftReshapedNeverCrashes() {
        val tags = listOf(MastodonTag("photography", "https://mastodon.social/tags/photography", 120), MastodonTag("cats"))
        val places = MastodonReadingPlaces(
            tab = MastodonTimeline.FEDERATED.ordinal,
            people = true,
            points = mapOf(
                "home:${MastodonTimeline.EXPLORE.ordinal}" to MastodonReadPoint(posts, posts[1].url, -48.5, "https://mastodon.social", tags),
                "client:${MastodonTimeline.FOLLOWING.ordinal}" to MastodonReadPoint(posts.take(1), made.url),
            ),
        )
        JsonMutants.assertReads(MastodonReadingCodec.encode(places, scope), never) { text ->
            val read = MastodonReadingCodec.parse(text, scope)
            read.points.values.forEach { MastodonReadingCodec.window(it.posts, it.anchor) }
            MastodonReadingCodec.encode(read, scope)
        }
    }

    @Test
    fun eachTimelinesFiltersReshapedNeverCrash() {
        val options = mapOf(
            MastodonTimeline.EXPLORE.ordinal to MastodonTimelineFilter(content = MastodonTimelineFilter.Content.entries.last(), hideBoosts = true),
            MastodonTimeline.FOLLOWING.ordinal to MastodonTimelineFilter(order = MastodonTimelineFilter.Order.entries.last(), hideReplies = true),
        )
        JsonMutants.assertReads(MastodonTimelineOptions.encode(options), never) { text -> MastodonTimelineOptions.encode(MastodonTimelineOptions.parse(text)) }
    }

    @Test
    fun theFollowsReshapedNeverCrash() {
        val file = StoreFile(Files.createTempDirectory("mastodon-follow-mutants").resolve("follows.json").toFile())
        val kept = runBlocking {
            MastodonFollowsStore(file).apply {
                follow(MastodonFollow("alice@example.social", "Alice", "https://example.social/a.png", true, "2026-11-01 10:00:00"))
                follow(MastodonFollow("bob@other.social", "Bob", null, false, null))
            }.exportRows()
        }
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                file.write(text)
                MastodonFollowsStore(file).apply { load() }.apply { follows("@Alice@example.social") }.unfollow("bob@other.social")
                MastodonFollowsStore(file).importRows(text)
            }
        }
    }

    @Test
    fun persistedAccountIdsReshapedNeverCrash() {
        val file = StoreFile(Files.createTempDirectory("mastodon-account-ids-mutants").resolve("account-ids.json").toFile())
        val encoded = MastodonAccountIdCodec.encode(
            linkedMapOf(
                "https://mastodon.social\u0000alice@example.social" to "101",
                "https://other.social\u0000bob@other.social" to "202",
            ),
        )
        JsonMutants.assertReads(encoded, never) { text ->
            val decoded = MastodonAccountIdCodec.decode(text)
            MastodonAccountIdCodec.encode(decoded)
            runBlocking {
                file.write(text)
                MastodonAccountIds(read = file::read, write = file::write, writeDelayMillis = 0L).apply {
                    load()
                    get("https://mastodon.social\u0000alice@example.social")
                }
            }
        }
    }
}
