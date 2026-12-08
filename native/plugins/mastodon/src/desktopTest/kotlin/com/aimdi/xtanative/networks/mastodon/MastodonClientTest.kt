package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray

/** The client against stand-in instances, as XTA's mastodon_client_test.dart and mastodon_instances_test.dart check it. */
class MastodonClientTest {
    private fun client(fake: FakeMastodon, timeout: Long = 8_000, fallback: Long = 4_000) = MastodonClient(fake, timeout, fallback)

    private fun failureOf(block: suspend () -> Unit): MastodonFailure? {
        val error = assertFailsWith<Exception> { runBlocking { block() } }
        return MastodonFailure.of(error)
    }

    private val seed = MastodonPost(id = "22", acct = "b@other.social", authorName = "B", text = "Root", url = "https://other.social/@b/22")

    // ---- single reads ----

    @Test
    fun verifyAsksTheV2InstanceEndpoint() = runBlocking {
        val fake = FakeMastodon { ok(obj("domain" to "mastodon.social")) }
        client(fake).verify("https://mastodon.social")
        assertEquals(listOf("mastodon.social/api/v2/instance"), fake.paths)
    }

    @Test
    fun verifyFallsBackToV1WhereV2IsMissing() = runBlocking {
        val fake = FakeMastodon { if (it.path == "/api/v2/instance") answer(404, "missing") else ok(obj("uri" to "https://old.example")) }
        client(fake).verify("old.example")
        assertEquals(listOf("old.example/api/v2/instance", "old.example/api/v1/instance"), fake.paths)
    }

    @Test
    fun aLookupSendsXtasHeadersAndReadsTheAccount() = runBlocking {
        val fake = FakeMastodon {
            ok(obj("id" to "1", "username" to "Gargron", "acct" to "Gargron", "display_name" to "Eugen", "note" to "", "url" to "https://mastodon.social/@Gargron"))
        }
        val profile = client(fake).lookup("https://mastodon.social", "Gargron")

        val asked = fake.asked.single()
        assertEquals("GET", asked.method)
        assertEquals("https://mastodon.social/api/v1/accounts/lookup?acct=gargron", asked.url.toString())
        assertEquals(mapOf("User-Agent" to "XTA Mastodon plugin", "Accept" to "application/json"), asked.headers)
        assertEquals("1", profile.id)
        assertEquals("gargron@mastodon.social", profile.acct)
        assertEquals("Eugen", profile.displayName)
    }

    @Test
    fun anAcctThatIsNoAddressIsNotFoundWithoutAsking() {
        val fake = FakeMastodon { error("nothing should be asked") }
        assertEquals(MastodonFailure.NOT_FOUND, failureOf { client(fake).lookup("https://mastodon.social", "two words") })
        assertTrue(fake.asked.isEmpty())
    }

    @Test
    fun aProfileWithoutAnIdIsABadResponse() {
        val fake = FakeMastodon { ok(obj("username" to "ghost")) }
        assertEquals(MastodonFailure.BAD_RESPONSE, failureOf { client(fake).lookup("https://mastodon.social", "ghost") })
    }

    @Test
    fun statusesAskForTheirLimitAndParseThePosts() = runBlocking {
        val fake = FakeMastodon { ok(list(statusJson("9", "https://mastodon.social/@a/9", "Hi", username = "a"))) }
        val page = client(fake).statuses("https://mastodon.social", "1", limit = 5)

        val asked = fake.asked.single()
        assertEquals("/api/v1/accounts/1/statuses", asked.path)
        assertEquals("limit=5&exclude_replies=true", asked.url.encodedQuery)
        assertEquals("Hi", page.items.single().text)
        assertEquals("a@mastodon.social", page.items.single().acct)
        assertNull(page.next, "a page shorter than its limit is the last")
    }

    @Test
    fun statusesAskForMediaPinsAndAnOlderPage() = runBlocking {
        val fake = FakeMastodon { ok(list(statusJson("8", "https://mastodon.social/@a/8", "pic"))) }
        val reader = client(fake)
        reader.statuses("https://mastodon.social", "1", onlyMedia = true, maxId = "9")
        reader.statuses("https://mastodon.social", "1", pinned = true)

        val (media, pinned) = fake.asked
        assertEquals("limit=40&exclude_replies=true&only_media=true&max_id=9", media.url.encodedQuery)
        assertEquals("limit=40&exclude_replies=true&pinned=true", pinned.url.encodedQuery)
    }

    @Test
    fun aProfilesTabsAskForTheirOwnStatuses() = runBlocking {
        val fake = FakeMastodon { ok(list()) }
        val reader = client(fake)
        MastodonProfileTab.entries.forEach { reader.profileTab("https://studio.example", "7", it, maxId = "c") }

        val asked = fake.asked.map { listOf(it.query("exclude_replies"), it.query("only_media"), it.query("max_id")) }
        assertEquals(listOf(listOf("true", null, "c"), listOf("false", null, "c"), listOf("false", "true", "c")), asked)
    }

    @Test
    fun accountPostsLookTheIdUpOnceAndReadTheStatusesAgain() = runBlocking {
        val fake = FakeMastodon {
            if (it.path == "/api/v1/accounts/lookup") ok(accountJson("1", "a")) else ok(list())
        }
        val reader = client(fake)
        reader.accountPosts("https://mastodon.social", "a")
        reader.accountPosts("https://mastodon.social", "a")

        assertEquals(1, fake.paths.count { it.endsWith("/api/v1/accounts/lookup") })
        assertEquals(2, fake.paths.count { it.endsWith("/api/v1/accounts/1/statuses") })
    }

