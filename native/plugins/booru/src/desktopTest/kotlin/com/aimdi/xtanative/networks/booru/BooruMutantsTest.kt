package com.aimdi.xtanative.networks.booru

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.booru.BooruEngine.DANBOORU
import com.aimdi.xtanative.networks.booru.BooruEngine.E621
import com.aimdi.xtanative.networks.booru.BooruEngine.GELBOORU_V2
import com.aimdi.xtanative.networks.booru.BooruEngine.MOEBOORU
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test

/**
 * Every engine's answers reshaped one field at a time ([JsonMutants]): a
 * field removed, null or of another type reads as what is left, never a
 * crash.
 */
class BooruMutantsTest {
    private fun reads(name: String, read: (J) -> Unit) = JsonMutants.assertReads(Fixtures.text(name)) { read(J.parse(it)) }

    @Test
    fun everyEnginesPostsReshapedNeverCrash() {
        reads("danbooru_posts.json") { BooruParser.posts(it, DANBOORU, "https://danbooru.donmai.us") }
        reads("moebooru_posts.json") { BooruParser.posts(it, MOEBOORU, "https://yande.re") }
        reads("gelbooru_posts.json") { BooruParser.posts(it, GELBOORU_V2, "https://gelbooru.com") }
        reads("safebooru_posts.json") { BooruParser.posts(it, GELBOORU_V2, "https://safebooru.org") }
        reads("rule34_posts.json") { BooruParser.posts(it, GELBOORU_V2, "https://api.rule34.xxx") }
        reads("e621_posts.json") { BooruParser.posts(it, E621, "https://e621.net") }
    }

    @Test
    fun tagRowsReshapedNeverCrash() {
        reads("danbooru_tags.json") { BooruDetailParser.tagInfo(BooruTagReply.Json(it), DANBOORU) }
        reads("gelbooru_tags.json") { BooruDetailParser.tagInfo(BooruTagReply.Json(it), GELBOORU_V2) }
        reads("e621_tags.json") { BooruDetailParser.tagInfo(BooruTagReply.Json(it), E621) }
        reads("moebooru_post_tags.json") { BooruDetailParser.tagInfo(BooruTagReply.Json(it), MOEBOORU) }
        reads("danbooru_autocomplete.json") { BooruParser.autocomplete(it) }
        reads("danbooru_related_tag.json") { root -> BooruEngine.entries.forEach { BooruDetailParser.relatedTags(root, it) } }
    }

    @Test
    fun detailsReshapedNeverCrash() {
        reads("danbooru_wiki_pages.json") { BooruDetailParser.wiki(it, "blue_eyes") }
        reads("moebooru_wiki.json") { BooruDetailParser.wiki(it, "blue_sky") }
        reads("danbooru_comments.json") { BooruDetailParser.comments(it) }
        reads("e621_comments.json") { BooruDetailParser.comments(it) }
        reads("moebooru_comments.json") { BooruDetailParser.comments(it) }
        reads("danbooru_artists.json") { BooruDetailParser.artist(it, "kantoku") }
        reads("danbooru_pools.json") { BooruDetailParser.pools(it) }
        reads("danbooru_notes.json") { BooruDetailParser.notes(it) }
    }
}
