package com.aimdi.xtanative.networks.rss

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.RssEnclosure
import com.aimdi.xtanative.networks.RssItem
import com.aimdi.xtanative.plugins.rss.RssBackup
import java.time.Instant
import kotlin.test.Test

/**
 * What the feed reader keeps as JSON (the followed feeds, their tags, the
 * timeline last read, and a backup's rows) reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type reads as what is
 * left, never a throw. The reader has no JSON from the network: a feed is
 * XML ([RssMarkupMutantsTest]).
 */
class RssMutantsTest {
    private val never: (Throwable) -> Boolean = { false }

    private val feed = RssFeed(
        id = "https://a.example/feed",
        feedUrl = "https://a.example/feed",
        name = "A",
        siteUrl = "https://a.example/",
        iconUrl = "https://a.example/icon.png",
        description = "News",
    )

    private val item = RssItem(
        id = "https://a.example/feed#1",
        title = "One",
        feedId = "https://a.example/feed",
        feedTitle = "A",
        link = "https://a.example/1",
        excerpt = "Short",
        bodyHtml = "<p>Long</p>",
        publishedAt = Instant.parse("2026-11-01T10:00:00Z"),
        author = "Ann",
        imageUrl = "https://a.example/1.jpg",
        categories = listOf("News"),
        enclosures = listOf(RssEnclosure("https://a.example/1.mp3", "audio/mpeg", 1234)),
    )

    @Test
    fun theFollowedFeedsReshapedNeverCrash() {
        JsonMutants.assertReads(RssFeeds.encode(listOf(feed, feed.copy(id = "b", feedUrl = "https://b.example/rss"))), never) { RssFeeds.decode(it) }
        JsonMutants.assertReads("""[{"feed_url":"https://c.example/atom","name":"C","site_url":"https://c.example/","icon_url":null}]""", never) { RssFeeds.decode(it) }
    }

    @Test
    fun theTagsReshapedNeverCrash() {
        JsonMutants.assertReads(RssTags.encode(mapOf(feed.id to listOf("News", "Blogs"), "b" to listOf("Art"))), never) { text ->
            RssTags.all(RssTags.decode(text))
        }
    }

    @Test
    fun theTimelineCopyReshapedNeverCrashes() {
        val copy = RssTimelineCopy(listOf(item, item.copy(id = "2", publishedAt = null, enclosures = emptyList())), Instant.parse("2026-11-01T11:00:00Z"), setOf(feed.id))
        JsonMutants.assertReads(RssTimelineCopies.encode(copy), never) { RssTimelineCopies.decode(it) }
    }

    @Test
    fun aBackupsRowsReshapedNeverCrash() {
        JsonMutants.assertReads(RssBackup.rows(listOf(feed), Instant.parse("2026-11-01T11:00:00Z")), never) { rows ->
            RssFeeds.restored(listOf(feed), RssBackup.feeds(rows))
        }
    }
}
