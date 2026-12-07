package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Meta's answers reshaped one field at a time ([JsonMutants]): the app and
 * cookie APIs' JSON, guest GraphQL, and the JSON a public page carries in
 * its `data-sjs` scripts. A field removed, null or of another type reads as
 * what is left, or fails as a [ThreadsException] or a
 * [NetworkRequestException], never a crash.
 */
class ThreadsMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is ThreadsException || it is NetworkRequestException }
    private val optedIn = ThreadsSession(COOKIES, useSessionApis = true)
    private val sjs = Regex("""<script type="application/json"[^>]*data-sjs>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    private fun kept() = ThreadsMemory.InMemory(ThreadsKept(userIds = mapOf("instagram" to "63404918397", "zuck" to "314216")))

    /** [read] by a client whose every request is answered [answer] of the mutant. */
    private fun reads(json: String, session: ThreadsSession = ThreadsSession(), answer: (Asked, String) -> XResponse = { _, body -> ok(body) }, read: suspend ThreadsDirectClient.() -> Unit) =
        JsonMutants.assertReads(json, typed) { body -> runBlocking { direct(FakeMeta { answer(it, body) }, session, kept()).read() } }

    /** [read] on [name]'s public page with each of its `data-sjs` scripts reshaped in turn, the others as they were. */
    private fun pageReads(name: String, read: suspend ThreadsDirectClient.() -> Unit) =
        pageMutants(name) { page -> runBlocking { direct(FakeMeta { ok(page) }, memory = kept()).read() } }

    /** [read] on [name] with each of its `data-sjs` scripts reshaped in turn, the others as they were. */
    private fun pageMutants(name: String, read: (String) -> Unit) {
        val page = fixture(name)
        val scripts = sjs.findAll(page).map { it.groupValues[1] }.toList()
        assertTrue(scripts.isNotEmpty(), "$name carries its JSON")
        scripts.forEach { script -> JsonMutants.assertReads(script, typed) { json -> read(page.replace(script, json)) } }
    }

    @Test
    fun theAppTimelineReshapedNeverCrashes() {
        reads(fixture("app_timeline.json"), ThreadsSession(bearer = "IGT:2:secret")) { followingTimeline() }
        JsonMutants.assertReads(fixture("app_timeline.json")) { body -> ThreadsParser.feed(J.parse(body)) }
    }

    @Test
    fun theCookieApisReshapedNeverCrash() {
        reads(fixture("text_feed.json"), optedIn) { userThreads("instagram") }
        reads(fixture("users_search.json"), ThreadsSession(COOKIES)) { searchUsers("instagram") }
        reads(fixture("friendships_followers.json"), ThreadsSession(COOKIES)) { people(ThreadsPeopleList.FOLLOWERS, "63404918397") }
        reads(fixture("user_info.json"), optedIn, { asked, body -> if (asked.path == "/@instagram") XResponse(404, "") else ok(body) }) { profile("instagram") }
        reads("""{"user":{"pk":2000000001,"username":"reader.me","full_name":"A Reader"},"status":"ok"}""", ThreadsSession(COOKIES)) { currentUser() }
    }

    @Test
    fun guestGraphqlReshapedNeverCrashes() {
        reads(fixture("graphql_profile_threads.json"), answer = { asked, body -> ok(if (asked.method == "GET") profilePage() else body) }) { guestAccount("zuck") }
        JsonMutants.assertReads(fixture("graphql_profile_threads.json")) { body -> ThreadsParser.graphqlFeed(J.parse(body)) }
        JsonMutants.assertReads(fixture("user_info.json")) { body -> ThreadsParser.profile(J.parse(body)["user"]) }
    }

    @Test
    fun publicPagesReshapedNeverCrash() {
        pageReads("profile_page.html") { guestProfile("zuck") }
        pageReads("post_page.html") { postChains("https://www.threads.com/@zuck/post/DPzuck0002") }
        pageReads("post_page_queries.html") { postPage("https://www.threads.com/@zuck/post/DPzuck0002") }
        pageReads("replies_page.html") { guestReplies("zuck") }
        pageReads("search_page.html") { searchPosts("kiln", recent = true) }
    }

    @Test
    fun nextPagesReshapedNeverCrash() {
        pageMutants("paging_profile_page.html") { page ->
            ThreadsNextPages.first(page) { true }
            ThreadsPages.chains(page)
        }
        val next = ThreadsNextPages.first(fixture("paging_profile_page.html")) { true }!!
        val guard = "for (;;);"
        JsonMutants.assertReads(fixture("paging_next_answer.json").removePrefix(guard)) { body ->
            val roots = ThreadsNextPages.answer(guard + body)
            ThreadsPages.chainsIn(roots)
            roots.forEach { ThreadsNextPages.after(next, it) }
        }
    }

    @Test
    fun otherReadersReshapedNeverCrash() {
        JsonMutants.assertReads(fixture("rsshub_feed.json"), typed) { body ->
            ThreadsRssHub.parseFeed(J.parse(body), "zuck")
            runBlocking { ThreadsRssHub(FakeMeta { ok(body) }).account("https://rsshub.example.org/", "zuck") }
        }
        JsonMutants.assertReads(fixture("xy_profile.json")) { body -> ThreadsXy.profileOf(J.parse(body)) }
    }

    @Test
    fun theXyServersAnswersReshapedNeverCrash() {
        val xy: (Throwable) -> Boolean = { it is ThreadsXyException }
        val base = "https://xy.example.org"
        JsonMutants.assertReads(fixture("xy_profile.json"), xy) { body -> runBlocking { ThreadsXy(FakeMeta { ok(body) }).profile(base, "token", "zuck") } }
        JsonMutants.assertReads("""{"user_id":"314216","post_id":"3141592653589793238","thread_id":"3141592653589793238","ok":true}""", xy) { body ->
            val server = ThreadsXy(FakeMeta { ok(body) })
            runBlocking {
                server.health(base)
                server.userId(base, "token", "zuck")
                server.postId(base, "token", "DPzuck0002")
                server.threadId(base, "token", "3141592653589793238")
            }
        }
        JsonMutants.assertReads("""{"error":"upstream_failed","message":"Threads did not answer","upstream":"threads.com"}""", { true }) { body ->
            val refused = runCatching { runBlocking { ThreadsXy(FakeMeta { XResponse(502, body) }).profile(base, "token", "zuck") } }.exceptionOrNull()
            check(refused is ThreadsXyException) { "an error answer fails as the server's: $refused" }
        }
    }

    @Test
    fun metasWarningsReshapedNeverCrash() {
        listOf(fixture("session_fail.json"), """{"message":"login_required","logout_reason":3,"require_login":true,"checkpoint_url":"https://www.threads.com/challenge/"}""").forEach { warning ->
            JsonMutants.assertReads(warning) { body -> listOf(200, 400, 401, 403, 429).forEach { code -> ThreadsAccountSignals.ofAnswer(code, body) } }
        }
    }
}
