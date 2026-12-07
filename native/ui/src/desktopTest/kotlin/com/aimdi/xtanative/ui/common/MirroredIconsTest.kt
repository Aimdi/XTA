package com.aimdi.xtanative.ui.common

import androidx.compose.ui.graphics.vector.ImageVector
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MirroredIconsTest {
    @Test
    fun aCopyMirrorsAndDrawsTheSame() {
        val mirrored = GroupIcons.ChevronRight.autoMirrored()
        assertTrue(mirrored.autoMirror)
        assertSameDrawing(GroupIcons.ChevronRight, mirrored)
        assertSame(mirrored, mirrored.autoMirrored(), "one that mirrors already is itself")
    }

    @Test
    fun thePluginsIconsStayAsTheyKnowThem() {
        assertFalse(GroupIcons.ChevronRight.autoMirror)
        assertFalse(PostIcons.OpenInNew.autoMirror)
        listOf(
            MirroredIcons.ChevronRight, MirroredIcons.Undo, MirroredIcons.OpenInNew,
            MirroredIcons.Sort, MirroredIcons.SubdirectoryArrow, MirroredIcons.TrendingUp,
        ).forEach { assertTrue(it.autoMirror, it.name) }
        assertSameDrawing(PostIcons.SubdirectoryArrow, MirroredIcons.SubdirectoryArrow)
    }

    private fun assertSameDrawing(original: ImageVector, copy: ImageVector) {
        assertEquals(original.name, copy.name)
        assertEquals(original.defaultWidth, copy.defaultWidth)
        assertEquals(original.defaultHeight, copy.defaultHeight)
        assertEquals(original.viewportWidth, copy.viewportWidth)
        assertEquals(original.viewportHeight, copy.viewportHeight)
        assertEquals(original.tintColor, copy.tintColor)
        // The copy's drawing is the original's root inside a group of the same attributes.
        assertEquals(1, copy.root.size)
        assertEquals(original.root, copy.root[0])
    }
}
