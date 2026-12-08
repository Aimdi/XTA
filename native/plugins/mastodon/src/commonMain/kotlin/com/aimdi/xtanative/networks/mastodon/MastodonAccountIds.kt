package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.json.J
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Safe JSON codec for persisted `(instance, acct) -> accountId` lookups.
 * Malformed, truncated, or schema-drifted JSON decodes to whatever valid
 * entries remain (or an empty map), never throwing.
 */
object MastodonAccountIdCodec {
    fun encode(entries: Map<String, String>): String = buildJsonObject {
        put(
            "entries",
            JsonArray(
                entries.mapNotNull { (key, id) ->
                    val sep = key.indexOf(KEY_SEP)
                    val trimmedId = id.trim()
                    if (sep <= 0 || sep >= key.lastIndex || trimmedId.isEmpty()) return@mapNotNull null
                    buildJsonObject {
                        put("instance", key.substring(0, sep))
                        put("acct", key.substring(sep + 1))
                        put("id", trimmedId)
                    }
                },
            ),
        )
    }.toString()

    fun decode(text: String?, maxEntries: Int = MastodonAccountIds.MAX_ENTRIES): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>(16, 0.75f, true)
        if (text.isNullOrBlank()) return out
        val cap = maxEntries.coerceAtLeast(1)
        val root = J.parse(text)
        for (row in root["entries"].list) {
            val instance = row["instance"].string?.let(MastodonInstances::normalise) ?: continue
            val acct = row["acct"].string?.let(MastodonAcct::normalise)?.lowercase() ?: continue
            val id = row["id"].string?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            out["$instance$KEY_SEP$acct"] = id
            while (out.size > cap) out.remove(out.keys.first())
        }
        return out
    }

    internal const val KEY_SEP = '\u0000'
}

/**
 * Bounded LRU cache of `(instance, acct) -> accountId` mappings with optional
 * async JSON persistence so cold starts skip `/api/v1/accounts/lookup` for
 * previously resolved accounts.
 */
class MastodonAccountIds(
    private val read: (suspend () -> String?)? = null,
    private val write: (suspend (String) -> Unit)? = null,
    private val maxEntries: Int = MAX_ENTRIES,
    private val writeDelayMillis: Long = WRITE_DELAY_MILLIS,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val lock = Any()
    private val entries = LinkedHashMap<String, String>(16, 0.75f, true)
    private val loadMutex = Mutex()
    private val persistMutex = Mutex()

    @Volatile
    private var loaded = read == null

    @Volatile
    private var dirty = false
    private var persistJob: Job? = null
    private var delayWakeup: CompletableDeferred<Unit>? = null

    /** Eagerly loads persisted entries once; safe to call concurrently with [get]/[put]/[remove]. */
    suspend fun load() = ensureLoaded()

    suspend fun get(key: String): String? {
        ensureLoaded()
        return synchronized(lock) { entries[key] }
    }

    suspend fun put(key: String, id: String) {
        val trimmed = id.trim()
        if (trimmed.isEmpty()) return
        ensureLoaded()
        val changed = synchronized(lock) {
            val previous = entries[key]
            entries[key] = trimmed
            trimLocked()
            previous != trimmed
        }
        if (changed) schedulePersist()
    }

    /** Removes [key] (only when its stored id still matches [expectedId], if given) and persists the eviction. */
    suspend fun remove(key: String, expectedId: String? = null) {
        ensureLoaded()
        val removed = synchronized(lock) {
            val current = entries[key]
            if (current != null && (expectedId == null || current == expectedId)) {
                entries.remove(key)
                true
            } else {
                false
            }
        }
        if (removed) schedulePersist()
    }

    /** Waits for any scheduled persistence write to finish. */
    suspend fun flush() {
        val writer = write ?: return
        val pending = synchronized(lock) {
            delayWakeup?.complete(Unit)
            persistJob
        }
        pending?.join()
        if (dirty) drainWrites(writer)
    }

    internal val size: Int get() = synchronized(lock) { entries.size }

    private suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            val raw = try {
                read?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val restored = MastodonAccountIdCodec.decode(raw, maxEntries)
            synchronized(lock) {
                if (entries.isEmpty()) {
                    entries.putAll(restored)
                } else {
                    val current = LinkedHashMap(entries)
                    entries.clear()
                    entries.putAll(restored)
                    entries.putAll(current)
                    trimLocked()
                }
            }
            loaded = true
        }
    }

    private fun trimLocked() {
        val cap = maxEntries.coerceAtLeast(1)
        while (entries.size > cap) entries.remove(entries.keys.first())
    }

    private fun schedulePersist() {
        val writer = write ?: return
        if (!scope.isActive) return
        synchronized(lock) {
            dirty = true
            if (persistJob?.isActive == true) return
            persistJob = scope.launch {
                try {
                    if (writeDelayMillis > 0L) {
                        val wakeup = CompletableDeferred<Unit>().also { synchronized(lock) { delayWakeup = it } }
                        withTimeoutOrNull(writeDelayMillis) { wakeup.await() }
                        synchronized(lock) { if (delayWakeup === wakeup) delayWakeup = null }
                    }
                    drainWrites(writer)
                } finally {
                    val resched = synchronized(lock) {
                        if (persistJob === coroutineContext[Job]) persistJob = null
                        dirty
                    }
                    if (resched && scope.isActive) schedulePersist()
                }
            }
        }
    }

    private suspend fun drainWrites(writer: suspend (String) -> Unit) {
        persistMutex.withLock {
            while (true) {
                val encoded = synchronized(lock) {
                    if (!dirty) {
                        null
                    } else {
                        dirty = false
                        MastodonAccountIdCodec.encode(entries)
                    }
                } ?: break
                try {
                    writer(encoded)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Disk failure keeps in-memory cache working without crashing the reader.
                }
            }
        }
    }

    companion object {
        const val MAX_ENTRIES = 512
        const val WRITE_DELAY_MILLIS = 250L
    }
}
