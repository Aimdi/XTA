package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XReadException
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.parse.XDrawn
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

/**
 * Every read [XClient] makes of X, answered with X's recorded answer changed
 * each way [JsonMutants] changes one, or cut short or swapped for something
 * that is no answer at all. Whatever X sends, a read returns what it could
 * read, or throws one of the failures X's reads throw on purpose
 * ([XReadException]), never anything else, and what it returned is drawn
 * ([XDrawn]). This holds the client's own reading (a profile's reason, a
 * list's name, a translation's error) and the transport's (X's error codes
 * in a 200) to the rule the parsers keep.
 */
class XClientMutationTest {
    private fun fixture(name: String): JsonElement = J.parse(javaClass.getResource("/x/$name")!!.readText()).raw!!

    private fun sample(json: String): JsonElement = J.parse(json).raw!!

    /** [root]'s node at [from], alone at [to]: a recorded answer as another endpoint wraps the same timeline. */
    private fun moved(root: JsonElement, from: List<String>, to: List<String>): JsonElement =
        to.foldRight(from.fold(J(root)) { node, key -> node[key] }.raw!!) { key, inner -> JsonObject(mapOf(key to inner)) }

    private val account = XAccount("ct0-a", "a", mapOf("Cookie" to "auth_token=a; ct0=ct0-a", "x-csrf-token" to "ct0-a"))

