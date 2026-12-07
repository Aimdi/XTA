package com.aimdi.xtanative.networks.pixiv

import com.aimdi.xtanative.core.json.J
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
 * Pixiv's app-API answers read from fixtures shaped like its own: a ranking
 * page and its last page, works and novels leaving out what is optional,
 * empty lists, and Pixiv's error body or a maintenance page where an answer
 * was, which are failures, never an empty list or a work not bookmarked.
 */
class PixivFixturesTest {
    private val ranking = Fixtures.text("ranking_day.json")
    private val lastRanking = ranking.replace(Regex("\"next_url\": \"[^\"]*\""), "\"next_url\": null")

    /** Every read with no fixture of its own, each against the same [body]. */
    private val reads: List<Pair<String, suspend (PixivClient) -> Any?>> = listOf(
        "ranking" to { client -> PixivDiscoveryApi(client).ranking("day") },
        "following" to { client -> client.following() },
        "recommended" to { client -> client.recommended() },
        "walkthrough" to { client -> PixivDiscoveryApi(client).walkthrough() },
        "spotlight" to { client -> PixivDiscoveryApi(client).spotlightArticles() },
        "manga watchlist" to { client -> PixivDiscoveryApi(client).mangaWatchlist() },
        "series context" to { client -> PixivDiscoveryApi(client).seriesContext(5) },
        "search" to { client -> PixivSearchApi(client).illusts(mapOf("word" to "風景")) },
        "creators" to { client -> PixivSearchApi(client).users("hana") },
        "trending" to { client -> client.trendingTags() },
        "suggestions" to { client -> client.autocomplete("ふう") },
        "follow list" to { client -> PixivSocialApi(client).userFollowing(9) },
        "follow detail" to { client -> PixivSocialApi(client).followDetail(9) },
        "bookmark detail" to { client -> PixivBookmarkApi(client).detail(5) },
        "bookmark tags" to { client -> PixivBookmarkApi(client).tags("public") },
        "novels" to { client -> PixivNovelApi(client).following() },
        "novel watchlist" to { client -> PixivNovelApi(client).watchlist() },
        "novel series" to { client -> PixivNovelApi(client).series(77) },
        "comments" to { client -> PixivCommentsApi(client).comments(PixivCommentTarget.illust(5)) },
    )

    private fun failureOf(read: suspend (PixivClient) -> Any?, body: String, code: Int = 200): NetworkRequestException =
        assertFailsWith<NetworkRequestException> { runBlocking { read(pixiv(FakePixivHttp { answer(body, code) })) } }

    @Test
    fun aRankingPageReadsItsWorksDropsAStandInAndPointsAtTheNextPage() = runBlocking<Unit> {
        val http = FakePixivHttp { request -> answer(if ("offset" in request.query) lastRanking else ranking) }
        val api = PixivDiscoveryApi(pixiv(http))
        val page = api.ranking("day")

        assertEquals(listOf(135000001L, 135000002L), page.items.map { it.id }, "the withheld work's stand-in is left out")
        val first = page.items.first()
        assertEquals("夕焼けの街", first.title)
        assertEquals("冬の夕方", first.caption)
        assertEquals("Hana", first.userName)
        assertEquals("https://i.pximg.net/user-profile/img/1180_170.jpg", first.userAvatarUrl)
        assertEquals(listOf("scenery", "original"), first.tags.map { it.displayName })
        assertEquals(Instant.parse("2026-12-04T15:00:01Z"), first.createdAt)
        assertEquals(20114L to 152003L, first.totalBookmarks to first.totalViews)
        assertEquals(listOf("https://i.pximg.net/img-original/img/2026/12/05/00/00/01/135000001_p0.png"), first.originalUrls)
        assertEquals(1.6, first.aspectRatio)

        assertEquals("https://app-api.pixiv.net/v1/illust/ranking?mode=day&filter=for_android&offset=30", page.next)
        val last = api.ranking("day", next = page.next)
        assertEquals(page.next, http.asked.last().url.toString(), "the next page is asked where Pixiv said")
        assertEquals(2, last.items.size)
        assertNull(last.next, "no next_url is the last page")
    }

    @Test
    fun aWorkLeavingOutItsOptionalFieldsReadsQuietDefaults() = runBlocking<Unit> {
        val bare = PixivDiscoveryApi(pixiv(FakePixivHttp { answer(ranking) })).ranking("day").items.single { it.id == 135000002L }
        assertEquals("", bare.title)
        assertEquals("", bare.caption)
        assertEquals(2290L, bare.userId)
        assertEquals("", bare.userName)
        assertNull(bare.userAvatarUrl)
        assertTrue(bare.tags.isEmpty())
        assertNull(bare.createdAt)
        assertNull(bare.series)
        assertEquals(0L to 0L, bare.totalBookmarks to bare.totalViews)
        assertEquals(1, bare.pageCount)
        assertEquals(1.0, bare.aspectRatio, "square when Pixiv gave no size")
        assertFalse(bare.isR18 || bare.isAi || bare.isBookmarked)
        assertEquals(listOf(bare.thumbnailUrl), bare.viewerUrls)
    }