    @Test
    fun answersOtherThan200AreTypedByTheirCode() {
        fun failure(code: Int, body: String = "") = failureOf { client(FakeMastodon { answer(code, body) }).statuses("https://mastodon.social", "1") }
        assertEquals(MastodonFailure.NOT_FOUND, failure(404))
        assertEquals(MastodonFailure.UNAUTHORIZED, failure(401))
        assertEquals(MastodonFailure.UNAUTHORIZED, failure(403))
        assertEquals(MastodonFailure.UNAUTHORIZED, failure(422, """{"error":"This method requires an authenticated user"}"""))
        assertEquals(MastodonFailure.RATE_LIMITED, failure(429))
        assertEquals(MastodonFailure.BAD_RESPONSE, failure(500))
        assertEquals(MastodonFailure.BAD_RESPONSE, failure(204))
        assertEquals(MastodonFailure.BAD_RESPONSE, failure(200, "<html>not json</html>"))
        val error = assertFailsWith<NetworkRequestException> { runBlocking { client(FakeMastodon { answer(429) }).statuses("https://mastodon.social", "1") } }
        assertEquals(MastodonClient.NETWORK, error.network)
        assertEquals(429, error.code)
    }

    @Test
    fun noConnectionStaysAnIOException() {
        val error = assertFailsWith<IOException> { runBlocking { client(FakeMastodon { throw IOException("unreachable") }).trendingTags("https://mastodon.social") } }
        assertEquals(MastodonFailure.NETWORK, MastodonFailure.of(error))
    }

    @Test
    fun anAddressThatIsNoInstanceIsNotConfigured() {
        assertEquals(MastodonFailure.NOT_CONFIGURED, failureOf { client(FakeMastodon { ok(list()) }).trendingTags("not a host") })
    }

    // ---- timelines, search, tags ----

    @Test
    fun theLocalTimelineAsksLocalTrue() = runBlocking {
        val fake = FakeMastodon { ok(list(statusJson("3", "https://mastodon.social/@a/3", "local"))) }
        val page = client(fake).publicTimeline("https://mastodon.social", local = true)
        assertEquals("/api/v1/timelines/public", fake.asked.single().path)
        assertEquals("limit=40&local=true", fake.asked.single().url.encodedQuery)
        assertEquals("local", page.items.single().text)
    }

    @Test
    fun theFederatedTimelinePagesWithMaxId() = runBlocking {
        val fake = FakeMastodon { ok(list(statusJson("2", "https://mastodon.social/@a/2", "older"))) }
        val page = client(fake).publicTimeline("https://mastodon.social", maxId = "3")
        assertEquals("limit=40&max_id=3", fake.asked.single().url.encodedQuery)
        assertEquals("2", page.items.single().id)
    }

    @Test
    fun aPublicTimelineTheMastodonApiRefusesIsReadAsMisskeyFeaturedNotes() = runBlocking {
        val fake = FakeMastodon {
            if (it.path == "/api/v1/timelines/public") answer(404, "no") else ok(list(obj("id" to "mk1", "text" to "from misskey", "user" to obj("username" to "neo", "host" to null))))
        }
        val page = client(fake).publicTimeline("https://misskey.io")

        assertEquals(listOf("GET /api/v1/timelines/public", "POST /api/notes/featured"), fake.asked.map { "${it.method} ${it.path}" })
        val featured = fake.asked.last()
        assertEquals("""{"limit":40}""", featured.body)
        assertEquals("application/json", featured.contentType)
        assertEquals("XTA Mastodon plugin", featured.headers["User-Agent"])
        assertEquals("from misskey", page.items.single().text)
        assertEquals("neo@misskey.io", page.items.single().acct)
    }

    @Test
    fun misskeysLocalTimelinePagesWithUntilId() = runBlocking {
        val fake = FakeMastodon {
            if (it.path == "/api/v1/timelines/public") answer(404) else ok(list(obj("id" to "mk0", "text" to "older note", "user" to obj("username" to "neo"))))
        }
        val page = client(fake).publicTimeline("https://misskey.io", local = true, maxId = "mk1")
        assertEquals("/api/notes/local-timeline", fake.asked.last().path)
        assertEquals("""{"limit":40,"untilId":"mk1"}""", fake.asked.last().body)
        assertEquals("older note", page.items.single().text)
    }

    @Test
    fun misskeysFeaturedNotesDoNotPage() = runBlocking {
        val fake = FakeMastodon { if (it.path == "/api/v1/timelines/public") answer(404) else ok(list()) }
        val page = client(fake).publicTimeline("https://misskey.io", maxId = "mk1")
        assertEquals(listOf("/api/v1/timelines/public"), fake.asked.map { it.path }, "an older page of featured notes is not asked for")
        assertTrue(page.items.isEmpty())
        assertNull(page.next)
    }

    @Test
    fun aRateLimitedPublicTimelineIsNotReadThroughMisskey() {
        val fake = FakeMastodon { answer(429) }
        assertEquals(MastodonFailure.RATE_LIMITED, failureOf { client(fake).publicTimeline("https://mastodon.social") })
        assertEquals(1, fake.asked.size)
    }

    @Test
    fun aPublicTimelineKeptToSignedInReadersSaysSoWithoutAskingMisskey() {
        for (code in listOf(401, 403, 422)) {
            val fake = FakeMastodon { answer(code, """{"error":"This method requires an authenticated user"}""") }
            assertEquals(MastodonFailure.UNAUTHORIZED, failureOf { client(fake).publicTimeline("https://mastodon.social", local = true) }, "$code")
            assertEquals(listOf("/api/v1/timelines/public"), fake.asked.map { it.path }, "$code")
        }
    }

    @Test
    fun aBrokenMastodonApiIsNotReadThroughMisskey() {
        val fake = FakeMastodon { answer(500) }
        assertEquals(MastodonFailure.BAD_RESPONSE, failureOf { client(fake).publicTimeline("https://mastodon.social") })
        assertEquals(MastodonFailure.UNAUTHORIZED, failureOf { client(FakeMastodon { answer(403) }).trendingStatuses("https://mastodon.social") })
        assertEquals(1, fake.asked.size)
    }

