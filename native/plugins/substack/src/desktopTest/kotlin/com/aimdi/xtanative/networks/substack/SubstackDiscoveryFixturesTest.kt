package com.aimdi.xtanative.networks.substack

import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Substack's discovery answers read from fixtures shaped like substack.com's:
 * a category's leaderboard, a public profile, empty answers and answers that
 * are not what was asked.
 */
class SubstackDiscoveryFixturesTest {
    @Test
    fun aLeaderboardPageReadsItsPublicationsAndEndsWhereSubstackSaysThereIsNoMore() = runBlocking<Unit> {
        val http = FakeHttp { ok(fixture("category_public.json")) }
        val page = clientOf(http).categoryPublications(96, tier = "paid", page = 2)

        assertEquals("https://substack.com/api/v1/category/public/96/paid?page=2", http.urls.single().toString())
        assertEquals(listOf("astralcodexten", "physicsfm", "labnotes"), page.items.map { it.subdomain }, "one with no address and one that is no publication are left out")
        assertNull(page.next, "\"more\": false is the last page")

        val acx = page.items.first()
        assertEquals("https://www.astralcodexten.com", acx.baseUrl)
        assertEquals("Astral Codex Ten", acx.name)
        assertEquals("https://substackcdn.com/image/fetch/f_auto/acx.png", acx.logoUrl)
    }

    @Test
    fun aLeaderboardPublicationWithoutOptionalFieldsReadsByItsSubdomain() = runBlocking<Unit> {
        val page = clientOf(FakeHttp { ok(fixture("category_public.json")) }).categoryPublications(96)
        val bare = page.items.single { it.subdomain == "physicsfm" }
        assertEquals("https://physicsfm.substack.com", bare.baseUrl)
        assertEquals("physicsfm", bare.name, "a blank name falls back to the subdomain")
        assertNull(bare.description)
        assertNull(bare.logoUrl)
        assertEquals("https://labnotes.substack.com", page.items.single { it.subdomain == "labnotes" }.baseUrl, "base_url wins, its slash dropped")
    }

    @Test
    fun aLeaderboardThatSaysNothingOfMorePagesOnWhileItGivesResults() = runBlocking<Unit> {
        val body = fixture("category_public.json").replace("\"more\": false", "\"more\": true")
        assertEquals("1", clientOf(FakeHttp { ok(body) }).categoryPublications(96).next)
        val empty = clientOf(FakeHttp { ok("""{"publications": [], "more": true}""") }).categoryPublications(96, page = 4)
        assertTrue(empty.items.isEmpty())
        assertNull(empty.next, "a page with nobody on it ends the leaderboard")
    }

    @Test
    fun aMaintenancePageOrAnErrorWhereALeaderboardOrSearchWasIsAFailureNotNothingFound() {
        val maintenance = fixture("maintenance.html")
        val answers = listOf(maintenance, """{"error": "Something went wrong"}""", """{"results": []}""")
        val leaderboard = answers.map { body ->
            assertFailsWith<NetworkRequestException> { runBlocking { clientOf(FakeHttp { ok(body) }).categoryPublications(96) } }
        }
        leaderboard.forEach { assertEquals(200, it.code) }

        listOf(maintenance, """{"error": "Something went wrong"}""").forEach { body ->
            val failure = assertFailsWith<NetworkRequestException> { runBlocking { clientOf(FakeHttp { ok(body) }).searchPublications("science") } }
            assertEquals(Substack.NETWORK, failure.network)
            assertEquals(200, failure.code)
        }
        val nothing = runBlocking { clientOf(FakeHttp { ok("""{"results": []}""") }).searchPublications("zzzz") }
        assertTrue(nothing.items.isEmpty(), "a search that found nothing still reads as one")
        assertNull(nothing.next)
    }

    @Test
    fun aMaintenancePageDuringDiscoverIsReportedRatherThanReadAsNoPublication() {
        val http = FakeHttp { if (it.url.encodedPath == "/api/v1/publication/search") ok(fixture("maintenance.html")) else answer(404) }
        val failure = assertFailsWith<NetworkRequestException> { runBlocking { clientOf(http).discover("plasma") } }
        assertEquals(200, failure.code, "the search's failure, not the handle's 404")
    }

    @Test
    fun aProfileWithoutAPrimaryPublicationFallsBackToTheOneItWritesFor() = runBlocking<Unit> {
        val http = FakeHttp { ok(fixture("public_profile.json")) }
        val found = clientOf(http).primaryPublication("caseynewton")

        assertEquals("https://substack.com/api/v1/user/caseynewton/public_profile", http.urls.single().toString())
        assertEquals("platformer", found?.subdomain)
        assertEquals("https://www.platformer.news", found?.baseUrl)
        assertEquals("Tech and democracy", found?.description)
    }

    @Test
    fun aProfileNamingNoPublicationOrNotAProfileAtAllIsNone() = runBlocking<Unit> {
        val bare = fixture("public_profile.json").replace(Regex("\"publicationUsers\": \\[[\\s\\S]*?\\n  \\],"), "\"publicationUsers\": [],")
        assertNull(clientOf(FakeHttp { ok(bare) }).primaryPublication("caseynewton"))
        assertNull(clientOf(FakeHttp { ok(fixture("maintenance.html")) }).primaryPublication("caseynewton"))
        assertNull(clientOf(FakeHttp { answer(404, """{"errors":[{"msg":"User not found"}]}""") }).primaryPublication("nobody"))
    }
}
