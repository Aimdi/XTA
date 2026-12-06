package com.aimdi.xtanative.ui.common

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChildProcessTest {
    private val archive = "-XX:SharedArchiveFile=/c/1.jsa -Xshare:auto"

    @Test
    fun `the reader's own options come back`() {
        val env = mutableMapOf(
            "JAVA_TOOL_OPTIONS" to "$archive -Dfoo=1",
            ChildProcess.ORIGINAL to "-Dfoo=1",
            ChildProcess.WAS_SET to "1",
            "PATH" to "/usr/bin",
        )
        ChildProcess.restore(env)
        assertEquals(mapOf("JAVA_TOOL_OPTIONS" to "-Dfoo=1", "PATH" to "/usr/bin"), env)
    }

    @Test
    fun `an empty value the reader had stays set`() {
        val env = mutableMapOf("JAVA_TOOL_OPTIONS" to archive, ChildProcess.ORIGINAL to "", ChildProcess.WAS_SET to "1")
        ChildProcess.restore(env)
        assertEquals(mapOf("JAVA_TOOL_OPTIONS" to ""), env)
    }

    @Test
    fun `options the reader did not have are taken out`() {
        val env = mutableMapOf("JAVA_TOOL_OPTIONS" to archive, ChildProcess.ORIGINAL to "", ChildProcess.WAS_SET to "0", "HOME" to "/h")
        ChildProcess.restore(env)
        assertEquals(mapOf("HOME" to "/h"), env)
    }

    @Test
    fun `without the launcher's marks nothing changes`() {
        val env = mutableMapOf("JAVA_TOOL_OPTIONS" to "-Dbar=2", "HOME" to "/h")
        ChildProcess.restore(env)
        assertEquals(mapOf("JAVA_TOOL_OPTIONS" to "-Dbar=2", "HOME" to "/h"), env)
    }

    @Test
    fun `a builder has the reader's environment`() {
        val env = ChildProcess.builder("true").environment()
        assertEquals(false, ChildProcess.WAS_SET in env)
        assertEquals(false, ChildProcess.ORIGINAL in env)
    }

    @Test
    fun `a helper is started with no pipe to the app`() {
        val builder = ChildProcess.detached(ChildProcess.builder("true"))
        assertEquals(ProcessBuilder.Redirect.DISCARD, builder.redirectOutput())
        assertTrue(builder.redirectErrorStream(), "errors go where the output goes: nowhere")
        assertEquals(File("/dev/null"), builder.redirectInput().file())
    }

    @Test
    fun `a helper that writes much is never held up by it`() {
        // More than a pipe holds (64 KB): with a pipe nobody reads, the helper would block on it for ever.
        val helper = ChildProcess.start("sh", "-c", "head -c 1000000 /dev/zero")
        assertTrue(helper.waitFor(10, TimeUnit.SECONDS), "the helper ended")
        assertEquals(0, helper.exitValue())
    }
}
