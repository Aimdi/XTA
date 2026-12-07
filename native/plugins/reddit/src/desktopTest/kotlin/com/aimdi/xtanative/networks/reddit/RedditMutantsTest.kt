package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.jsoup.parser.Parser

/**
 * Every read of the API's JSON with an account, on answers shaped as
 * Reddit's, reshaped one field at a time ([JsonMutants]): a field removed,
 * null or of another type answers what is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 */
class RedditMutantsTest {
    private val app = RedditSession(clientId = "id")

    /** The token endpoint answers a token; every other request, [body]. */
    private fun client(body: String, token: String = tokenBody()) =
        RedditClient(FakeReddit { if (it.url.encodedPath.contains("access_token")) page(token) else page(body) })

    private fun reads(json: String, read: suspend RedditClient.() -> Unit) =
        JsonMutants.assertReads(json) { body -> runBlocking { client(body).read() } }

    @Test
    fun aListingReshapedNeverCrashes() {
        reads(listingBody(after = "t3_next", children = "$GALLERY_POST,$VIDEO_CROSSPOST,$DART_POST")) { listing("dartlang", session = app) }
    }

    @Test
    fun aThreadReshapedNeverCrashes() {
        reads(THREAD) { thread("/r/pics/comments/g1/a_gallery/", session = RedditSession(clientId = "app", userToken = "user_tok")) }
        // galleryImages reads the same thread, quietly: the parser is read on its own so a crash is not swallowed.
        JsonMutants.assertReads(THREAD) { body -> RedditJson.thread(J.parse(body)) }
    }

    @Test
    fun onePostReshapedNeverCrashes() {
        reads(listingBody(children = GALLERY_POST)) { post("/r/pics/comments/g1/a_gallery/", app) }
    }

    @Test
    fun aCommunityReshapedNeverCrashes() {
        reads(ABOUT) { about("dartlang", app) }
    }

    @Test
    fun searchesReshapedNeverCrash() {
        reads(listingBody(children = "$DART_POST,$GALLERY_POST")) { searchPosts("dart", session = app) }
        reads(listingBody(children = "$COMMUNITY,$USER")) { searchSubreddits("dart", app) }
        reads(listingBody(children = "$COMMUNITY,$USER")) { searchUsers("dart", app) }
    }

    @Test
    fun aTokenReshapedNeverCrashes() {
        JsonMutants.assertReads(tokenBody()) { token -> runBlocking { client(listingBody(), token).listing("dartlang", session = app) } }
    }

    @Test
    fun aSignInsAnswersReshapedNeverCrash() {
        val tokens = """{"access_token":"fresh","token_type":"bearer","expires_in":3600,"refresh_token":"refresh_me","scope":"identity read"}"""
        JsonMutants.assertReads(tokens) { body ->
            val auth = RedditAuth(FakeReddit { page(body) })
            runBlocking { auth.exchangeCode(clientId = "my_id", code = "abc123") }
        }
        JsonMutants.assertReads(tokens) { body -> runBlocking { RedditAuth(FakeReddit { page(body) }).accessToken(clientId = "my_id", refreshToken = "refresh_me") } }
        JsonMutants.assertReads("""{"name":"reader","id":"abc","created_utc":1700000000.0,"total_karma":12}""") { body ->
            runBlocking { RedditAuth(FakeReddit { page(body) }).accountName("fresh") }
        }
    }

