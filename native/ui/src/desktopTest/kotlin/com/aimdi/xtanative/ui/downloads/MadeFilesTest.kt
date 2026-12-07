package com.aimdi.xtanative.ui.downloads

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Where a file the app made waits to be saved, and what a start clears of it. */
class MadeFilesTest {
    private val folder = File(Files.createTempDirectory("made-files").toFile(), "made-parts")

    @Test
    fun aMadeFileWaitsInTheAppsFolderForItsOwnerAlone() {
        val staged = MadeFiles.stage(folder, byteArrayOf(1, 2, 3))
        assertEquals(folder, staged.parentFile)
        assertContentEquals(byteArrayOf(1, 2, 3), staged.readBytes())
        val allowed = try {
            Files.getPosixFilePermissions(staged.toPath())
        } catch (_: UnsupportedOperationException) {
            return
        }
        assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), allowed)
    }

    @Test
    fun aStartClearsWhatTheLastRunLeftAndNothingElse() {
        val left = MadeFiles.stage(folder, byteArrayOf(1))
        val other = File(folder, "notes.txt").apply { writeText("kept") }
        MadeFiles.sweep(folder)
        assertFalse(left.exists())
        assertTrue(other.exists())
    }

    @Test
    fun aFolderNeverMadeIsNothingToClear() {
        MadeFiles.sweep(File(folder, "missing"))
    }
}
