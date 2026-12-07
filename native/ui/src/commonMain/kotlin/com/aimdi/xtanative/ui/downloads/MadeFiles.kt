package com.aimdi.xtanative.ui.downloads

import java.io.File
import java.nio.file.Files

/**
 * Where bytes the app made itself (an export, a picture it drew) wait while
 * the platform saves them as a download: a file of their own in the app's
 * folder, which only the reader's account can read, never the system's
 * shared temporary folder. One the app was ended over is swept at the next
 * start.
 */
internal object MadeFiles {
    private const val PREFIX = "xta-made-"
    private const val SUFFIX = ".part"

    /** [bytes] in a new file in [folder], made with it; `Files` creates it for its owner alone where the file system knows owners. */
    fun stage(folder: File, bytes: ByteArray): File {
        folder.mkdirs()
        return Files.createTempFile(folder.toPath(), PREFIX, SUFFIX).toFile().apply { writeBytes(bytes) }
    }

    /** Removes what an earlier run left in [folder]: nothing takes a staged file up again. */
    fun sweep(folder: File) {
        folder.listFiles { file -> file.isFile && file.name.startsWith(PREFIX) && file.name.endsWith(SUFFIX) }?.forEach { it.delete() }
    }
}
