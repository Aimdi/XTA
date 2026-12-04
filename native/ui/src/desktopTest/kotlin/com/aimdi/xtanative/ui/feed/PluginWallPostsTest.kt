package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.NetworkPost
import com.aimdi.xtanative.ui.plugins.TextRun
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PluginWallPostsTest {
    private val picture = listOf(MediaItem("https://x.test/a.jpg"))

    @Test
    fun aWallShowsThePostsWithMediaOnceAndLeavesOutTheWarnedOnes() {
        val posts = listOf(
            NetworkPost("1", "a", "A", "a", media = picture),
            NetworkPost("2", "a", "A", "a"),
            NetworkPost("3", "a", "A", "a", media = picture, warning = "Sensitive"),
            NetworkPost("1", "a", "A", "a", media = picture),
        )
        assertEquals(listOf("1"), PluginWallPosts.shown(posts).map { it.id })
    }

    @Test
    fun aCardSaysThePostsTitleOrItsTextOnOneLine() {
        assertEquals("My cat", PluginWallPosts.words(NetworkPost("1", "a", "A", "a", title = "My cat", text = listOf(TextRun.Plain("hello")))))
        assertEquals("hello there", PluginWallPosts.words(NetworkPost("1", "a", "A", "a", title = " ", text = listOf(TextRun.Plain("hello\n\n"), TextRun.Plain("there ")))))
        assertNull(PluginWallPosts.words(NetworkPost("1", "a", "A", "a")))
    }
}