    @Test
    fun trendingStatusesFallBackToMisskeyFeaturedNotes() = runBlocking {
        val fake = FakeMastodon {
            if (it.path == "/api/v1/trends/statuses") answer(404) else ok(list(obj("id" to "mk1", "text" to "featured", "user" to obj("username" to "neo"))))
        }
        val posts = client(fake).trendingStatuses("https://misskey.io")
        assertEquals(listOf("/api/v1/trends/statuses", "/api/notes/featured"), fake.asked.map { it.path })
        assertEquals("""{"limit":20}""", fake.asked.last().body)
        assertEquals("featured", posts.single().text)
    }

    @Test
    fun aSearchReadsAccountsStatusesAndHashtags() = runBlocking {
        val fake = FakeMastodon {
            ok(obj("accounts" to list(), "statuses" to list(statusJson("4", "https://mastodon.social/@a/4", "about flutter")), "hashtags" to list(obj("name" to "flutter", "history" to list()))))
        }
        val page = client(fake).search("https://mastodon.social", " flutter ")
        assertEquals("/api/v2/search", fake.asked.single().path)
        assertEquals("flutter", fake.asked.single().query("q"))
        assertEquals("40", fake.asked.single().query("limit"))
        assertEquals("about flutter", page.posts.single().text)
        assertEquals("flutter", page.tags.single().name)
    }

    @Test
    fun nothingTypedIsNotSearchedFor() = runBlocking {
        val fake = FakeMastodon { error("nothing should be asked") }
        assertTrue(client(fake).search("https://mastodon.social", "   ").isEmpty)
        assertTrue(client(fake).tagTimeline("https://mastodon.social", "#").items.isEmpty())
    }

    @Test
    fun aTagTimelineDropsTheHash() = runBlocking {
        val fake = FakeMastodon { ok(list()) }
        client(fake).tagTimeline("https://mastodon.social", "#Photography", maxId = "5")
        assertEquals("/api/v1/timelines/tag/Photography", fake.asked.single().path)
        assertEquals("limit=40&max_id=5", fake.asked.single().url.encodedQuery)
    }

    @Test
    fun trendingTagsAddUpTheirHistory() = runBlocking {
        val fake = FakeMastodon { ok(list(obj("name" to "art", "history" to list(obj("uses" to "3"), obj("uses" to 4))))) }
        val tags = client(fake).trendingTags("https://mastodon.social", limit = 10)
        assertEquals("limit=10", fake.asked.single().url.encodedQuery)
        assertEquals(MastodonTag("art", null, 7), tags.single())
    }

    // ---- pages ----

    @Test
    fun aTimelinePagesBelowABoostsOwnIdAfterBoostsCollapse() = runBlocking {
        val fake = FakeMastodon { if (it.query("max_id") == null) ok(pageJson(40, "boost", wrapped = true)) else ok(list()) }
        val reader = client(fake)
        val first = reader.publicTimeline("https://mastodon.social", local = true)
        assertEquals("boost-39", first.next)

        val second = reader.publicTimeline("https://mastodon.social", local = true, maxId = first.next)
        assertEquals("boost-39", fake.asked.last().query("max_id"))
        assertNull(second.next, "an empty page is the last")
    }

    @Test
    fun aPageThatRepeatsItsCursorEndsPaging() = runBlocking {
        val fake = FakeMastodon { ok(pageJson(40, "seed")) }
        val page = client(fake).tagTimeline("https://studio.example", "art", maxId = "seed-39")
        assertEquals(40, page.items.size)
        assertNull(page.next)
    }

    @Test
    fun aPageThinnedByTheParserStillPagesOnWhereXtaStopped() = runBlocking {
        val statuses = pageJson(40).toMutableList()
        statuses[7] = obj("id" to "p-7", "url" to "https://example.social/@b/p-7", "content" to "", "account" to accountJson("2", "b"))
        val fake = FakeMastodon { ok(JsonArray(statuses)) }
        val page = client(fake).statuses("https://example.social", "2")
        assertEquals(39, page.items.size, "the status with nothing to show is dropped")
        assertEquals("p-39", page.next, "XTA counted the 39 it kept against a limit of 40 and ended the timeline here")
    }

    @Test
    fun aProfileOpensOnItsPinsThenItsTimeline() = runBlocking {
        val raw = pageJson(40, "post").toMutableList()
        raw[39] = statusJson("post-39", "https://example.social/@b/post-39", "pinned and recent", timelineId = "wrapper-39")
        val fake = FakeMastodon {
            when {
                it.path == "/api/v1/accounts/lookup" -> ok(accountJson("7", "maya", "maya"))
                it.query("pinned") == "true" -> ok(list(statusJson("post-39", "https://example.social/@b/post-39", "pinned and recent")))
                else -> ok(JsonArray(raw))
            }
        }
        val page = client(fake).profileAnywhere(listOf("https://studio.example"), "maya@studio.example")

        assertEquals("maya@studio.example", page.profile.acct)
        assertEquals("https://studio.example", page.instance)
        assertEquals("post-39", page.posts.first().id, "the pin leads")
        assertEquals(40, page.posts.size, "and is not repeated in the timeline")
        assertEquals(setOf("post-39"), page.pinnedIds)
        assertEquals("wrapper-39", page.next, "pins do not move the timeline's cursor")
    }