    /**
     * A www search page with the tracking context of its first result of
     * [kind] (the JSON each result carries in an attribute, which names it)
     * reshaped by [JsonMutants], read by [read].
     */
    private fun searchContextReads(name: String, kind: String, read: (String) -> Unit) {
        val page = fixture(name)
        val attribute = Regex("""data-faceplate-tracking-context="([^"]*)"""").findAll(page).map { it.groups[1]!! }
            .first { J.parse(Parser.unescapeEntities(it.value, true))[kind].exists }
        val escape = { json: String -> json.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;") }
        JsonMutants.assertReads(Parser.unescapeEntities(attribute.value, true)) { json -> read(page.replaceRange(attribute.range, escape(json))) }
    }

    @Test
    fun theContextOfAWwwSearchResultReshapedNeverCrashes() {
        searchContextReads("search_posts.html", "post") { RedditWwwSearch.posts(it) }
        searchContextReads("search_communities.html", "subreddit") { RedditWwwSearch.communities(it) }
        searchContextReads("search_people.html", "profile") { RedditWwwSearch.people(it) }
    }

    private companion object {
        const val GALLERY_POST =
            """{"kind":"t3","data":{"id":"g1","title":"A gallery","subreddit":"pics","author":"snapper","score":88,"num_comments":2,""" +
                """"created_utc":1769000000.0,"permalink":"/r/pics/comments/g1/a_gallery/","url":"https://www.reddit.com/gallery/g1",""" +
                """"is_self":false,"over_18":false,"spoiler":true,"stickied":false,"link_flair_text":" OC ","domain":"reddit.com",""" +
                """"thumbnail":"https://b.thumbs.redditmedia.com/g1.jpg","selftext":"",""" +
                """"gallery_data":{"items":[{"media_id":"two","id":2},{"media_id":"one","id":1}]},"media_metadata":{""" +
                """"one":{"status":"valid","e":"Image","m":"image/jpg","p":[{"y":108,"x":108,"u":"https://preview.redd.it/one.jpg?width=108&amp;s=a"},""" +
                """{"y":640,"x":640,"u":"https://preview.redd.it/one.jpg?width=640&amp;s=b"}],"s":{"y":4000,"x":4000,"u":"https://preview.redd.it/one.jpg?width=4000&amp;s=c"},"id":"one"},""" +
                """"two":{"status":"valid","e":"AnimatedImage","m":"image/gif","p":[{"y":108,"x":108,"u":"https://preview.redd.it/two.gif?width=108&amp;s=d"}],""" +
                """"s":{"y":480,"x":480,"gif":"https://i.redd.it/two.gif","mp4":"https://preview.redd.it/two.gif?format=mp4&amp;s=e"},"id":"two"}},""" +
                """"preview":{"images":[{"source":{"url":"https://preview.redd.it/p.jpg?width=2000&amp;s=f","width":2000,"height":1000},""" +
                """"resolutions":[{"url":"https://preview.redd.it/p.jpg?width=640&amp;s=g","width":640,"height":320},""" +
                """{"url":"https://preview.redd.it/p.jpg?width=1080&amp;s=h","width":1080,"height":540}],"id":"p"}],"enabled":true}}}"""

        const val VIDEO_CROSSPOST =
            """{"kind":"t3","data":{"id":"v2","title":"A video","subreddit":"videos","permalink":"/r/videos/comments/v2/a_video/",""" +
                """"url":"https://v.redd.it/abc","is_self":false,"secure_media":null,"media":null,"crosspost_parent_list":[{"id":"v1",""" +
                """"secure_media":{"reddit_video":{"dash_url":"https://v.redd.it/abc/DASHPlaylist.mpd?a=1&amp;v=1","fallback_url":"https://v.redd.it/abc/DASH_720.mp4",""" +
                """"width":1280,"height":720,"duration":31,"is_gif":false}}}]}}"""

        val THREAD = "[" + listingBody(children = GALLERY_POST) + "," +
            """{"kind":"Listing","data":{"after":null,"children":[""" +
            """{"kind":"t1","data":{"id":"c1","author":"someone","body":"Nice! ![gif](giphy|abc)","score":3,"created_utc":1769000000.0,""" +
            """"is_submitter":false,"author_flair_text":"Flair ","permalink":"/r/pics/comments/g1/a_gallery/c1/","replies":{"kind":"Listing","data":{"children":[""" +
            """{"kind":"t1","data":{"id":"c2","author":"snapper","body":"Thanks","score":1,"created_utc":1769000100,"is_submitter":true,""" +
            """"permalink":"/r/pics/comments/g1/a_gallery/c2/","replies":""}},""" +
            """{"kind":"more","data":{"count":4,"id":"m1","children":["c3","c4"]}}]}}}},""" +
            """{"kind":"more","data":{"count":12,"id":"m2","children":["c5"]}}]}}]"""

        const val ABOUT =
            """{"kind":"t5","data":{"display_name":"dartlang","title":"The Dart Programming Language","public_description":"All things Dart.",""" +
                """"description":"Longer","subscribers":104532,"active_user_count":1204,"over18":false,""" +
                """"community_icon":"https://styles.redditmedia.com/t5_2s30g/styles/communityIcon.png?width=256&amp;s=x","icon_img":""}}"""

        const val COMMUNITY =
            """{"kind":"t5","data":{"display_name":"HuTaoMains","display_name_prefixed":"r/HuTaoMains","public_description":"For Hu Tao",""" +
                """"subscribers":12000,"community_icon":"https://styles.redditmedia.com/t5_ht/styles/communityIcon.png?width=64&s=sig","icon_img":""}}"""

        const val USER = """{"kind":"t2","data":{"name":"hutao","total_karma":321,"link_karma":20}}"""
    }
}