    @Test
    fun anEmptyBoardAndAWorkWithoutCommentsAreEmptyLastPages() = runBlocking<Unit> {
        val board = PixivDiscoveryApi(pixiv(FakePixivHttp { answer("""{"illusts": [], "next_url": null}""") })).ranking("day_r18", next = null)
        assertTrue(board.items.isEmpty())
        assertNull(board.next)

        val quiet = """{"total_comments": 0, "comments": [], "next_url": null, "comment_access_control": 0}"""
        val comments = PixivCommentsApi(pixiv(FakePixivHttp { answer(quiet) })).comments(PixivCommentTarget.illust(135000001))
        assertTrue(comments.comments.items.isEmpty())
        assertNull(comments.comments.next)
        assertEquals(0L, comments.total)
    }

    @Test
    fun theLastPageOfCommentsSaysSoByLeavingOutNextUrl() = runBlocking<Unit> {
        val last = Fixtures.text("comments.json").replace(Regex("\"next_url\": \"[^\"]*\""), "\"next_url\": null")
        val page = PixivCommentsApi(pixiv(FakePixivHttp { answer(last) })).comments(PixivCommentTarget.illust(120), next = "https://app-api.pixiv.net/v3/illust/comments?illust_id=120&offset=30")
        assertEquals(listOf(501L, 502L, 503L), page.comments.items.map { it.id })
        assertNull(page.comments.next)
    }

    @Test
    fun bookmarkTagsReadTheirCountsSkipNamelessOnesAndEndOnTheLastPage() = runBlocking<Unit> {
        val lastTags = Fixtures.text("bookmark_tags.json").replace(Regex("\"next_url\": \"[^\"]*\""), "\"next_url\": null")
        val http = FakePixivHttp { request -> answer(if ("offset" in request.query) lastTags else Fixtures.text("bookmark_tags.json")) }
        val api = PixivBookmarkApi(pixiv(http))
        val first = api.tags("public")
        assertEquals(listOf(PixivBookmarkTag("風景", 124), PixivBookmarkTag(PIXIV_UNCLASSIFIED_TAG, 31), PixivBookmarkTag("OC", 0)), first.items)
        assertEquals(mapOf("user_id" to "77", "restrict" to "public"), http.asked.first().query)

        assertEquals(6, api.allTags("public").size, "two pages, then Pixiv says there are no more")
        assertEquals(3, http.asked.size)
    }

    @Test
    fun aNovelLeavingOutItsOptionalFieldsReadsQuietDefaults() = runBlocking<Unit> {
        val http = FakePixivHttp { answer(Fixtures.text("novel_detail.json")) }
        val novel = PixivNovelApi(pixiv(http)).detail(24000001)
        assertEquals("/v2/novel/detail" to mapOf("novel_id" to "24000001"), http.asked.single().url.encodedPath to http.asked.single().query)
        assertEquals("雪の手紙", novel.title)
        assertEquals("Ren", novel.user.name)
        assertEquals("", novel.caption)
        assertNull(novel.coverUrl)
        assertTrue(novel.tags.isEmpty())
        assertNull(novel.series)
        assertNull(novel.createdAt)
        assertEquals(0L, novel.textLength)
        assertEquals(1, novel.pageCount)
        assertEquals(0L to 0L, novel.totalBookmarks to novel.totalViews)
        assertFalse(novel.isR18 || novel.isAi || novel.isBookmarked || novel.isOriginal)
    }

    @Test
    fun pixivsErrorBodyOnASuccessIsABadResponseNotAnEmptyListOrANo() {
        for ((name, read) in reads) {
            val failure = failureOf(read, Fixtures.text("error.json"))
            assertEquals(PIXIV_NETWORK to 200, failure.network to failure.code, name)
            assertEquals(PixivFailure.BAD_RESPONSE, PixivFailure.of(failure), name)
            assertTrue("Offset must be no more than 5000" in failure.message.orEmpty(), "$name says what Pixiv said: ${failure.message}")
        }
    }

    @Test
    fun aMaintenancePageWhereAnAnswerWasIsABadResponseForEveryRead() {
        for ((name, read) in reads) {
            val failure = failureOf(read, Fixtures.text("maintenance.html"))
            assertEquals(PixivFailure.BAD_RESPONSE, PixivFailure.of(failure), name)
        }
        assertEquals(PixivFailure.NOT_FOUND, PixivFailure.of(failureOf(reads.first().second, Fixtures.text("error.json"), 404)))
    }

    @Test
    fun anAnswerWithoutAnErrorObjectIsStillAnAnswer() = runBlocking<Unit> {
        val followed = PixivSocialApi(pixiv(FakePixivHttp { answer("""{"follow_detail": {"is_followed": false, "restrict": ""}, "error": null}""") })).followDetail(9)
        assertFalse(followed.isFollowed)
        assertNull(pixivErrorIn(Fixtures.json("illusts.json")))
        assertEquals("error", pixivErrorIn(J.parse("""{"error": {"message": " "}}""")), "an error that says nothing is an error all the same")
    }
}
