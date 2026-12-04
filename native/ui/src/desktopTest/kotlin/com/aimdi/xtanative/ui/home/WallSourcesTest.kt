package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.session.DeckColumn
import com.aimdi.xtanative.core.backup.FollowGroup
import kotlin.test.Test
import kotlin.test.assertEquals

class WallSourcesTest {
    private val names = ColumnNames(
        groups = listOf(FollowGroup("g1", "Art", listOf("1")), FollowGroup("g2", "News", listOf("2"))),
        available = listOf(StripNetwork("reddit", "Reddit")),
        antennas = mapOf("a1" to "Cats"),
        folders = mapOf("f1" to "Kept"),
        searches = listOf("kotlin"),
    )

    @Test
    fun theWallListsTheFeedsItCanReadInTheirOrder() {
        assertEquals(
            listOf(DeckColumn.Following, DeckColumn.Group("g1"), DeckColumn.Group("g2"), DeckColumn.Search("kotlin"), DeckColumn.Antenna("a1")),
            WallSources.of(names),
            "Saved's folders are not feeds the wall pages through",
        )
    }

    @Test
    fun aPluginWithAFeedIsASourceAfterTheGroups() {
        assertEquals(
            listOf(DeckColumn.Following, DeckColumn.Group("g1"), DeckColumn.Group("g2"), DeckColumn.Network("pixiv"), DeckColumn.Network("rss"), DeckColumn.Search("kotlin"), DeckColumn.Antenna("a1")),
            WallSources.of(names, setOf("rss", "pixiv")),
        )
        assertEquals(DeckColumn.Network("rss"), WallSources.chosen("@network:rss", WallSources.of(names, setOf("rss"))))
    }

    @Test
    fun theSourceLastChosenIsShownWhileItIsStillOffered() {
        val sources = WallSources.of(names)
        assertEquals(DeckColumn.Group("g2"), WallSources.chosen("g2", sources))
        assertEquals(DeckColumn.Following, WallSources.chosen("", sources), "nothing chosen yet")
        assertEquals(DeckColumn.Following, WallSources.chosen("gone", sources), "a group since deleted")
        assertEquals(DeckColumn.Following, WallSources.chosen("g1", emptyList()))
    }
}
