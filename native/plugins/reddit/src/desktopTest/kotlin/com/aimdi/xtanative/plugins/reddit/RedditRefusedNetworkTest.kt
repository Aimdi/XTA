package com.aimdi.xtanative.plugins.reddit

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.reddit.Asked
import com.aimdi.xtanative.networks.reddit.FakeReddit
import com.aimdi.xtanative.networks.reddit.RedditClient
import com.aimdi.xtanative.networks.reddit.RedditFollowingFeed
import com.aimdi.xtanative.networks.reddit.RedditSession
import com.aimdi.xtanative.networks.reddit.listingBody
import com.aimdi.xtanative.networks.reddit.page
import com.aimdi.xtanative.networks.reddit.tokenBody
import com.aimdi.xtanative.ui.plugins.problemOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Reddit refusing the reader's network without an account (a VPN, some
 * mobile and hosting networks): every public host answers 403. The read
 * Home's timelines and the plugin's own tab share ([RedditFollowingFeed])
 * must say so as a refusal the settings can mend, never as an empty feed,
 * and the reader's own client id must still read through the API.
 */
class RedditRefusedNetworkTest {
    private val communities = listOf("dartlang", "kotlin")

    /** The token endpoint is on www.reddit.com too, so the public hosts are told by what is asked of them. */
    private fun isToken(asked: Asked) = asked.url.encodedPath.contains("access_token")

    /** Every account-free route refused; the API, where [api] is true, answering. */
    private fun refusing(api: Boolean = false) = FakeReddit { asked ->
        when {
            api && isToken(asked) -> page(tokenBody())
            api && asked.url.host == "oauth.reddit.com" -> page(listingBody())
            else -> page("", 403)
        }
    }

    private fun refusal(block: suspend () -> Unit): NetworkRequestException =
        assertFailsWith<NetworkRequestException> { runBlocking { block() } }

    @Test
    fun aNetworkRedditRefusesIsARefusalTheSettingsCanMendNeverAnEmptyFeed() {
        val fake = refusing()
        val error = refusal { RedditFollowingFeed(RedditClient(fake)).posts(communities) }

        assertEquals(403, error.code)
        assertEquals("reddit", error.network)
        assertTrue("both public hosts" in error.message.orEmpty(), error.message)
        assertEquals(Problem.Refused(403), problemOf(error), "what Home's chip is told")
        val trouble = RedditTrouble.of(error)
        assertEquals(RedditTrouble.BLOCKED, trouble)
        assertTrue(trouble.mendedInSettings)
        assertEquals(trouble, troubleOf(problemOf(error)), "the paged lists name it the same")
    }

    @Test
    fun everyAccountFreeRouteIsAskedOnceInItsOrderBeforeTheRefusalIsTold() {
        val fake = refusing()
        refusal { RedditClient(fake).listing("dartlang") }

        assertEquals(
            listOf(
                "www.reddit.com/svc/shreddit/community-more-posts/hot/",
                "old.reddit.com/r/dartlang/hot",
                "www.reddit.com/r/dartlang/hot.json",
                "old.reddit.com/r/dartlang/hot.json",
            ),
            fake.urls.map { it.host + it.encodedPath },
        )
    }

    @Test
    fun aRefusedNetworkIsNotAskedAgainWhileTheRoutesRest() {
        val fake = refusing()
        val feed = RedditFollowingFeed(RedditClient(fake))
        refusal { feed.posts(communities) }
        val asked = fake.asked.size

        val again = refusal { feed.posts(communities, forceRefresh = true) }

        assertEquals(asked, fake.asked.size, "a retry inside the cooldown reaches no host")
        assertEquals(403, again.code)
        assertNotNull(again.retryAt, "and says when the routes are asked again")
        assertEquals(RedditTrouble.BLOCKED, RedditTrouble.of(again))
    }

    @Test
    fun theReadersOwnClientIdReadsThroughTheApiWhereThePublicHostsRefuse() = runBlocking {
        val fake = refusing(api = true)
        val posts = RedditFollowingFeed(RedditClient(fake)).posts(communities, session = RedditSession(clientId = "mine"))

        assertTrue(posts.isNotEmpty())
        assertFalse(fake.asked.any { !isToken(it) && it.url.host != "oauth.reddit.com" }, "no account-free route is asked: ${fake.urls}")
    }

    @Test
    fun onlyWhatTheSettingsCanChangeOffersThem() {
        assertEquals(
            setOf(RedditTrouble.CLIENT_ID, RedditTrouble.NOT_CONFIGURED, RedditTrouble.BLOCKED),
            RedditTrouble.entries.filter { it.mendedInSettings }.toSet(),
        )
    }

    @Test
    fun timedOutAndRateLimitedUntilMapToNetworkAndRateLimitedTrouble() {
        assertEquals(RedditTrouble.NETWORK, troubleOf(Problem.TimedOut))
        assertEquals(RedditTrouble.RATE_LIMITED, troubleOf(Problem.RateLimitedUntil(1_700_000_000_000L)))
    }
}
