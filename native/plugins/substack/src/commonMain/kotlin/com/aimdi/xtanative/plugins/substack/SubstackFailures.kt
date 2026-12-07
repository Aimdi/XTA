package com.aimdi.xtanative.plugins.substack

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.substack.Substack
import com.aimdi.xtanative.networks.substack.SubstackHosts
import com.aimdi.xtanative.ui.plugins.problemOf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Substack's Cloudflare answers some networks with its "Just a moment..."
 * check (403) on every route: nothing is wrong with the publication, and a
 * browser, which can pass the check, reads it. Such a failure says so and
 * offers the page in the browser.
 */
internal object SubstackFailures {
    fun turnedAway(error: Throwable?): Boolean =
        error is NetworkRequestException && error.network == Substack.NETWORK && error.code == 403

    /**
     * [error] as the shared problem words take it: a rate limit that says when
     * it ends is [Problem.RateLimitedUntil], so they say when to try again
     * ("Try again in 4 minutes"); anything else as [problemOf] has it.
     */
    fun problem(error: Throwable): Problem =
        (error as? NetworkFailure)?.takeIf { it.code == 429 }?.retryAt?.let { Problem.RateLimitedUntil(it.toEpochMilli()) } ?: problemOf(error)

    /** The page a typed link, handle or name opens in the browser: the link itself, else its publication; null for neither. */
    fun pageOf(input: String): String? {
        val text = input.trim()
        return text.toHttpUrlOrNull()?.toString() ?: SubstackHosts.base(text)?.toString()
    }
}
