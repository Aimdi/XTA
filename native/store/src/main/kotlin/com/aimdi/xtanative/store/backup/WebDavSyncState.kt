package com.aimdi.xtanative.store.backup

import com.aimdi.xtanative.store.StoreDir
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** High-level outcome of a WebDAV / Nextcloud sync operation. */
enum class WebDavSyncAction { UPLOADED, DOWNLOADED, MERGED, UP_TO_DATE, FAILED }

/** One entry in the device-local recent sync activity log. */
data class WebDavSyncLogEntry(
    val at: String,
    val action: WebDavSyncAction,
    val error: WebDavOutcome? = null,
    val detail: String? = null,
    val bytes: Long? = null,
)

/** Device-local WebDAV sync settings and last run telemetry, never included in exported backups. */
data class WebDavSyncState(
    val autoSync: Boolean = false,
    val lastSyncedHash: String? = null,
    val lastSyncConfigKey: String? = null,
    val lastAttemptAt: String? = null,
    val lastSuccessAt: String? = null,
    val lastAction: WebDavSyncAction? = null,
    val lastError: WebDavOutcome? = null,
    val lastDetail: String? = null,
    val lastBytes: Long? = null,
    val lastSubscriptions: Int? = null,
    val lastGroups: Int? = null,
    val lastSavedPosts: Int? = null,
    val history: List<WebDavSyncLogEntry> = emptyList(),
) {
    fun withHistoryEntry(entry: WebDavSyncLogEntry): WebDavSyncState =
        copy(history = (listOf(entry) + history).take(MAX_HISTORY))

    companion object {
        const val MAX_HISTORY = 6
    }
}

/**
 * Persistent device-local store for [WebDavSyncState], kept beside WebDAV
 * baselines. A file that cannot be understood reads as no sync yet; one that
 * cannot be opened leaves the state in memory and is not written over, and
 * the next call reads it again.
 */
class WebDavSyncStateStore(dir: StoreDir) {
    private val file = dir.file("sync/webdav-state.json")
    private val mutex = Mutex()
    private val current = MutableStateFlow(WebDavSyncState())
    private var loaded = false

    val state: StateFlow<WebDavSyncState> = current.asStateFlow()

    suspend fun load(): WebDavSyncState = mutex.withLock { ensureLoaded() }

    suspend fun update(transform: (WebDavSyncState) -> WebDavSyncState): WebDavSyncState = mutex.withLock {
        val before = ensureLoaded()
        val after = transform(before)
        if (after != before) {
            current.value = after
            if (loaded) runCatching { file.write(encode(after)) }
        }
        after
    }

    private suspend fun ensureLoaded(): WebDavSyncState {
        if (loaded) return current.value
        val text = try {
            file.read()
        } catch (_: IOException) {
            return current.value
        }
        val decoded = text?.let(::decode) ?: WebDavSyncState()
        current.value = decoded
        loaded = true
        return decoded
    }

    companion object {
        internal fun encode(state: WebDavSyncState): String = buildJsonObject {
            put("autoSync", state.autoSync)
            state.lastSyncedHash?.let { put("lastSyncedHash", it) }
            state.lastSyncConfigKey?.let { put("lastSyncConfigKey", it) }
            state.lastAttemptAt?.let { put("lastAttemptAt", it) }
            state.lastSuccessAt?.let { put("lastSuccessAt", it) }
            state.lastAction?.let { put("lastAction", it.name) }
            state.lastError?.let { put("lastError", it.name) }
            state.lastDetail?.let { put("lastDetail", it) }
            state.lastBytes?.let { put("lastBytes", it) }
            state.lastSubscriptions?.let { put("lastSubscriptions", it) }
            state.lastGroups?.let { put("lastGroups", it) }
            state.lastSavedPosts?.let { put("lastSavedPosts", it) }
            if (state.history.isNotEmpty()) {
                put(
                    "history",
                    JsonArray(
                        state.history.take(WebDavSyncState.MAX_HISTORY).map { entry ->
                            buildJsonObject {
                                put("at", entry.at)
                                put("action", entry.action.name)
                                entry.error?.let { put("error", it.name) }
                                entry.detail?.let { put("detail", it) }
                                entry.bytes?.let { put("bytes", it) }
                            }
                        },
                    ),
                )
            }
        }.toString()

        internal fun decode(text: String): WebDavSyncState? {
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            fun str(obj: JsonObject, key: String): String? =
                (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }
            fun numLong(obj: JsonObject, key: String): Long? = (obj[key] as? JsonPrimitive)?.longOrNull
            fun numInt(obj: JsonObject, key: String): Int? = (obj[key] as? JsonPrimitive)?.intOrNull

            val history = (root["history"] as? JsonArray).orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val at = str(obj, "at") ?: return@mapNotNull null
                val action = str(obj, "action")?.let { n -> WebDavSyncAction.entries.firstOrNull { it.name == n } } ?: return@mapNotNull null
                WebDavSyncLogEntry(
                    at = at,
                    action = action,
                    error = str(obj, "error")?.let { n -> WebDavOutcome.entries.firstOrNull { it.name == n } },
                    detail = str(obj, "detail"),
                    bytes = numLong(obj, "bytes"),
                )
            }.take(WebDavSyncState.MAX_HISTORY)

            return WebDavSyncState(
                autoSync = (root["autoSync"] as? JsonPrimitive)?.booleanOrNull == true,
                lastSyncedHash = str(root, "lastSyncedHash"),
                lastSyncConfigKey = str(root, "lastSyncConfigKey"),
                lastAttemptAt = str(root, "lastAttemptAt"),
                lastSuccessAt = str(root, "lastSuccessAt"),
                lastAction = str(root, "lastAction")?.let { name -> WebDavSyncAction.entries.firstOrNull { it.name == name } },
                lastError = str(root, "lastError")?.let { name -> WebDavOutcome.entries.firstOrNull { it.name == name } },
                lastDetail = str(root, "lastDetail"),
                lastBytes = numLong(root, "lastBytes"),
                lastSubscriptions = numInt(root, "lastSubscriptions"),
                lastGroups = numInt(root, "lastGroups"),
                lastSavedPosts = numInt(root, "lastSavedPosts"),
                history = history,
            )
        }
    }
}