    /** A client X answers [answer] to, whatever it is asked. */
    private fun client(answer: String): XClient {
        val x = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = XResponse(200, answer)
            override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String) = XResponse(200, answer)
        }
        return XClient(x, { listOf(account) }, XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }), clock = { 1_700_000_000_000L })
            .also { it.translationWaitMillis = 0 }
    }

    /** A read of [answer] by [read], named [name]. */
    private class Read(val name: String, val answer: JsonElement, val read: suspend XClient.() -> Unit)

    /** How many mutants of each answer a read is given: fewer than a parser's, as each goes through the whole client. */
    private val cap = JsonMutants.cap(400)

    /** [text] as X has answered with something else in its place: cut short, empty, a web page, another kind of JSON. */
    private fun broken(text: String): List<Pair<String, String>> =
        (1..9).map { text.length * it / 10 }.distinct().map { "cut at $it of ${text.length}" to text.take(it) } + listOf(
            "empty" to "",
            "a web page" to "<!DOCTYPE html><html><body>Something went wrong</body></html>",
            "null" to "null",
            "a list" to "[]",
            "a string" to "\"x\"",
        )

    /**
     * Runs each of [reads] on its answer as recorded, which has to read
     * without any failure, then on the answer broken as a whole ([broken])
     * and on each of its mutants, and fails with the first that threw
     * anything but X's typed failures.
     */
    private fun check(vararg reads: Read) {
        val failures = ArrayList<String>()
        for (read in reads) {
            val text = read.answer.toString()
            runBlocking { client(text).(read.read)() }
            val answers = broken(text).asSequence() + JsonMutants.of(read.answer, cap).asSequence().map { m -> m.toString() to m.apply(read.answer).toString() }
            var count = 0
            for ((change, answer) in answers) {
                count++
                try {
                    runBlocking { client(answer).(read.read)() }
                } catch (_: XReadException) {
                } catch (t: Throwable) {
                    val at = t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative.core") && !it.className.contains("Test") }
                    failures += "${read.name}: $change: threw $t at $at"
                }
            }
            println("${read.name}: $count mutants")
        }
        assertTrue(failures.isEmpty(), "${failures.size} changes failed:\n" + failures.take(25).joinToString("\n"))
    }

    // ---- profiles and pages of people ----

    @Test
    fun aProfileReadsWhateverXSends() {
        for (name in listOf("user_modern.json", "user_legacy.json")) {
            check(
                Read("profile $name", fixture(name)) { XDrawn.user(profile("@a").first) },
                Read("profileById $name", fixture(name)) { XDrawn.user(profileById("1").first) },
            )
        }
    }

    @Test
    fun pagesOfPeopleReadWhateverXSends() {
        for (name in listOf("retweeters.json", "retweeters_module.json")) {
            val answer = fixture(name)
            fun at(vararg path: String) = moved(answer, listOf("data", "retweeters_timeline"), path.toList())
            check(
                Read("reposters $name", answer) { XDrawn.users(reposters("1")) },
                Read("following $name", at("data", "user", "result", "timeline")) { XDrawn.users(following("1")) },
                Read("followers $name", at("data", "user", "result", "timeline")) { XDrawn.users(followers("1")) },
                Read("searchUsers $name", at("data", "search_by_raw_query", "search_timeline")) { XDrawn.users(searchUsers("q")) },
                Read("listMembers $name", at("data", "list", "members_timeline")) { XDrawn.users(listMembers("1")) },
            )
        }
        check(Read("listInfo", sample("""{"data":{"list":{"name":"Flutter folks","member_count":42,"id_str":"77"}}}""")) { listInfo("77") })
    }

    // ---- timelines ----

    @Test
    fun aProfilesTabsReadWhateverXSends() {
        for (name in listOf("user_originals_page.json", "user_tweets_subscriber_previews.json")) {
            val answer = fixture(name)
            check(
                Read("userPosts $name", answer) { XDrawn.page(userPosts("1")) },
                Read("userReposts $name", answer) { XDrawn.page(userReposts("1")) },
                Read("userReplies $name", answer) { XDrawn.page(userReplies("1")) },
                Read("userMedia $name", answer) { XDrawn.page(userMedia("1")) },
            )
        }
    }

    @Test
    fun homeAndSearchReadWhateverXSends() {
        val entries = fixture("user_tweets_add_entries.json")
        val home = sample("""{"data":{"home":{"home_timeline_urt":{"instructions":[{"type":"TimelineAddEntries","entries":${J(entries)["entries"].raw}}]}}}}""")
        val search = moved(fixture("user_originals_page.json"), listOf("data", "user", "result", "timeline"), listOf("data", "search_by_raw_query", "search_timeline"))
        check(
            Read("homeTimeline", home) { XDrawn.page(homeTimeline(account)) },
            Read("search", search) { XDrawn.page(search("q")) },
            Read("search Media", search) { XDrawn.page(search("q", product = "Media")) },
            Read("quotes", search) { XDrawn.page(quotes("1")) },
        )
    }

    @Test
    fun anOpenedPostReadsWhateverXSends() {
        val poll = fixture("tweet_result_image_poll.json")
        val withPoll = sample(
            """{"data":{"threaded_conversation_with_injections_v2":{"instructions":[{"type":"TimelineAddEntries","entries":[
            {"entryId":"tweet-${J(poll)["rest_id"].string}","content":{"entryType":"TimelineTimelineItem","itemContent":{"itemType":"TimelineTweet","tweet_results":{"result":$poll}}}}]}]}}}""",
        )
        check(
            Read("conversation tweet_detail_subscriber_preview.json", fixture("tweet_detail_subscriber_preview.json")) { XDrawn.page(conversation("1")) },
            Read("conversation tweet_result_image_poll.json", withPoll) { XDrawn.page(conversation("1")) },
            Read(
                "translate",
                sample(
                    """{"result":{"text":"Bonjour @someone #tag https://t.co/a","entities":{"user_mentions":[{"screen_name":"someone","indices":[8,17]}],
                    "hashtags":[{"text":"tag","indices":[18,22]}],"urls":[{"url":"https://t.co/a","expanded_url":"https://example.com","display_url":"example.com","indices":[23,37]}],
                    "media":[]}},"error":null}""",
                ),
            ) { translate("1", "fr") },
        )
    }

    // ---- communities ----

    @Test
    fun communitiesReadWhateverXSends() = check(
        Read("community", fixture("community.json")) { community("1") },
        Read("communityPosts", fixture("community_timeline_cards.json")) { XDrawn.page(communityPosts("1")) },
        Read("communityMembers", fixture("community_members.json")) { XDrawn.users(communityMembers("1")) },
        Read("searchCommunities", fixture("community_search.json")) { searchCommunities("q") },
    )

    // ---- trends, Spaces and broadcasts ----

    @Test
    fun trendsSpacesAndBroadcastsReadWhateverXSends() = check(
        Read(
            "trendPlaces",
            sample("""[{"name":"Paris","woeid":615702,"country":"France","countryCode":"FR","parentid":23424819,"url":null,"placeType":{"code":7,"name":"Town"}},{"name":"Worldwide","woeid":1}]"""),
        ) { trendPlaces() },
        Read(
            "trends",
            sample(
                """[{"trends":[{"name":"#Flutter","query":"%23Flutter","tweet_volume":12000,"url":"http://x.com/search?q=%23Flutter","promoted_content":null},{"name":"Kotlin","query":"Kotlin"}],
                "as_of":"2026-10-30T12:00:00Z","created_at":"Fri Oct 30 11:55:00 +0000 2026","locations":[{"name":"Worldwide","woeid":1}]}]""",
            ),
        ) { trends(1) },
        Read(
            "audioSpace",
            sample(
                """{"data":{"audioSpace":{"metadata":{"rest_id":"1yoKMZ","state":"Ended","title":"Late night","media_key":"28_space",
                "started_at":1761800000000,"ended_at":"1761803600000","scheduled_start":1761790000000,"total_live_listeners":420,
                "is_space_available_for_replay":true,"creator_results":{"result":{"rest_id":"9","core":{"screen_name":"host","name":"Host"}}}}}}}""",
            ),
        ) { audioSpace("1yoKMZ")?.creator?.let(XDrawn::user) },
        Read("broadcastMediaKey", sample("""{"broadcasts":{"1Ab":{"media_key":"28_1Ab","state":"ENDED"}}}""")) { broadcastMediaKey("1Ab") },
        Read("liveStreamUrl", sample("""{"source":{"noRedirectPlaybackUrl":"https://example.com/a.m3u8","status":"LIVE"}}""")) { liveStreamUrl("28_1Ab") },
    )
}
