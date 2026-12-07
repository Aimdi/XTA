package com.aimdi.xtanative.store

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.lang.ref.WeakReference
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One file of the store, read whole and replaced whole: the new text goes to
 * a file beside it first and then takes its name, so a crash mid-write never
 * leaves half a file. Reads and writes of one file take turns.
 *
 * A write or delete, once asked for, runs to its end and returns normally
 * even when its caller is cancelled meanwhile (a screen closed while it saved):
 * a store that shows what it wrote right after this returns then never shows
 * less than the disk holds, nor writes over it later with what it held before.
 */
class StoreFile internal constructor(private val file: File, private val io: CoroutineDispatcher) {
    constructor(file: File) : this(file, Dispatchers.IO)

    private val mutex = Mutex()

    /** The text, or null when nothing was written yet. */
    suspend fun read(): String? = mutex.withLock {
        withContext(io) {
            file.sweepStagedOnce()
            file.takeIf { it.isFile }?.readText()
        }
    }

    suspend fun write(text: String): Unit = withContext(NonCancellable) {
        mutex.withLock { withContext(io) { file.replaceWith(text) } }
    }

    suspend fun delete(): Boolean = withContext(NonCancellable) {
        mutex.withLock { withContext(io) { file.delete() } }
    }

    /** [File.keepUnreadable] between this file's reads and writes. */
    suspend fun keepUnreadable(): File = mutex.withLock {
        withContext(io) { file.keepUnreadable() }
    }
}

/**
 * The directory the app gives the store; each name is the same [StoreFile]
 * for as long as anything holds it, so its reads and writes take turns. One
 * nothing holds is let go: a store with a file per key (a profile, a feed)
 * would otherwise keep one for every key this run touched.
 */
class StoreDir(val root: File) {
    /** Where the files are read and written: the IO threads, or the steps a test takes one at a time. */
    internal var io: CoroutineDispatcher = Dispatchers.IO
        private set

    internal constructor(root: File, io: CoroutineDispatcher) : this(root) {
        this.io = io
    }

    private val files = HashMap<String, WeakReference<StoreFile>>()
    private var sweepAt = SWEEP_FROM
    private val unreadableNames = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The files found there but unreadable by the stores that keep a value
     * whole, which write nothing over them until they read again: Settings ›
     * Data names them.
     */
    val unreadable: StateFlow<Set<String>> = unreadableNames.asStateFlow()

    internal fun markUnreadable(name: String, unreadable: Boolean) =
        unreadableNames.update { if (unreadable) it + name else it - name }

    /** [name] may hold one level of folder ("saved/folders.json"). */
    @Synchronized
    fun file(name: String): StoreFile {
        files[name]?.get()?.let { return it }
        if (files.size >= sweepAt) {
            files.values.removeAll { it.get() == null }
            sweepAt = maxOf(SWEEP_FROM, files.size * 2)
        }
        return StoreFile(File(root, name), io).also { files[name] = WeakReference(it) }
    }

    /** How many names are remembered, let go or not (tests). */
    internal val remembered: Int @Synchronized get() = files.size

    private companion object {
        /** Names remembered before the ones let go are forgotten; then twice as many as were still held. */
        const val SWEEP_FROM = 64
    }
}

/**
 * Replaces this file's text with [text] whole: written beside it and flushed
 * to the disk first, then given its name, and the folder's names flushed in
 * turn, so neither a crash nor a power loss mid-save leaves it half written,
 * empty, or back to what it held before.
 */
fun File.replaceWith(text: String) = replaceWith(text.toByteArray())

/**
 * [replaceWith] for bytes. Each write stages in its own temp file, so two
 * writers never share one half-written file; the result is readable by the
 * owner only where the file system has POSIX permissions.
 */
fun File.replaceWith(bytes: ByteArray) = replaceThrough { it.write(bytes) }

/** [replaceWith] by a copy of [source]'s bytes, streamed rather than held whole. */
fun File.replaceWithCopyOf(source: File) = replaceThrough { out -> source.inputStream().use { it.copyTo(out) } }

/**
 * Replaces each file with its text as [replaceWith] does, as one batch: every
 * staging file is written (the owner's only), then each is flushed, then each
 * takes its name, and each folder's names are flushed once. That waits on the
 * disk far less than a [replaceWith] per file. A failure before the names are
 * taken leaves every file as it was, and no staging file behind.
 */
internal fun replaceAll(files: List<Pair<File, String>>) {
    if (files.isEmpty()) return
    val staged = ArrayList<Pair<Path, File>>(files.size)
    try {
        for ((file, text) in files) {
            val folder = file.absoluteFile.parentFile.apply { mkdirs() }
            file.sweepStagedOnce()
            val part = Files.createTempFile(folder.toPath(), ".${file.name}.", ".part")
            staged += part to file
            Files.write(part, text.toByteArray())
        }
        staged.forEach { (part, _) -> FileChannel.open(part, StandardOpenOption.WRITE).use { it.force(true) } }
        staged.forEach { (part, file) -> moveOver(part, file.toPath()) }
    } catch (failure: Throwable) {
        staged.forEach { (part, _) -> runCatching { Files.deleteIfExists(part) } }
        throw failure
    }
    staged.mapTo(LinkedHashSet()) { (_, file) -> file.absoluteFile.parentFile }.forEach(::syncFolder)
}

