package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NOT_CONFIGURED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED

/**
 * The lists of the API behind Threads, as the session reads them
 * ([ThreadsSessionRequests]): the cookies on threads.com when the reader
 * gave them, else the Bearer on the app API. A list's path is found among
 * its likely ones and asked first from then on ([api]); a page read in the
 * last [pageTtlMillis] is that page again, asked of no one ([remembered]).
 */
internal class ThreadsSessionApi(private val requests: ThreadsSessionRequests, pageTtlMillis: Long, clock: () -> Long) {
    /** The pages of session lists read lately, by what was asked. */
    private val pages = ThreadsRecent<J>(PAGES_KEPT, pageTtlMillis, clock)

    /** The pages of session lists on their way. */
    private val reads = SingleFlight<J>()

    /** Which of a session list's paths answered last ([api]), by the list's kind. */
    private val answeringPaths = HashMap<String, Int>()

    /**
     * A session read of the API behind Threads at the first of [paths] that
     * answers. A path Meta answers 404 gives way to the next ([NO_SUCH_FEED]
     * once none is left); the one that answered is used first for [kind]
     * from then on, so a list whose path is known asks once. [language],
     * when given, is the Accept-Language Meta answers in. An answer [accepts]
     * refuses is taken for a missing path: it is not what [kind] asked for.
     * The answer is kept and shared while on its way ([remembered]); [fresh]
     * reads it again. [paging] is a page after a list's first, paced slower.
     */
    suspend fun api(
        kind: String,
        paths: List<String>,
        params: List<Pair<String, String>>,
        language: String? = null,
        accepts: (J) -> Boolean = { true },
        paging: Boolean = false,
        fresh: Boolean = false,
    ): J {
        val current = requireSession(kind)
        val key = listOf(kind, paths.firstOrNull().orEmpty(), params.toString(), language.orEmpty(), if (current.hasCookies) "web" else "app").joinToString("|")
        return remembered(key, fresh) { askPaths(kind, paths, params, language, accepts, paging) }
    }

    /**
     * A session answer by [key]: the one read in the last page lifetime
     * unless [fresh], else the one already on its way, else [read]'s, kept.
     * A failure is never kept.
     */
    suspend fun remembered(key: String, fresh: Boolean, read: suspend () -> J): J {
        if (!fresh) pages[key]?.let { return it }
        return reads.run(key) { read().also { pages[key] = it } }
    }

    /** A new session: what the old one read is no answer for it, and its paths are found again. */
    fun forget() {
        pages.clear()
        synchronized(answeringPaths) { answeringPaths.clear() }
    }

    /** The first of [paths] that answers, asked as [api] says. */
    private suspend fun askPaths(
        kind: String,
        paths: List<String>,
        params: List<Pair<String, String>>,
        language: String?,
        accepts: (J) -> Boolean,
        paging: Boolean,
    ): J {
        val current = requireSession(kind)
        val known = synchronized(answeringPaths) { answeringPaths[kind] }
        var missing: ThreadsException? = null
        for (index in paths.indices.sortedBy { if (it == known) -1 else it }) {
            val path = paths[index]
            try {
                val body = ask(current, path, params, language, paging)
                if (!accepts(body)) throw ThreadsException(NO_SUCH_FEED, "$path: not $kind", manual = true)
                synchronized(answeringPaths) { answeringPaths[kind] = index }
                return body
            } catch (e: ThreadsException) {
                if (e.failure != NO_SUCH_FEED) throw e
                missing = e
            }
        }
        throw missing ?: ThreadsException(NO_SUCH_FEED, "no path for $kind", manual = true)
    }

    /** [path] asked of the session: on threads.com with the cookies when there are any, else on the app API with the Bearer. */
    private suspend fun ask(current: ThreadsSession, path: String, params: List<Pair<String, String>>, language: String?, paging: Boolean): J {
        val inLanguage = { headers: Map<String, String> -> if (language == null) headers else headers + ("Accept-Language" to language) }
        return when {
            current.hasCookies -> requests.read(ThreadsLinks.web(path, params), inLanguage(requests.cookieHeaders(current)), paging)
            else -> {
                val token = checkNotNull(current.bearerToken)
                requests.read(ThreadsLinks.address(ThreadsLinks.INSTAGRAM, path, params), inLanguage(requests.bearerHeaders(token, requests.deviceId())), paging)
            }
        }
    }

    /** The session, which has cookies or a Bearer; [NOT_CONFIGURED] for [kind] when it has neither. */
    private fun requireSession(kind: String): ThreadsSession = requests.current.also { current ->
        if (!current.hasCookies && current.bearerToken == null) throw ThreadsException(NOT_CONFIGURED, "no session for $kind")
    }

    private companion object {
        /** How many pages of session lists are kept: a few lists' worth, each page a screen of people or posts. */
        const val PAGES_KEPT = 60
    }
}
