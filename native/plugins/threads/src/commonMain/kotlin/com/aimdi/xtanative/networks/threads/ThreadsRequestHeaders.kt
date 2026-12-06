package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNAUTHORIZED

/**
 * The headers Meta is sent, as the browser or the app each kind of read
 * stands for sends them: a logged-out browser for a guest, the signed-in
 * browser for the cookies, the Threads app for the Bearer.
 */
internal object ThreadsRequestHeaders {
    /** The content type of a form threads.com's clients post. */
    const val FORM = "application/x-www-form-urlencoded"
    const val ACCEPT_LANGUAGE = "en-US,en;q=0.9"
    private const val PAGE = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

    /** A public page, as a logged-out browser asks it. */
    fun guestPage(userAgent: String): Map<String, String> = mapOf(
        "User-Agent" to userAgent,
        "Accept" to PAGE,
        "Accept-Language" to ACCEPT_LANGUAGE,
    )

    /** The guest GraphQL query named [name], as a logged-out page at [referer] asks it with its [lsd] token. */
    fun guestQuery(values: ThreadsRepairs, lsd: String, name: String, referer: String): Map<String, String> = mapOf(
        "User-Agent" to values.webUserAgent,
        "Content-Type" to FORM,
        "Accept" to "*/*",
        "Accept-Language" to ACCEPT_LANGUAGE,
        "X-IG-App-ID" to values.appId,
        "X-ASBD-ID" to values.asbdId,
        "X-FB-LSD" to lsd,
        "X-FB-Friendly-Name" to name,
        "Origin" to ThreadsLinks.WEB,
        "Referer" to "${ThreadsLinks.WEB}$referer",
    )

    /** A page of threads.com as the signed-in reader's browser asks it: the [cookies], no API header. */
    fun sessionPage(values: ThreadsSessionHeaders, cookies: Map<String, String>): Map<String, String> = mapOf(
        "User-Agent" to values.webUserAgent,
        "Accept" to PAGE,
        "Accept-Language" to ACCEPT_LANGUAGE,
        "Cookie" to cookieLine(cookies),
    )

    /** The cookie API on threads.com, as the signed-in browser asks it; [UNAUTHORIZED] once the [cookies] lost their CSRF token. */
    fun cookieApi(values: ThreadsSessionHeaders, cookies: Map<String, String>): Map<String, String> = mapOf(
        "User-Agent" to values.webUserAgent,
        "Accept" to "application/json, text/plain, */*",
        "Accept-Language" to ACCEPT_LANGUAGE,
        "X-IG-App-ID" to values.appId,
        "X-CSRFToken" to (cookies["csrftoken"] ?: throw ThreadsException(UNAUTHORIZED, "session cleared")),
        "X-ASBD-ID" to values.asbdId,
        "X-IG-WWW-Claim" to "0",
        "Referer" to "${ThreadsLinks.WEB}/",
        "Cookie" to cookieLine(cookies),
    )

    /** The app API, as the Threads app on [device] asks it with the Bearer [token]. */
    fun bearer(values: ThreadsSessionHeaders, token: String, device: String): Map<String, String> = mapOf(
        "User-Agent" to values.appUserAgent,
        "Authorization" to "Bearer $token",
        "Accept" to "*/*",
        "Accept-Language" to ACCEPT_LANGUAGE,
        "X-IG-App-ID" to values.appId,
        "X-IG-Capabilities" to "3brTvx0=",
        "X-IG-Connection-Type" to "WIFI",
        "X-IG-Device-ID" to device,
    )

    /** The cookies a signed-in request carries, in the order a browser sends them. */
    private fun cookieLine(cookies: Map<String, String>): String =
        ThreadsSession.REQUIRED_COOKIES.joinToString("; ") { "$it=${cookies[it]}" }
}
