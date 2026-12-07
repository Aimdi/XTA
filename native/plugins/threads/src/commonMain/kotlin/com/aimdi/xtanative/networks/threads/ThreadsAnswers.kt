package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import okhttp3.HttpUrl

/** What a guest's read and a session's alike make of Meta's answers: where a redirect sends them, and whether a body is JSON. */
internal object ThreadsAnswers {
    /** How many redirects a read follows before it gives up. */
    const val MAX_REDIRECTS = 4
    private val REDIRECTS = setOf(301, 302, 303, 307, 308)

    /** Whether [response] sends the read elsewhere. */
    fun isRedirect(response: XResponse): Boolean = response.code in REDIRECTS

    /** Where [response], the answer to [at], sends the read; null when it names no place. */
    fun location(response: XResponse, at: HttpUrl): HttpUrl? = response.header("Location")?.let(at::resolve)

    /** [response]'s body as JSON; [UNREACHABLE] when it is not JSON, [manual] as the read's failures are. */
    fun json(response: XResponse, url: HttpUrl, manual: Boolean = false): J =
        ThreadsJson.decode(response.body)?.let { J(it) } ?: throw ThreadsException(UNREACHABLE, "$url: not JSON", response.code, manual = manual)
}
