package com.aimdi.xtanative.networks.pixiv

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * Pixiv's app-API answers reshaped one field at a time ([JsonMutants]): a
 * field removed, null or of another type reads as what is left, or fails as
 * a [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 */
class PixivMutantsTest {
    private fun reads(name: String, read: suspend (PixivClient) -> Any?) = readsJson(Fixtures.text(name), read)

    /** The part of discovery.json under [key], which is what one read answers. */
    private fun discovery(key: String) = Fixtures.json("discovery.json")[key].raw.toString()

    private fun readsJson(json: String, read: suspend (PixivClient) -> Any?) =
        JsonMutants.assertReads(json) { body -> runBlocking { read(pixiv(FakePixivHttp { answer(body) }, filters = PixivFilters(showR18 = true))) } }

    @Test
    fun worksReshapedNeverCrash() {
        reads("ranking_day.json") { PixivDiscoveryApi(it).ranking("day") }
        reads("illusts.json") { it.following() }
        reads("illusts.json") { PixivSearchApi(it).illusts(mapOf("word" to "風景")) }
        reads("illust_detail.json") { it.illustDetail(5) }
        reads("illust_series.json") { PixivDiscoveryApi(it).illustSeries(266067) }
        reads("ugoira_metadata.json") { it.ugoiraMetadata(5) }
    }

    @Test
    fun peopleReshapedNeverCrash() {
        reads("user_detail.json") { PixivSocialApi(it).userProfile(9) }
        reads("user_previews.json") { PixivSearchApi(it).users("hana") }
        reads("user_previews.json") { PixivSocialApi(it).userFollowing(9) }
    }

    @Test
    fun novelsReshapedNeverCrash() {
        reads("novels.json") { PixivNovelApi(it).following() }
        reads("novel_detail.json") { PixivNovelApi(it).detail(24000001) }
        reads("novel_series.json") { PixivNovelApi(it).series(77) }
    }

    @Test
    fun discoveryReshapedNeverCrashes() {
        readsJson(discovery("trend_tags")) { it.trendingTags() }
        readsJson(discovery("spotlight")) { PixivDiscoveryApi(it).spotlightArticles() }
        readsJson(discovery("context")) { PixivDiscoveryApi(it).seriesContext(5) }
        readsJson(discovery("watchlist")) { PixivDiscoveryApi(it).mangaWatchlist() }
        readsJson(discovery("watchlist")) { PixivNovelApi(it).watchlist() }
    }

    @Test
    fun commentsAndBookmarkTagsReshapedNeverCrash() {
        reads("comments.json") { PixivCommentsApi(it).comments(PixivCommentTarget.illust(5)) }
        reads("bookmark_tags.json") { PixivBookmarkApi(it).tags("public") }
    }
}
