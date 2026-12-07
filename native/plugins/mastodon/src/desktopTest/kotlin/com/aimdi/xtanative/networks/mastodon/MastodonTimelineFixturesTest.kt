package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The public, tag and account timelines read from fixtures shaped like a
 * Mastodon instance's answers: a full page, the fields a status may leave
 * out, an empty page, paging by `Link` header and by the last entry, and
 * answers that are not a timeline.
 */
class MastodonTimelineFixturesTest {
    private fun fixture(name: String) = javaClass.getResource("/mastodon/$name")!!.readText()

    private fun client(fake: FakeMastodon) = MastodonClient(fake, 8_000, 4_000)

    private fun page(body: String, link: String? = null) =
        XResponse(200, body, link?.let { mapOf("Link" to listOf(it)) }.orEmpty())

    private val nextLink = "<https://mastodon.social/api/v1/timelines/public?limit=30&max_id=113500000000000200>; rel=\"next\", " +
        "<https://mastodon.social/api/v1/timelines/public?limit=30&min_id=113500000000000300>; rel=\"prev\""

    @Test
    fun aPublicTimelinePageReadsItsStatusesAndPagesFromTheLinkHeader() = runBlocking<Unit> {
        val fake = FakeMastodon { page(fixture("public_timeline.json"), nextLink) }
        val timeline = client(fake).publicTimeline("https://mastodon.social")

        assertEquals("limit=30", fake.asked.single().url.encodedQuery)
        assertEquals(listOf("113500000000000300", "113400000000000111"), timeline.items.map { it.id }, "the status with nothing to show is left out")
        assertEquals("113500000000000200", timeline.next)

        val first = timeline.items.first()
        assertEquals("kde@fosstodon.org", first.acct)
        assertEquals("KDE", first.authorName)
        assertEquals("Plasma 6.3 is out! Which of these do you try first?", first.text)
        assertEquals(Instant.parse("2026-11-30T18:04:11Z"), first.publishedAt)
        assertEquals(listOf(4L, 31L, 88L), listOf(first.repliesCount, first.reblogsCount, first.favouritesCount))
        val shot = first.media.single()
        assertEquals("https://cdn.masto.host/fosstodonorg/media_attachments/files/plasma/small/shot.png", shot.url)
        assertEquals(1920 to 1080, shot.width to shot.height)
        assertEquals(MastodonMedia.Focus(0.0, 0.2), shot.focus)
        val poll = first.poll!!
        assertEquals(listOf("Floating panel" to 140L, "HDR" to 70L), poll.options.map { it.title to it.votes })
        assertTrue(poll.resultsAvailable)
        assertFalse(poll.expired)
    }

    @Test
    fun aBoostWhoseStatusLeavesOutItsOptionalFieldsStillReads() = runBlocking<Unit> {
        val timeline = client(FakeMastodon { page(fixture("public_timeline.json")) }).publicTimeline("https://mastodon.social")
        val boost = timeline.items.single { it.boosted }

        assertEquals("grace@hachyderm.io", boost.acct)
        assertEquals("grace@hachyderm.io", boost.authorName, "no display name: the acct stands in")
        assertEquals("https://hachyderm.io/@grace/113400000000000111", boost.url)
        assertEquals("Ada", boost.boostedBy)
        assertEquals("ada@mastodon.social", boost.boostedByAcct, "a local booster gets the instance that answered")
        assertEquals("113500000000000250", boost.timelineId)
        assertNull(boost.publishedAt, "the boosted status has no time")
        assertNull(boost.avatarUrl)
        assertNull(boost.linkCard)
        assertNull(boost.poll)
        assertTrue(boost.media.isEmpty())
        assertEquals(listOf(0L, 0L, 0L), listOf(boost.repliesCount, boost.reblogsCount, boost.favouritesCount))
    }

    @Test
    fun withoutALinkHeaderAFullPagePagesBelowItsLastEntryEvenOneLeftOut() = runBlocking<Unit> {
        val fake = FakeMastodon { page(fixture("public_timeline.json")) }
        val full = client(fake).publicTimeline("https://mastodon.social", limit = 3)
        assertEquals("113500000000000200", full.next, "the dropped status's id still marks where the page ended")

        val short = client(FakeMastodon { page(fixture("public_timeline.json")) }).publicTimeline("https://mastodon.social", limit = 30)
        assertNull(short.next, "a page shorter than asked is the last")
    }

    @Test
    fun aTagTimelinePagesWithTheMaxIdItWasGiven() = runBlocking<Unit> {
        val link = "<https://mastodon.social/api/v1/timelines/tag/kde?limit=30&max_id=113500000000000200>; rel=\"next\""
        val fake = FakeMastodon { page(fixture("public_timeline.json"), link) }
        val timeline = client(fake).tagTimeline("https://mastodon.social", "#kde", maxId = "113500000000000400")

        assertEquals("/api/v1/timelines/tag/kde", fake.asked.single().path)
        assertEquals("113500000000000400", fake.asked.single().query("max_id"))
        assertEquals("113500000000000200", timeline.next)
    }

    @Test
    fun anEmptyTimelineIsAnEmptyLastPage() = runBlocking<Unit> {
        val timeline = client(FakeMastodon { page("[]") }).publicTimeline("https://mastodon.social", local = true)
        assertTrue(timeline.items.isEmpty())
        assertNull(timeline.next)
        val statuses = client(FakeMastodon { page("[]") }).statuses("https://mastodon.social", "1")
        assertTrue(statuses.items.isEmpty())
        assertNull(statuses.next)
    }

    @Test
    fun aMaintenancePageIsAnUnusableAnswerNotAnEmptyTimeline() = runBlocking<Unit> {
        val failure = assertFailsWith<NetworkRequestException> {
            client(FakeMastodon { page(fixture("maintenance.html")) }).publicTimeline("https://mastodon.social")
        }
        assertEquals(MastodonClient.NETWORK, failure.network)
        assertEquals(200, failure.code)
        assertEquals(MastodonFailure.BAD_RESPONSE, MastodonFailure.of(failure))
    }

    @Test
    fun anObjectWhereATimelineWasIsAnUnusableAnswerNotAnEmptyTimeline() = runBlocking<Unit> {
        val refused = fixture("timeline_refused.json")
        val reads: List<suspend (MastodonClient) -> Unit> = listOf(
            { it.publicTimeline("https://mastodon.social") },
            { it.tagTimeline("https://mastodon.social", "kde") },
            { it.statuses("https://mastodon.social", "1") },
            { it.trendingStatuses("https://mastodon.social") },
        )
        reads.forEach { read ->
            val failure = assertFailsWith<NetworkRequestException> { read(client(FakeMastodon { page(refused) })) }
            assertEquals(200, failure.code)
            assertEquals(MastodonFailure.BAD_RESPONSE, MastodonFailure.of(failure))
        }
    }

    @Test
    fun theInstancesOwnRefusalKeepsItsCode() = runBlocking<Unit> {
        val failure = assertFailsWith<NetworkRequestException> {
            client(FakeMastodon { XResponse(422, fixture("timeline_refused.json")) }).publicTimeline("https://mastodon.social")
        }
        assertEquals(422, failure.code)
        assertEquals(MastodonFailure.UNAUTHORIZED, MastodonFailure.of(failure))
    }
}
