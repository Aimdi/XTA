package com.aimdi.xtanative.mockx

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLDecoder

/** What the stand-in for X sends back for one request; [fixture] is the recorded file [body] came from, null when the stand-in wrote it itself. */
data class MockAnswer(val status: Int, val body: String, val fixture: String? = null) {
    val answered: Boolean get() = status == 200
}

/**
 * The recorded answers of one X operation, picked by the variable [key] that
 * names the account, post or community (null when one fixture answers every
 * request). [fixtures] are paths under fixtures/ by the lowercased value of
 * [key], or under `*` for any value. [missing] is X's answer for something
 * that does not exist, sent for a value without a fixture; without one, such
 * a request is not answered. Where one variable does not name the answer (a
 * search has a query and a tab), [named] reads the name from them all.
 * [pages] are the later pages recorded, each by the cursor that asks for it;
 * any other cursor is past the end of the list.
 */
data class MockRoute(
    val fixtures: Map<String, String>,
    val key: String? = null,
    val missing: String? = null,
    val named: ((Map<String, JsonElement>) -> String)? = null,
    val pages: Map<String, String> = emptyMap(),
)

/**
 * A request as the stand-in reads it: the X address the app meant, taken back
 * from `<server>/<host>/<path>` (:ui's data/MockX.kt sends it so). [shown] is
 * that address whole, for the log.
 */
data class XRequest(val path: String, val query: String?, val shown: String) {
    companion object {
        fun of(rawPath: String, rawQuery: String?): XRequest {
            val segments = rawPath.split('/').filter { it.isNotEmpty() }
            val asked = if (rawQuery == null) "" else "?$rawQuery"
            if (segments.isEmpty()) return XRequest(rawPath, rawQuery, rawPath + asked)
            val path = "/" + segments.drop(1).joinToString("/")
            return XRequest(path, rawQuery, "https://${segments.first()}$path$asked")
        }
    }
}

/**
 * A stand-in for X that answers from recorded responses, which [read] hands
 * it by their path: [routes] by GraphQL operation, [rest] by the path of a
 * REST read. Anything it was not given an answer for gets a 501 saying what
 * is missing. It answers reads alone: nothing here stands in for a write.
 */
