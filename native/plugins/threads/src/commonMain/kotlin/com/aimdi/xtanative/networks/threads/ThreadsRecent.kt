package com.aimdi.xtanative.networks.threads

/**
 * What was read lately, by key, so the same read asks Meta nothing: an
 * answer serves for [ttlMillis] after it was kept, and only the [kept] kept
 * last are held, so a long session never grows it without end.
 */
internal class ThreadsRecent<V>(private val kept: Int, private val ttlMillis: Long, private val clock: () -> Long) {
    private val entries = LinkedHashMap<String, Pair<Long, V>>()

    /** [key]'s answer kept in the last [ttlMillis]; null when there is none that fresh. */
    operator fun get(key: String): V? = synchronized(entries) { entries[key]?.takeIf { (at, _) -> clock() - at < ttlMillis }?.second }

    /** Keeps [value] as [key]'s answer, the newest, letting the oldest go past [kept]. */
    operator fun set(key: String, value: V) {
        synchronized(entries) {
            entries.remove(key)
            entries[key] = clock() to value
            while (entries.size > kept) entries.remove(entries.keys.first())
        }
    }

    /** Forgets every answer kept. */
    fun clear() = synchronized(entries) { entries.clear() }
}