    @Test
    fun aProfileWithOnlyPinsHasNoFurtherPage() = runBlocking {
        val fake = FakeMastodon {
            when {
                it.path == "/api/v1/accounts/lookup" -> ok(accountJson("7", "maya"))
                it.query("pinned") == "true" -> ok(list(statusJson("pin", "https://example.social/@b/pin", "pin")))
                else -> ok(list())
            }
        }
        val page = client(fake).profileAnywhere(listOf("https://studio.example"), "maya@studio.example")
        assertEquals(listOf("pin"), page.posts.map { it.id })
        assertNull(page.next)
    }

    @Test
    fun pinsThatFailLeaveTheProfileStandingUnlessTheInstanceIsThrottling() {
        fun reader(pinned: XResponse) = client(
            FakeMastodon {
                when {
                    it.path == "/api/v1/accounts/lookup" -> ok(accountJson("7", "maya"))
                    it.query("pinned") == "true" -> pinned
                    else -> ok(list(statusJson("1", "https://example.social/@b/1", "post")))
                }
            },
        )
        val page = runBlocking { reader(answer(500)).profileAnywhere(listOf("https://studio.example"), "maya") }
        assertEquals(listOf("1"), page.posts.map { it.id })
        assertTrue(page.pinnedIds.isEmpty())
        assertEquals(MastodonFailure.RATE_LIMITED, failureOf { reader(answer(429)).profileAnywhere(listOf("https://studio.example"), "maya") })
    }

    // ---- walks over instances ----

    @Test
    fun aMissOnOneInstanceMovesToTheNext() = runBlocking {
        val fake = FakeMastodon { if (it.host == "example.social") answer(404) else ok(accountJson("9", "reader", "reader@example.social")) }
        val profile = client(fake).lookupAnywhere(listOf("https://example.social", "https://fallback.place"), "reader@example.social")
        assertEquals(listOf("example.social", "fallback.place"), fake.asked.map { it.host })
        assertEquals("reader@example.social", profile.acct)
    }

    @Test
    fun whenEveryInstanceFailsTheMostTellingFailureIsReported() {
        val fake = FakeMastodon { answer(if (it.host == "a.place") 429 else 404) }
        assertEquals(MastodonFailure.RATE_LIMITED, failureOf { client(fake).lookupAnywhere(listOf("https://a.place", "https://b.place"), "reader") })
        val refusing = FakeMastodon { answer(if (it.host == "a.place") 404 else 403) }
        assertEquals(MastodonFailure.UNAUTHORIZED, failureOf { client(refusing).lookupAnywhere(listOf("https://a.place", "https://b.place"), "reader") })
    }

    @Test
    fun noInstanceToAskIsNotConfigured() {
        assertEquals(MastodonFailure.NOT_CONFIGURED, failureOf { client(FakeMastodon { ok(list()) }).lookupAnywhere(emptyList(), "reader") })
    }

    @Test
    fun onlyBadAddressesFailAsNotConfiguredWhereXtaHitANullCheck() {
        val error = assertFailsWith<MastodonNotConfiguredException> {
            runBlocking { client(FakeMastodon { ok(list()) }).lookupAnywhere(listOf("not a host", "ftp://x.y"), "reader") }
        }
        assertEquals(MastodonFailure.NOT_CONFIGURED, MastodonFailure.of(error))
    }

