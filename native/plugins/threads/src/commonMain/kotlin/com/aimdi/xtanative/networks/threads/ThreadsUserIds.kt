package com.aimdi.xtanative.networks.threads

/**
 * The numeric ids behind the handles read, kept in [memory] (under [lock],
 * as everything kept there is): finding one costs a read, and repeating it
 * on every refresh both doubles a read and looks exactly like a script.
 * Only the [ThreadsDirectClient.USER_IDS_KEPT] learnt last are kept, so a
 * reader's searches never grow the settings without end.
 */
internal class ThreadsUserIds(private val memory: ThreadsMemory, private val lock: Any) {
    /** The id kept for [key], a lowercase handle; null when none is. */
    fun known(key: String): String? = memory.kept.userIds[key]?.ifEmpty { null }

    /** Keeps [id] as [handle]'s, the newest learnt. */
    fun remember(handle: String, id: String) {
        val key = handle.lowercase()
        if (key.isEmpty() || id.isEmpty() || memory.kept.userIds[key] == id) return
        synchronized(lock) {
            val kept = memory.kept
            val ids = (kept.userIds - key + (key to id)).entries.toList().takeLast(ThreadsDirectClient.USER_IDS_KEPT).associate { (k, v) -> k to v }
            memory.kept = kept.copy(userIds = ids)
        }
    }
}
