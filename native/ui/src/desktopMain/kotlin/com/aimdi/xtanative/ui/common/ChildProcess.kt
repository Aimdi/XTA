package com.aimdi.xtanative.ui.common

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Starts the desktop's helper programs (xdg-open, a file manager) with the
 * environment the reader started XTA with. The launcher
 * (packaging/linux/xta-native-launch) puts its class-data archive into
 * JAVA_TOOL_OPTIONS, which every child would inherit: a Java program opened
 * from XTA would try XTA's archive. The launcher keeps the reader's own value
 * in [ORIGINAL], and whether there was one in [WAS_SET]; a child gets that
 * back ([restore]).
 */
object ChildProcess {
    /** The reader's own JAVA_TOOL_OPTIONS, as the launcher found it. */
    const val ORIGINAL = "XTA_NATIVE_ORIG_JTO"

    /** "1" when the reader had JAVA_TOOL_OPTIONS set, "0" when not; absent when the launcher left it alone. */
    const val WAS_SET = "XTA_NATIVE_ORIG_JTO_SET"

    private const val OPTIONS = "JAVA_TOOL_OPTIONS"

    /** A [ProcessBuilder] for [command] whose environment is the reader's ([restore]). */
    fun builder(vararg command: String): ProcessBuilder = ProcessBuilder(*command).also { restore(it.environment()) }

    /**
     * Starts [command] with the reader's environment, detached from the app's
     * pipes ([detached]): nothing reads a helper's output, and a browser or
     * file manager xdg-open starts inherits it and lives on after the app.
     */
    fun start(vararg command: String): Process = detached(builder(*command)).start()

    /**
     * Starts [command] as [start] does and says whether the desktop took it:
     * false when it could not be started, or ended in failure within
     * [waitMs], as xdg-open does at once where no program opens the file or
     * folder (its exit status 3 or 4), so the reader is told instead of
     * nothing happening. One still running by then is taken as opened: a
     * desktop without a session's opener runs the program itself and ends
     * with it. Waits, so never on the window's thread.
     */
    fun opened(vararg command: String, waitMs: Long = OPEN_WAIT_MS): Boolean = runCatching {
        val helper = start(*command)
        !helper.waitFor(waitMs, TimeUnit.MILLISECONDS) || helper.exitValue() == 0
    }.getOrDefault(false)

    /** How long [opened] waits for a helper's word: xdg-open's refusal comes within a moment. */
    private const val OPEN_WAIT_MS = 2_000L

    /**
     * [builder] with no input and its output and errors discarded. A pipe
     * left to the app would fill once a chatty browser started through
     * xdg-open had written 64 KB of logs to it, and block that browser, and
     * break it (SIGPIPE) once the app quits and the pipe has no reader.
     */
    fun detached(builder: ProcessBuilder): ProcessBuilder = builder
        .redirectInput(ProcessBuilder.Redirect.from(File(NOWHERE)))
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)

    private const val NOWHERE = "/dev/null"

    /**
     * Puts the reader's JAVA_TOOL_OPTIONS back into [environment] (or takes it
     * out, when they had none) and drops the launcher's two marks. Without the
     * marks (XTA started without the launcher) nothing changes.
     */
    fun restore(environment: MutableMap<String, String>) {
        val wasSet = environment.remove(WAS_SET) ?: return
        val original = environment.remove(ORIGINAL).orEmpty()
        when (wasSet) {
            "1" -> environment[OPTIONS] = original
            else -> environment.remove(OPTIONS)
        }
    }
}
