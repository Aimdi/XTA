package com.aimdi.xtanative.ui.settings

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals

/** An exported backup can carry the X sessions: it is the reader's own to read, even over an older readable one. */
class BackupFileTest {
    @Test
    fun anExportIsReadableByItsOwnerOnly() {
        val folder = Files.createTempDirectory("downloads").toFile()
        val file = File(folder, "xta-backup.json").apply {
            writeText("old")
            Files.setPosixFilePermissions(toPath(), PosixFilePermissions.fromString("rw-r--r--"))
        }
        BackupFile.write(file, """{"accounts":[]}""")
        assertEquals("""{"accounts":[]}""", file.readText())
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        assertEquals(listOf("xta-backup.json"), folder.list()!!.toList())
        folder.deleteRecursively()
    }

    @Test
    fun aBackupWrittenInPlaceIsItsOwnersBeforeAnythingIsInIt() {
        val folder = Files.createTempDirectory("downloads").toFile()
        val older = File(folder, "older.json").apply {
            writeText("old")
            Files.setPosixFilePermissions(toPath(), PosixFilePermissions.fromString("rw-r--r--"))
        }
        listOf(older, File(folder, "new.json")).forEach { file ->
            var whileWritten = ""
            BackupFile.inPlace(file) {
                whileWritten = PosixFilePermissions.toString(Files.getPosixFilePermissions(it.toPath()))
                it.writeText("sessions")
            }
            assertEquals("rw-------", whileWritten, file.name)
            assertEquals("sessions", file.readText())
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        }
        folder.deleteRecursively()
    }

    @Test
    fun aBackupThatFailsHalfwayInPlaceStaysItsOwners() {
        val folder = Files.createTempDirectory("downloads").toFile()
        val file = File(folder, "xta-backup.json")
        runCatching {
            BackupFile.inPlace(file) {
                it.writeText("half")
                throw java.io.IOException("disk full")
            }
        }
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
        folder.deleteRecursively()
    }
}