/**
 * Flushes [folder]'s names to the disk: a file just given its name there, or
 * made there, then keeps it through a power loss, which its own flush does
 * not promise. False where the file system or the platform cannot open a
 * folder for that; the write it follows stands all the same.
 */
internal fun syncFolder(folder: File): Boolean =
    runCatching { FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) } }.isSuccess

/**
 * Writes this file, one the reader chose in a save dialog, through [write].
 * One already there is replaced as [replaceWith] does but keeps its
 * permissions, so a write that fails or is cancelled leaves it as it was and
 * only the staging file goes. A new file, or one whose folder takes no file
 * beside it, is written in place; removed when the write fails only if it
 * was not there before, as a file of the reader's is never deleted. A file
 * its owner made read-only is refused, as writing into it would be.
 */
fun File.saveChosen(write: (OutputStream) -> Unit) {
    val target = canonicalFile
    if (target.isFile && !target.canWrite()) throw AccessDeniedException(target, reason = "read-only")
    val staged = if (target.isFile) target.stagedBeside() else null
    if (staged == null) return target.writeInPlace(write, existed = target.isFile)
    runCatching { Files.setPosixFilePermissions(staged, Files.getPosixFilePermissions(target.toPath())) }
    target.replaceFrom(staged, write)
}

private fun File.stagedBeside(): Path? = try {
    sweepStagedOnce()
    Files.createTempFile(absoluteFile.parentFile.toPath(), ".$name.", ".part")
} catch (_: IOException) {
    null
}

private fun File.writeInPlace(write: (OutputStream) -> Unit, existed: Boolean) {
    try {
        FileOutputStream(this).use(write)
    } catch (failure: Throwable) {
        if (!existed) delete()
        throw failure
    }
}

private fun File.replaceThrough(write: (FileOutputStream) -> Unit) {
    val folder = absoluteFile.parentFile.apply { mkdirs() }
    sweepStagedOnce()
    replaceFrom(Files.createTempFile(folder.toPath(), ".$name.", ".part"), write)
}

private fun File.replaceFrom(partial: Path, write: (FileOutputStream) -> Unit) {
    try {
        FileOutputStream(partial.toFile()).use {
            write(it)
            it.fd.sync()
        }
        moveOver(partial, toPath())
    } catch (failure: Throwable) {
        Files.deleteIfExists(partial)
        throw failure
    }
    syncFolder(absoluteFile.parentFile)
}

private fun moveOver(from: Path, to: Path) {
    try {
        Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
    }
}

/** Later than any staging file an earlier run left, earlier than any this run makes; the slack covers coarse file times. */
private val thisRunStarted = System.currentTimeMillis() - 2_000

/**
 * Per folder, the stale staging files found when this run first wrote or read
 * there and not yet swept: one listing each, however many files it holds. A
 * file's are taken off as they are swept, so a folder without any keeps
 * nothing per file of it.
 */
private val staleInFolder = ConcurrentHashMap<String, List<File>>()

private val stagedName = Regex("^\\..+\\.[0-9]+\\.part$")

/** Whether [file] is a [replaceWith] staging file an earlier run left behind when it stopped mid-write. */
fun isStaleStagedWrite(file: File, before: Long = thisRunStarted): Boolean =
    stagedName.matches(file.name) && file.isFile && file.lastModified() < before

/** The first time this run touches this file: the staging files of its own an earlier run's crash left beside it go. */
private fun File.sweepStagedOnce() {
    val target = absoluteFile
    val folder = target.parentFile ?: return
    val stale = staleInFolder.computeIfAbsent(folder.path) { folder.listFiles()?.filter { isStaleStagedWrite(it) }.orEmpty() }
    if (stale.isEmpty()) return
    val prefix = ".${target.name}."
    val own = stale.filter { it.name.startsWith(prefix) && it.name.removePrefix(prefix).removeSuffix(".part").all(Char::isDigit) }
    if (own.isEmpty()) return
    staleInFolder.computeIfPresent(folder.path) { _, left -> left - own.toSet() }
    own.forEach { it.delete() }
}

/**
 * A copy of this file's bytes beside it as `<name>.unreadable-<millis>`, for a
 * file this build cannot read, before anything may replace it. It never
 * replaces an earlier copy; one already holding the same bytes is answered
 * instead of a second.
 */
fun File.keepUnreadable(now: Long = System.currentTimeMillis()): File {
    val bytes = readBytes()
    val folder = absoluteFile.parentFile
    val prefix = "$name.unreadable-"
    folder.listFiles { f -> f.name.startsWith(prefix) && f.length() == bytes.size.toLong() }
        ?.firstOrNull { runCatching { it.readBytes().contentEquals(bytes) }.getOrDefault(false) }
        ?.let { return it }
    var stamp = now
    while (!File(folder, "$prefix$stamp").createNewFile()) stamp++
    val aside = File(folder, "$prefix$stamp")
    try {
        aside.replaceWith(bytes)
    } catch (failure: Throwable) {
        aside.delete()
        throw failure
    }
    return aside
}
