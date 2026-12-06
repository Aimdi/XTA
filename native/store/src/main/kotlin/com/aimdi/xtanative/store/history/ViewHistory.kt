package com.aimdi.xtanative.store.history

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.PrefSection
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What a history entry opens again. */
enum class HistoryKind(val stored: String) {
    POST("post"),
    PROFILE("profile"),
    ;

    companion object {
        fun of(raw: String?): HistoryKind? = entries.firstOrNull { it.stored == raw }
    }
}

/**
 * A post or a profile the reader opened, at [at] (epoch milliseconds): a
 * post by its id with its author's name and handle and the start of its
 * text, a profile by its handle ([target]) with its name.
 */
data class HistoryEntry(
    val kind: HistoryKind,
    val target: String,
    val name: String,
    val handle: String,
    val text: String = "",
    val at: Long,
) {
    /** One entry a post or profile: opening it again moves it to the top. */
    val key: String get() = kind.stored + ":" + target.lowercase()

    /** Whether the search [query] finds it, in its name, handle or text, whatever the case. */
    fun matches(query: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || listOf(name, handle, text).any { it.contains(q, ignoreCase = true) }
    }
}

/** The history's rules, apart from its file. */
object HistoryRules {
    /** How many entries the history keeps: the oldest go past it. */
    const val CAP = 500

    /** How much of a post's text an entry keeps: enough to find it again by. */
    const val TEXT_CHARS = 280

    /** [entries] with [entry] first, any earlier entry of the same post or profile gone, at most [CAP]. */
    fun recorded(entries: List<HistoryEntry>, entry: HistoryEntry): List<HistoryEntry> =
        (listOf(entry.copy(text = entry.text.take(TEXT_CHARS))) + entries.filterNot { it.key == entry.key }).take(CAP)
}

/**
 * The posts and profiles opened, newest first, on this device only: one
 * file of the store (written owner-only, as every store file is), never
 * read by a backup or its WebDAV sync, and never sent anywhere. A file
 * that cannot be understood is first copied aside to
 * `history.json.unreadable-<millis>`, the history starting afresh; one that
 * cannot be opened at all reads as empty and is never written over.
 */
class ViewHistory(private val dir: StoreDir) {
    private val file = dir.file(FILE)
    private val mutex = Mutex()
    private val current = MutableStateFlow<List<HistoryEntry>?>(null)

    /** The history, read on first collection, then each change; empty while the file cannot be opened. */
    val entries: Flow<List<HistoryEntry>> = flow {
        if (mutex.withLock { loaded() } == null) emit(emptyList())
        emitAll(current.filterNotNull())
    }

    /** The history; empty while the file cannot be opened, which the next call tries again. */
    suspend fun load(): List<HistoryEntry> = mutex.withLock { loaded().orEmpty() }

    /** Adds [entry]; nothing is written while the file cannot be opened. */
    suspend fun record(entry: HistoryEntry) {
        mutex.withLock { loaded()?.let { save(HistoryRules.recorded(it, entry)) } }
    }

    suspend fun remove(key: String) {
        mutex.withLock {
            val all = loaded() ?: return@withLock
            if (all.any { it.key == key }) save(all.filterNot { it.key == key })
        }
    }

    /**
     * Everything forgotten: the file goes too, and every copy set aside when it
     * once could not be read, as they hold what was viewed. Once begun it runs
     * to its end, so a caller cancelled meanwhile never leaves the entries
     * shown, for the next [record] to write back.
     */
    suspend fun clear() = mutex.withLock {
        withContext(NonCancellable) {
            file.delete()
            current.value = emptyList()
            withContext(Dispatchers.IO) { dir.root.listFiles { f -> f.name.startsWith("$FILE.unreadable") }?.forEach { it.delete() } }
        }
    }

    /** The history; null while the file cannot be opened or its copy aside cannot be made, so nothing replaces it. */
    private suspend fun loaded(): List<HistoryEntry>? {
        current.value?.let { return it }
        val stored = try {
            file.read()?.let { text -> decode(text) ?: emptyList<HistoryEntry>().also { file.keepUnreadable() } }.orEmpty()
        } catch (_: IOException) {
            return null
        }
        return stored.also { current.value = it }
    }

    private suspend fun save(entries: List<HistoryEntry>) {
        file.write(encode(entries))
        current.value = entries
    }

    internal companion object {
        const val FILE = "history.json"
        private const val VERSION = 1

        fun encode(entries: List<HistoryEntry>): String = buildJsonObject {
            put("v", VERSION)
            put(
                "entries",
                JsonArray(
                    entries.map { entry ->
                        buildJsonObject {
                            put("kind", entry.kind.stored)
                            put("target", entry.target)
                            put("name", entry.name)
                            put("handle", entry.handle)
                            if (entry.text.isNotEmpty()) put("text", entry.text)
                            put("at", entry.at)
                        }
                    },
                ),
            )
        }.toString()

        fun decode(text: String): List<HistoryEntry>? {
            val root = J.parse(text)
            if (root["v"].int != VERSION) return null
            return root["entries"].list.mapNotNull { row ->
                HistoryEntry(
                    kind = HistoryKind.of(row["kind"].string) ?: return@mapNotNull null,
                    target = row["target"].string?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
                    name = row["name"].string.orEmpty(),
                    handle = row["handle"].string.orEmpty(),
                    text = row["text"].string.orEmpty(),
                    at = row["at"].long ?: 0,
                )
            }.take(HistoryRules.CAP)
        }
    }
}

/** History's own switch, which XTA never had: outside XtaPrefs, as DesktopPrefs are. */
object HistoryPrefs : PrefSection() {
    /** History keeps the posts and profiles opened, on this device only ([ViewHistory]); on until the reader turns it off. */
    val keep = flag("history.keep", true, seeded = false)
}
