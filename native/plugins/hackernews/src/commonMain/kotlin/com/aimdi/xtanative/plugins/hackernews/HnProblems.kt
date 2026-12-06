package com.aimdi.xtanative.plugins.hackernews

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.ui.plugins.problemOf

/**
 * Why a read of Hacker News brought nothing, as the shared problem view says
 * it: a rate limit that says when it ends ([NetworkFailure.retryAt], which the
 * client sets from `Retry-After` or its own pause) is [Problem.RateLimitedUntil],
 * so the view says when to try again ("Try again in 4 minutes"); anything
 * else as [problemOf] has it.
 */
internal object HnProblems {
    fun of(error: Throwable): Problem =
        (error as? NetworkFailure)?.takeIf { it.code == 429 }?.retryAt?.let { Problem.RateLimitedUntil(it.toEpochMilli()) } ?: problemOf(error)
}