class MockX(
    private val routes: Map<String, MockRoute> = ROUTES,
    private val read: (String) -> String = ::recorded,
    private val rest: Map<String, String> = REST,
) {
    fun answer(method: String, request: XRequest): MockAnswer {
        if (method == "POST" && request.path == "/1.1/guest/activate.json") return MockAnswer(200, """{"guest_token":"1"}""")
        if (method == "GET") rest[request.path]?.let { return MockAnswer(200, json(it).toString(), fixture = it) }
        val operation = GRAPHQL.matchEntire(request.path)?.groupValues?.get(1)
        val route = routes[operation]
        if (operation == null || route == null) {
            return MockAnswer(501, "The stand-in for X has no answer for $method ${request.shown}. It answers ${known()}.")
        }
        val variables = variablesOf(request.query)
        val value = route.named?.invoke(variables) ?: route.key?.let { shown(variables[it]).lowercase() }
        val path = route.fixtures[value] ?: route.fixtures["*"]
        if (path == null) {
            return route.missing?.let { MockAnswer(200, it) }
                ?: MockAnswer(501, "No $operation recorded for ${route.key} \"$value\": only ${route.fixtures.keys.joinToString(", ")}.")
        }
        val cursor = variables["cursor"]?.takeUnless { it is JsonNull } ?: return MockAnswer(200, json(path).toString(), fixture = path)
        val later = route.pages[shown(cursor)] ?: return MockAnswer(200, endOfList(json(path)).toString(), fixture = path)
        return MockAnswer(200, json(later).toString(), fixture = later)
    }

    private fun json(path: String): JsonElement = Json.parseToJsonElement(read(path))

    private fun known() = (routes.keys + rest.keys + "the guest token").joinToString(", ")

    companion object {
        private val GRAPHQL = Regex("""^(?:/i/api)?/graphql/[\w-]+/(\w+)$""")
        private const val FLUTTER_COMMUNITY = "1472249315724771329"
        /** The made-up list the stand-in answers for (fixtures/List). */
        const val MOCK_LIST = "1500000000000000001"

        /** The recorded post the stand-in has replies for (fixtures/TweetDetail/conversation.json): the first of the feed. */
        const val MOCK_CONVERSATION = "2095951992489152745"

        /** The search the stand-in finds nothing for, on every tab. */
        const val EMPTY_SEARCH = "nothingtofind"
        private const val EMPTY_USER_TIMELINE =
            """{"data":{"user":{"result":{"__typename":"User","timeline":{"timeline":{"instructions":[]}}}}}}"""

        /** Everything the checks open, answered from fixtures/. */
        val ROUTES: Map<String, MockRoute> = linkedMapOf(
            "UserByScreenName" to MockRoute(
                linkedMapOf(
                    "quax_tests" to "UserByScreenName/modern.json",
                    "quax_tests_2" to "UserByScreenName/quax_tests_2.json",
                    "x" to "UserByScreenName/ok.json",
                ),
                key = "screen_name",
                missing = """{"data":{}}""",
            ),
            // The same accounts by id, as a profile opened from a post (or a follow known by id) reads them.
            "UserByRestId" to MockRoute(
                linkedMapOf(
                    "2095909295913103360" to "UserByScreenName/modern.json",
                    "2095914123905118211" to "UserByScreenName/quax_tests_2.json",
                    "783214" to "UserByScreenName/ok.json",
                ),
                key = "userId",
                missing = """{"data":{}}""",
            ),
            "UserOriginalsTimeline" to MockRoute(mapOf("*" to "UserOriginalsTimeline/page.json")),
            "UserTweetsAndReplies" to MockRoute(mapOf("*" to "UserOriginalsTimeline/page.json")),
            // The Posts tab reads reposts beside the posts; the recorded accounts repost nothing.
            "UserRepostsTimeline" to MockRoute(emptyMap(), missing = EMPTY_USER_TIMELINE),
            // Made up from the recorded ones: the three recorded accounts as anyone's follows, and
            // the Flutter community's posts as anyone's media, so those screens open offline.
            "UserMedia" to MockRoute(mapOf("*" to "UserMedia/page.json")),
            "Following" to MockRoute(mapOf("*" to "Follows/page.json")),
            "Followers" to MockRoute(mapOf("*" to "Follows/page.json")),
            // The feed's first post with made-up replies under it: threads, a reply to a reply, and the
            // replies X keeps behind "Show more replies", which that cursor asks for.
            "TweetDetail" to MockRoute(
                linkedMapOf(
                    "2105589900078641579" to "TweetDetail/subscriber_preview.json",
                    MOCK_CONVERSATION to "TweetDetail/conversation.json",
                ),
                key = "focalTweetId",
                missing = """{"data":{"threaded_conversation_with_injections_v2":{"instructions":[]}}}""",
                pages = mapOf("MOCK-REPLIES-MORE" to "TweetDetail/conversation_more.json"),
            ),
            // The recorded accounts as whoever reposted a post.
            "Retweeters" to MockRoute(mapOf("*" to "Retweeters/page.json")),
            // Made up in the shape X answers a search: posts by the test accounts on Top and Latest
            // (with a second page), the Flutter community's media, the recorded accounts as people.
            // Home and the groups search too (from:a OR from:b), and get the recorded posts.
            "SearchTimeline" to MockRoute(
                linkedMapOf(
                    "posts" to "SearchTimeline/posts.json",
                    "feed" to "SearchTimeline/feed.json",
                    "media" to "SearchTimeline/media.json",
                    "people" to "SearchTimeline/people.json",
                    "nothing" to "SearchTimeline/nothing.json",
                ),
                key = "rawQuery",
                named = ::searched,
                pages = mapOf("MOCK-SEARCH-PAGE-2" to "SearchTimeline/posts_page2.json"),
            ),
            // The Flutter community's posts as the account's For you.
            "HomeTimeline" to MockRoute(mapOf("*" to "HomeTimeline/page.json")),
            "CommunityQuery" to MockRoute(
                mapOf(FLUTTER_COMMUNITY to "Community/community.json"),
                key = "communityId",
                missing = """{"data":{"communityResults":{}}}""",
            ),
            "CommunityTweetsTimeline" to MockRoute(mapOf(FLUTTER_COMMUNITY to "Community/timeline.json"), key = "communityId"),
            "membersSliceTimeline_Query" to MockRoute(mapOf(FLUTTER_COMMUNITY to "Community/members.json"), key = "communityId"),
            "CommunitiesSearchQuery" to MockRoute(mapOf("*" to "Community/search.json")),
            // A made-up list of the recorded accounts, opened by its link (x.com/i/lists/<MOCK_LIST>).
            "ListByRestId" to MockRoute(mapOf(MOCK_LIST to "List/list.json"), key = "listId", missing = """{"data":{}}"""),
            "ListMembers" to MockRoute(mapOf(MOCK_LIST to "List/members.json"), key = "listId"),
        )

        /** The REST reads answered, by path: made-up trends, and the places that have them. */
        val REST: Map<String, String> = linkedMapOf(
            "/1.1/trends/available.json" to "trends/available.json",
            "/1.1/trends/place.json" to "trends/place.json",
        )

        /**
         * Which recorded search answers [variables]: by the tab asked for, and on
         * Top and Latest by the query. The posts quoting a post are a search as
         * well; nobody quotes the stand-in's.
         */
        private fun searched(variables: Map<String, JsonElement>): String {
            val query = shown(variables["rawQuery"]).trim().lowercase()
            val product = shown(variables["product"])
            return when {
                query == EMPTY_SEARCH || "quoted_tweet_id:" in query -> "nothing"
                product == "People" -> "people"
                product == "Media" -> "media"
                "from:" in query -> "feed"
                else -> "posts"
            }
        }

        /** The lists a later page of a timeline fills; the page after the last recorded one comes back with them empty, which ends the list. */
        private val PAGED_LISTS = setOf("entries", "moduleItems", "items_results")

        private fun recorded(path: String): String =
            checkNotNull(MockX::class.java.getResourceAsStream("/fixtures/$path")) { "no fixture $path" }.use { it.readBytes().decodeToString() }

        /** The `variables` of a query, the last one where it is given twice; nothing when it is not a JSON object. */
        private fun variablesOf(query: String?): Map<String, JsonElement> {
            val raw = query.orEmpty().split('&').lastOrNull { it.substringBefore('=') == "variables" } ?: return emptyMap()
            return runCatching {
                Json.parseToJsonElement(URLDecoder.decode(raw.substringAfter('=', ""), Charsets.UTF_8)) as? JsonObject
            }.getOrNull().orEmpty()
        }

        private fun shown(value: JsonElement?): String = when (value) {
            null, JsonNull -> ""
            is JsonPrimitive -> value.content
            else -> value.toString()
        }

        private fun endOfList(json: JsonElement): JsonElement = when (json) {
            is JsonObject -> JsonObject(json.mapValues { (key, value) -> if (key in PAGED_LISTS) JsonArray(emptyList()) else endOfList(value) })
            is JsonArray -> JsonArray(json.map(::endOfList))
            else -> json
        }
    }
}
