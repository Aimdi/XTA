package com.aimdi.xtanative.data.plugins

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.session.SavedSearch
import com.aimdi.xtanative.core.session.Session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PluginMembersTest {
    private val session = Session(
        groups = listOf(
            FollowGroup("art", "Art", listOf("12", "bluesky:did:plc:maya", "reddit:kotlin", "from:someone", "blueskyfan")),
            FollowGroup("inner", "Inner", listOf("bluesky:alice.bsky.social", "bluesky:did:plc:maya")),
            FollowGroup("other", "Other", listOf("reddit:android")),
        ),
        searches = listOf(SavedSearch("from:someone", 0)),
        nesting = mapOf("inner" to "art"),
    )

    @Test
    fun aGroupsPluginMembersAreItsAndItsNestedGroupsByPluginEachOnce() {
        val members = PluginMembers.of(session, "art", emptySet(), setOf("bluesky", "reddit"))
        assertEquals(mapOf("bluesky" to listOf("did:plc:maya", "alice.bsky.social"), "reddit" to listOf("kotlin")), members)
    }

    @Test
    fun aSearchWithAColonStaysASearchAndAPluginNotRunningIsLeftOut() {
        val members = PluginMembers.of(session, "art", emptySet(), setOf("bluesky", "from"))
        assertEquals(setOf("bluesky"), members.keys, "\"from:someone\" is a search followed here, reddit is not running")
    }

    @Test
    fun theGroupsReadAlongsideBringTheirMembersToo() {
        val members = PluginMembers.of(session, "inner", setOf("other"), setOf("reddit", "bluesky"))
        assertEquals(listOf("android"), members["reddit"])
        assertEquals(listOf("alice.bsky.social", "did:plc:maya"), members["bluesky"])
    }

    @Test
    fun aMembersPageIsAskedOfThePluginWhoseAccountItIs() {
        assertEquals("websources" to "lobsters/hottest", PluginMembers.owner("websources:lobsters/hottest", setOf("websources", "rss")))
        assertEquals("rss" to "https://blog.example/feed", PluginMembers.owner("rss:https://blog.example/feed", setOf("rss")), "an account holding a colon keeps it")
        assertEquals(null, PluginMembers.owner("12", setOf("rss")), "an X account is X's")
        assertEquals(null, PluginMembers.owner("bluesky:did:plc:maya", setOf("rss")), "a plugin that is not running opens nothing")
        assertEquals(null, PluginMembers.owner("from:someone", setOf("from"), searches = setOf("from:someone")), "a search followed here stays a search")
    }

    @Test
    fun anAccountItsPluginUnfollowedLeavesEveryGroupAndTheOthersStay() {
        val left = PluginMembers.unfollowed(session, "bluesky", "did:plc:maya")
        assertEquals(listOf("12", "reddit:kotlin", "from:someone", "blueskyfan"), left.groups.first { it.id == "art" }.memberIds)
        assertEquals(listOf("bluesky:alice.bsky.social"), left.groups.first { it.id == "inner" }.memberIds)
        assertEquals(session.groups.last(), left.groups.last())
        assertEquals(session, PluginMembers.unfollowed(session, "from", "someone"), "a saved search spelled so stays the search it is")
    }

    @Test
    fun aMemberIsThePluginsIdAndItsAccount() {
        assertEquals("bluesky:did:plc:maya", PluginMembers.memberId("bluesky", "did:plc:maya"))
        assertTrue(PluginMembers.accounts(listOf("bluesky:", ":x", "12"), setOf("bluesky", "")).isEmpty(), "no account, or no plugin, is no member")
    }

    @Test
    fun aMemberOpensOnTheScreenItsRowNamesElseTheOneItsPluginHasForTheAccount() {
        val asked = mutableListOf<Pair<String, String>>()
        val forAccount = { plugin: String, account: String -> asked += plugin to account; if (plugin == "rss") "feed?u=$account" else null }
        val running = setOf("rss", "bluesky")
        assertEquals(
            Destination.PluginRoute("bluesky", "profile/maya"),
            PluginMembers.destination("bluesky:did:plc:maya", "profile/maya", running, forAccount = forAccount),
            "the row's own screen first",
        )
        assertTrue(asked.isEmpty(), "the plugin is not asked when the row names a screen")
        assertEquals(
            Destination.PluginRoute("rss", "feed?u=https://blog.example/feed"),
            PluginMembers.destination("rss:https://blog.example/feed", null, running, forAccount = forAccount),
        )
        assertEquals(listOf("rss" to "https://blog.example/feed"), asked, "asked for the account as the group holds it")
    }

    @Test
    fun aMemberWithNoScreenOrNoPluginRunningOrOfXOpensNothing() {
        val forAccount = { _: String, _: String -> null as String? }
        assertEquals(null, PluginMembers.destination("bluesky:did:plc:maya", null, setOf("bluesky"), forAccount = forAccount), "neither names a screen")
        assertEquals(null, PluginMembers.destination("reddit:kotlin", "r/kotlin", setOf("bluesky"), forAccount = forAccount), "its plugin is not running")
        assertEquals(null, PluginMembers.destination("12", "profile", setOf("bluesky"), forAccount = forAccount), "an X account is X's")
        assertEquals(
            null,
            PluginMembers.destination("from:someone", "x", setOf("from"), searches = setOf("from:someone"), forAccount = forAccount),
            "a search followed here stays a search",
        )
    }
}