    @Test
    fun aHangingFirstInstanceFailsOverInsteadOfBlocking() = runBlocking {
        val fake = FakeMastodon {
            if (it.host == "slow.social") delay(5_000)
            ok(accountJson("9", "reader", "reader@slow.social"))
        }
        val started = System.nanoTime()
        val profile = client(fake, timeout = 100, fallback = 1_000).lookupAnywhere(listOf("https://slow.social", "https://ok.social"), "reader@slow.social")
        assertEquals("reader@slow.social", profile.acct)
        assertEquals(listOf("slow.social", "ok.social"), fake.asked.map { it.host })
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000, "the walk waited for the hanging instance")
    }

    @Test
    fun theInstanceThatAnsweredIsAskedFirstNextTime() = runBlocking {
        val fake = FakeMastodon { if (it.host == "miss.social") answer(404) else ok(accountJson("9", "reader", "reader@miss.social")) }
        val reader = client(fake)
        val instances = listOf("https://miss.social", "https://ok.social")
        reader.lookupAnywhere(instances, "reader@miss.social")
        fake.asked.clear()
        reader.lookupAnywhere(instances, "reader@miss.social")
        assertEquals(listOf("ok.social"), fake.asked.map { it.host })
    }

    @Test
    fun publicAndTagTimelinesSayWhichInstanceAnswered() = runBlocking {
        val fake = FakeMastodon { if (it.host == "closed.social") answer(401) else ok(pageJson(40)) }
        val reader = client(fake)
        val public = reader.publicTimelineAnywhere(listOf("https://closed.social", "https://open.social"), local = true)
        assertEquals("https://open.social", public.instance)
        assertEquals("p-39", public.value.next)
        val tag = reader.tagTimelineAnywhere(listOf("https://open.social"), "art")
        assertEquals(FromInstance("https://open.social", tag.value), tag)
    }

    // ---- conversations ----

    @Test
    fun aThreadResolvesTheStatusAddressThenReadsItsContext() = runBlocking {
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v2/search" -> ok(obj("statuses" to list(statusJson("100", "https://other.social/@b/22", "Root", acct = "b@other.social"))))
                "/api/v1/statuses/100/context" ->
                    ok(obj("ancestors" to list(), "descendants" to list(statusJson("101", "https://other.social/@c/101", "Reply", username = "c", acct = "c@other.social"))))
                else -> answer(500, "unexpected ${it.url}")
            }
        }
        val thread = client(fake).thread("https://mastodon.social", seed)

        val search = fake.asked.first { it.path == "/api/v2/search" }
        assertEquals("q=https%3A%2F%2Fother.social%2F%40b%2F22&resolve=true&type=statuses&limit=1", search.url.encodedQuery)
        assertEquals("100", thread.status.id)
        assertEquals("Reply", thread.descendants.single().text)
        assertEquals("mastodon.social", thread.homeDomain)
    }

    @Test
    fun onItsOriginAThreadIsReadByTheIdInItsAddressWhenSearchIsRefused() = runBlocking {
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v2/search" -> answer(401, """{"error":"Search queries that resolve remote resources are not allowed"}""")
                "/api/v1/statuses/22" -> ok(statusJson("22", "https://other.social/@b/22", "Root"))
                "/api/v1/statuses/22/context" -> ok(obj("ancestors" to list(), "descendants" to list(statusJson("23", "https://other.social/@c/23", "Reply", username = "c"))))
                else -> answer(500)
            }
        }
        val thread = client(fake).thread("https://other.social", seed.copy(id = "999"))
        assertEquals("22", thread.status.id)
        assertEquals("Reply", thread.descendants.single().text)
        assertTrue(fake.paths.none { it.endsWith("/api/v2/search") }, "found by its id, nothing else is asked")
    }

    @Test
    fun aRemotePostIsFoundAmongItsAuthorsStatusesWhenSearchIsClosed() = runBlocking {
        val fake = FakeMastodon {
            when {
                it.host == "closed.social" && it.path == "/api/v2/search" -> answer(401)
                it.host == "closed.social" -> answer(404, "gone")
                it.path == "/api/v2/search" -> answer(401)
                it.path == "/api/v1/accounts/lookup" -> ok(accountJson("7", "b", "b@closed.social"))
                it.path == "/api/v1/accounts/7/statuses" -> ok(list(statusJson("100", "https://closed.social/@b/22", "Root", acct = "b@closed.social")))
                it.path == "/api/v1/statuses/100/context" -> ok(obj("ancestors" to list(), "descendants" to list(statusJson("101", "https://closed.social/@c/101", "Via open", username = "c"))))
                it.path.startsWith("/api/v1/statuses/") -> answer(404, "missing")
                else -> answer(500)
            }
        }
        val thread = client(fake).threadAnywhere(listOf("https://closed.social", "https://open.social"), seed.copy(acct = "b@closed.social", url = "https://closed.social/@b/22"))

        assertEquals("100", thread.status.id)
        assertEquals("Via open", thread.descendants.single().text)
        assertTrue(fake.paths.any { it.startsWith("closed.social") } && fake.paths.any { it.startsWith("open.social") })
        val statuses = fake.asked.first { it.path == "/api/v1/accounts/7/statuses" }
        assertEquals("limit=40&exclude_replies=false", statuses.url.encodedQuery)
    }

    @Test
    fun aCoincidentalIdOnAnotherInstanceIsNotTakenForThePost() {
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v1/statuses/22" -> ok(statusJson("22", "https://elsewhere.social/@z/22", "Someone else's post"))
                "/api/v1/accounts/lookup" -> answer(404)
                else -> answer(401)
            }
        }
        assertEquals(MastodonFailure.NOT_FOUND, failureOf { client(fake).thread("https://proxy.social", seed) })
    }

    // ---- who boosted, who quoted ----

    @Test
    fun boostersArePagedFromTheLinkHeaderOfTheInstanceThatHasThePost() = runBlocking {
        val next = "https://other.social/api/v1/statuses/22/reblogged_by?limit=40&max_id=77"
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v1/statuses/22" -> ok(statusJson("22", "https://other.social/@b/22", "Root"))
                "/api/v1/statuses/22/reblogged_by" ->
                    XResponse(200, list(accountJson("5", "carol", "carol@x.example"), accountJson("6", "dave")).toString(), mapOf("Link" to listOf("<$next>; rel=\"next\", <https://other.social/api/v1/statuses/22/reblogged_by?min_id=99>; rel=\"prev\"")))
                else -> answer(404)
            }
        }
        val reader = client(fake)
        val first = reader.rebloggedBy(listOf("https://other.social"), seed)
        assertEquals(listOf("carol@x.example", "dave@other.social"), first.items.map { it.acct })
        assertEquals("limit=40", fake.asked.last().url.encodedQuery)
        assertEquals(next, first.next)

        reader.rebloggedBy(listOf("https://other.social"), seed, cursor = first.next)
        assertEquals(next, fake.asked.last().url.toString(), "the next page is read as the instance gave it")
    }

    @Test
    fun aLinkHeaderIsOnlyFollowedToTheNextPageOfTheSameList() {
        val current = okhttp3.HttpUrl.Builder().scheme("https").host("other.social").addPathSegments("api/v1/statuses/22/quotes").addQueryParameter("limit", "40").build()
        fun next(header: String) = MastodonClient.nextActivityPage(header, current)
        assertEquals("https://other.social/api/v1/statuses/22/quotes?max_id=5", next("<https://other.social/api/v1/statuses/22/quotes?max_id=5>; rel=\"next\""))
        assertEquals("https://other.social/api/v1/statuses/22/quotes?max_id=5", next("</api/v1/statuses/22/quotes?max_id=5>; rel=next"))
        assertNull(next("<https://evil.example/api/v1/statuses/22/quotes?max_id=5>; rel=\"next\""))
        assertNull(next("<https://other.social/api/v1/accounts/1/statuses?max_id=5>; rel=\"next\""))
        assertNull(next("<https://other.social/api/v1/statuses/22/quotes?limit=40>; rel=\"next\""), "a page leading to itself")
        assertNull(next("<https://other.social/api/v1/statuses/22/quotes?min_id=5>; rel=\"prev\""))
        assertNull(MastodonClient.nextActivityPage(null, current))
    }

    @Test
    fun aCursorForAnotherListOrInstanceIsRefusedUnread() {
        val fake = FakeMastodon { ok(list()) }
        val reader = client(fake)
        assertEquals(MastodonFailure.BAD_RESPONSE, failureOf { reader.quotes(listOf("https://other.social"), seed, cursor = "https://evil.example/api/v1/statuses/22/quotes") })
        assertEquals(MastodonFailure.BAD_RESPONSE, failureOf { reader.quotes(listOf("https://other.social"), seed, cursor = "https://other.social/api/v1/statuses/22/reblogged_by") })
        assertTrue(fake.asked.isEmpty())
    }

    @Test
    fun quotesAreReadOnTheInstanceThatHasThePost() = runBlocking {
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v1/statuses/22" -> ok(statusJson("22", "https://other.social/@b/22", "Root"))
                "/api/v1/statuses/22/quotes" -> ok(list(statusJson("30", "https://other.social/@q/30", "Quoting it", username = "q")))
                else -> answer(404)
            }
        }
        val page = client(fake).quotes(listOf("https://other.social"), seed)
        assertEquals("q@other.social", page.items.single().acct)
        assertNull(page.next)
    }

    // ---- search box and Explore ----

    @Test
    fun aPastedStatusAddressIsReadFromItsOriginFirst() = runBlocking {
        val fake = FakeMastodon { ok(statusJson("123", "https://studio.example/@reader/123", "Found")) }
        val page = client(fake).find(" https://studio.example/@reader/123 ", listOf("https://configured.example"))
        assertEquals(listOf("studio.example/api/v1/statuses/123"), fake.paths)
        assertEquals("123", page.posts.single().id)
    }

    @Test
    fun anAddressIsLookedUpWhereItLivesAndAnythingElseSearched() = runBlocking {
        val fake = FakeMastodon {
            when (it.path) {
                "/api/v1/accounts/lookup" -> ok(accountJson("5", "reader", "reader@studio.example"))
                else -> ok(obj("accounts" to list(accountJson("6", "maya")), "statuses" to list(), "hashtags" to list()))
            }
        }
        val reader = client(fake)
        val found = reader.find("reader@studio.example", listOf("https://configured.example"))
        assertEquals("reader@studio.example", found.accounts.single().acct)
        assertEquals("studio.example/api/v1/accounts/lookup", fake.paths.single(), "the account's own instance first")

        reader.find("photography", listOf("https://configured.example"))
        assertEquals("configured.example/api/v2/search", fake.paths.last())
    }

    @Test
    fun nothingTypedReadsTheTrendingTags() = runBlocking {
        val fake = FakeMastodon { ok(list(obj("name" to "art", "history" to list()))) }
        val page = client(fake).find("  ", listOf("https://studio.example"))
        assertEquals("/api/v1/trends/tags", fake.asked.single().path)
        assertEquals(listOf("art"), page.tags.map { it.name })
    }

    @Test
    fun exploreKeepsItsPostsWhenTheTagsFail() = runBlocking {
        val fake = FakeMastodon {
            if (it.path == "/api/v1/trends/tags") answer(500) else ok(list(statusJson("1", "https://studio.example/@a/1", "trending"), statusJson("1", "https://studio.example/@a/1/", "again")))
        }
        val page = client(fake).explore(listOf("https://studio.example"))
        assertTrue(page.tags.isEmpty())
        assertEquals(listOf("trending"), page.posts.map { it.text }, "one post per address")
    }

    @Test
    fun exploreFailsWhenItsPostsFail() {
        val fake = FakeMastodon { if (it.path == "/api/v1/trends/tags") ok(list()) else answer(429) }
        assertEquals(MastodonFailure.RATE_LIMITED, failureOf { client(fake).explore(listOf("https://studio.example")) })
    }

    // ---- per-origin 429 cooldown and Link pagination ----

    @Test
    fun a429ParksThatOriginSkipsItInFailoverAndResumesAfterReset() = runBlocking {
        var now = 1_700_000_000_000L
        var limitA = true
        val fake = FakeMastodon { asked ->
            when {
                asked.host == "a.place" && limitA -> XResponse(429, "", mapOf("Retry-After" to listOf("120")))
                else -> ok(list(statusJson("1", "https://${asked.host}/@u/1", "from ${asked.host}")))
            }
        }
        val reader = MastodonClient(fake, clock = { now })
        val instances = listOf("https://a.place", "https://b.place")

        // First call hits a.place (429), parks it for 120s, and fails over to b.place.
        val first = reader.publicTimelineAnywhere(instances)
        assertEquals("https://b.place", first.instance)
        assertEquals(listOf("a.place", "b.place"), fake.asked.map { it.host })

        // While parked, a.place is skipped with 0 HTTP calls even though it is first in the list.
        limitA = false
        fake.asked.clear()
        val second = reader.publicTimelineAnywhere(instances)
        assertEquals("https://b.place", second.instance)
        assertEquals(listOf("b.place"), fake.asked.map { it.host }, "parked instance must not be contacted")

        // Asking a.place directly fails fast with 429 + retryAt and 0 HTTP calls.
        fake.asked.clear()
        val parkedErr = assertFailsWith<NetworkRequestException> { reader.publicTimeline("https://a.place") }
        assertEquals(429, parkedErr.code)
        assertEquals(java.time.Instant.ofEpochMilli(now + 120_000L), parkedErr.retryAt)
        assertTrue(fake.asked.isEmpty())

        // After the cooldown elapses, a.place is contacted again and succeeds.
        now += 120_000L
        val resumed = reader.publicTimelineAnywhere(instances)
        assertEquals("https://a.place", resumed.instance)
        assertEquals(listOf("a.place"), fake.asked.map { it.host })
    }

    @Test
    fun a429ParsesRfc1123AndIsoResetHeadersAndClamps() = runBlocking {
        val now = java.time.Instant.parse("2026-08-01T10:00:00Z").toEpochMilli()

        val isoFake = FakeMastodon { XResponse(429, "", mapOf("X-RateLimit-Reset" to listOf("2026-08-01T10:05:00.000000Z"))) }
        val isoErr = assertFailsWith<NetworkRequestException> { MastodonClient(isoFake, clock = { now }).trendingTags("https://a.place") }
        assertEquals(java.time.Instant.parse("2026-08-01T10:05:00Z"), isoErr.retryAt)

        val rfcFake = FakeMastodon { XResponse(429, "", mapOf("Retry-After" to listOf("Sat, 01 Aug 2026 10:03:00 GMT"))) }
        val rfcErr = assertFailsWith<NetworkRequestException> { MastodonClient(rfcFake, clock = { now }).trendingTags("https://b.place") }
        assertEquals(java.time.Instant.parse("2026-08-01T10:03:00Z"), rfcErr.retryAt)

        val fallbackFake = FakeMastodon { XResponse(429, "") }
        val fallbackErr = assertFailsWith<NetworkRequestException> { MastodonClient(fallbackFake, clock = { now }).trendingTags("https://c.place") }
        assertEquals(java.time.Instant.ofEpochMilli(now + MastodonClient.DEFAULT_COOLDOWN_MILLIS), fallbackErr.retryAt)

        val shortFake = FakeMastodon { XResponse(429, "", mapOf("Retry-After" to listOf("1"))) }
        val shortErr = assertFailsWith<NetworkRequestException> { MastodonClient(shortFake, clock = { now }).trendingTags("https://d.place") }
        assertEquals(java.time.Instant.ofEpochMilli(now + 10_000L), shortErr.retryAt)

        val longFake = FakeMastodon { XResponse(429, "", mapOf("Retry-After" to listOf("9999"))) }
        val longErr = assertFailsWith<NetworkRequestException> { MastodonClient(longFake, clock = { now }).trendingTags("https://e.place") }
        assertEquals(java.time.Instant.ofEpochMilli(now + 30 * 60 * 1000L), longErr.retryAt)
    }

    @Test
    fun profileAnywhereOnlyRemembersInstanceAfterStatusesSucceed() = runBlocking {
        val fake = FakeMastodon { asked ->
            when {
                asked.host == "broken.social" && asked.path == "/api/v1/accounts/lookup" -> ok(accountJson("7", "maya", "maya@broken.social"))
                asked.host == "broken.social" -> answer(500)
                asked.path == "/api/v1/accounts/lookup" -> ok(accountJson("8", "maya", "maya@broken.social"))
                asked.query("pinned") == "true" -> ok(list())
                else -> ok(list(statusJson("1", "https://good.social/@maya/1", "ok")))
            }
        }
        val reader = client(fake)
        val instances = listOf("https://broken.social", "https://good.social")
        val first = reader.profileAnywhere(instances, "maya@broken.social")
        assertEquals("https://good.social", first.instance)

        fake.asked.clear()
        reader.profileAnywhere(instances, "maya@broken.social")
        assertEquals(listOf("good.social"), fake.asked.map { it.host }.distinct(), "broken.social must not have been remembered")
    }

    @Test
    fun timelineUsesLinkRelNextEvenWhenPageIsShorterThanLimit() = runBlocking {
        // 5 items returned for limit=20, with Link rel="next" -> continues with Link's max_id.
        val withLink = FakeMastodon {
            XResponse(
                200,
                pageJson(5, "post").toString(),
                mapOf("Link" to listOf("""<https://mastodon.social/api/v1/accounts/1/statuses?limit=20&max_id=cursor-99>; rel="next", <https://mastodon.social/api/v1/accounts/1/statuses?since_id=post-0>; rel="prev"""")),
            )
        }
        val linkedPage = client(withLink).statuses("https://mastodon.social", "1", limit = 20)
        assertEquals(5, linkedPage.items.size)
        assertEquals("cursor-99", linkedPage.next)

        // Same < limit page WITHOUT Link header -> ends pagination (null).
        val withoutLink = FakeMastodon { ok(pageJson(5, "post")) }
        val unlinkedPage = client(withoutLink).statuses("https://mastodon.social", "1", limit = 20)
        assertEquals(5, unlinkedPage.items.size)
        assertNull(unlinkedPage.next)

        // Link header with only rel="prev" (no rel="next") -> ends pagination even if full page.
        val prevOnly = FakeMastodon {
            XResponse(
                200,
                pageJson(20, "post").toString(),
                mapOf("Link" to listOf("""<https://mastodon.social/api/v1/accounts/1/statuses?since_id=post-0>; rel="prev"""")),
            )
        }
        assertNull(client(prevOnly).statuses("https://mastodon.social", "1", limit = 20).next)

        // Link rel="next" pointing to a different origin/path or repeating asked max_id is ignored.
        val evilLink = FakeMastodon {
            XResponse(
                200,
                pageJson(20, "post").toString(),
                mapOf("Link" to listOf("""<https://evil.example/api/v1/accounts/1/statuses?max_id=bad>; rel="next"""")),
            )
        }
        assertNull(client(evilLink).statuses("https://mastodon.social", "1", limit = 20).next)

        val repeatLink = FakeMastodon {
            XResponse(
                200,
                pageJson(5, "post").toString(),
                mapOf("Link" to listOf("""<https://mastodon.social/api/v1/accounts/1/statuses?max_id=same-id>; rel="next"""")),
            )
        }
        assertNull(client(repeatLink).statuses("https://mastodon.social", "1", limit = 20, maxId = "same-id").next)
    }

    // ---- persisted account IDs & stale 404 self-healing ----

    @Test
    fun persistedAccountIdsSurviveRestartAndCutColdStartRequestsInHalf() = runBlocking {
        var disk: String? = null
        val firstFake = FakeMastodon { asked ->
            when (asked.path) {
                "/api/v1/accounts/lookup" -> {
                    val user = asked.query("acct")!!.substringBefore('@')
                    ok(accountJson("id-$user", user, "$user@example.social"))
                }
                else -> ok(list(statusJson("1", "https://example.social/@u/1", "hello")))
            }
        }
        val firstIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        val firstClient = MastodonClient(firstFake, accountIds = firstIds)

        firstClient.accountPosts("https://example.social", "alice@example.social")
        firstClient.accountPosts("https://example.social", "bob@example.social")
        firstIds.flush()

        assertEquals(2, firstFake.paths.count { it.endsWith("/api/v1/accounts/lookup") })
        assertEquals(2, firstFake.paths.count { it.endsWith("/statuses") })

        // Cold restart with a brand new MastodonClient + MastodonAccountIds reading from the persisted JSON.
        val secondFake = FakeMastodon { asked ->
            when (asked.path) {
                "/api/v1/accounts/lookup" -> error("cold start should not re-lookup persisted account ids")
                else -> ok(list(statusJson("2", "https://example.social/@u/2", "after restart")))
            }
        }
        val secondIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        val secondClient = MastodonClient(secondFake, accountIds = secondIds)

        assertEquals("2", secondClient.accountPosts("https://example.social", "alice@example.social").single().id)
        assertEquals("2", secondClient.accountPosts("https://example.social", "bob@example.social").single().id)
        assertEquals(0, secondFake.paths.count { it.endsWith("/api/v1/accounts/lookup") }, "persisted IDs must eliminate cold-start lookups")
        assertEquals(
            listOf("example.social/api/v1/accounts/id-alice/statuses", "example.social/api/v1/accounts/id-bob/statuses"),
            secondFake.paths,
        )

        // Bounded LRU eviction persists at most maxEntries entries, dropping the least recently used.
        var lruDisk: String? = null
        val lru = MastodonAccountIds(read = { lruDisk }, write = { lruDisk = it }, maxEntries = 2, writeDelayMillis = 0L)
        lru.put("https://example.social\u0000a@example.social", "1")
        lru.put("https://example.social\u0000b@example.social", "2")
        // Touch 'a' so 'b' becomes least recently used.
        assertEquals("1", lru.get("https://example.social\u0000a@example.social"))
        lru.put("https://example.social\u0000c@example.social", "3")
        lru.flush()

        val reloaded = MastodonAccountIds(read = { lruDisk }, writeDelayMillis = 0L)
        assertEquals("1", reloaded.get("https://example.social\u0000a@example.social"))
        assertNull(reloaded.get("https://example.social\u0000b@example.social"), "LRU entry must be evicted past maxEntries")
        assertEquals("3", reloaded.get("https://example.social\u0000c@example.social"))
    }

    @Test
    fun stalePersistedAccountIdReturning404EvictsAndSelfHealsOnce() = runBlocking {
        var disk: String? = MastodonAccountIdCodec.encode(
            mapOf("https://example.social\u0000alice@example.social" to "stale-42"),
        )
        val fake = FakeMastodon { asked ->
            when (asked.path) {
                "/api/v1/accounts/stale-42/statuses" -> answer(404)
                "/api/v1/accounts/lookup" -> ok(accountJson("fresh-99", "alice", "alice@example.social"))
                "/api/v1/accounts/fresh-99/statuses" -> ok(list(statusJson("9", "https://example.social/@alice/9", "healed")))
                else -> answer(404)
            }
        }
        val firstIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        val posts = MastodonClient(fake, accountIds = firstIds).accountPosts("https://example.social", "alice@example.social")
        firstIds.flush()

        assertEquals(listOf("healed"), posts.map { it.text })
        assertEquals(
            listOf(
                "example.social/api/v1/accounts/stale-42/statuses",
                "example.social/api/v1/accounts/lookup",
                "example.social/api/v1/accounts/fresh-99/statuses",
            ),
            fake.paths,
        )

        // After restart, the healed ID is persisted and used directly with 0 lookups.
        val afterHealFake = FakeMastodon { asked ->
            if (asked.path == "/api/v1/accounts/fresh-99/statuses") ok(list(statusJson("10", "https://example.social/@alice/10", "still healed"))) else answer(404)
        }
        val afterHealIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        val again = MastodonClient(afterHealFake, accountIds = afterHealIds).accountPosts("https://example.social", "alice@example.social")
        assertEquals(listOf("still healed"), again.map { it.text })
        assertEquals(listOf("example.social/api/v1/accounts/fresh-99/statuses"), afterHealFake.paths)

        // Non-404 errors (e.g. 500) must NOT evict the cached ID or trigger an extra lookup.
        val flakyFake = FakeMastodon { answer(500) }
        val flakyIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        assertEquals(MastodonFailure.BAD_RESPONSE, failureOf { MastodonClient(flakyFake, accountIds = flakyIds).accountPosts("https://example.social", "alice@example.social") })
        assertEquals(listOf("example.social/api/v1/accounts/fresh-99/statuses"), flakyFake.paths)
        assertEquals("fresh-99", flakyIds.get("https://example.social\u0000alice@example.social"))

        // If the account is truly deleted (404 on statuses AND 404 on re-lookup), it evicts once and surfaces 404.
        val goneFake = FakeMastodon { answer(404) }
        val goneIds = MastodonAccountIds(read = { disk }, write = { disk = it }, writeDelayMillis = 0L)
        assertEquals(MastodonFailure.NOT_FOUND, failureOf { MastodonClient(goneFake, accountIds = goneIds).accountPosts("https://example.social", "alice@example.social") })
        goneIds.flush()
        assertEquals(
            listOf("example.social/api/v1/accounts/fresh-99/statuses", "example.social/api/v1/accounts/lookup"),
            goneFake.paths,
        )
        assertNull(goneIds.get("https://example.social\u0000alice@example.social"))
    }
}
