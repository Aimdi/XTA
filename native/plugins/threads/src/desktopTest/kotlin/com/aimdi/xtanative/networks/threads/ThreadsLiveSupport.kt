package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.live.served

/**
 * [read]'s answer, or the live test inconclusive (skipped, saying why) when
 * Threads did not serve it: it throttled the guest (a 429, or Meta's own
 * "Please wait a few minutes", both [ThreadsFailure.THROTTLED]), was down, or
 * never answered (as "no answer in 12 s" did on 4 December 2026). None says
 * whether the plugin still reads Threads, so it is no failure. Any other
 * failure still fails the test.
 */
internal suspend fun <T> servedByThreads(what: String, read: suspend () -> T): T = served("Threads", what, ::throttled, read)

/** Meta's throttle, which the reading layer marks [ThreadsFailure.THROTTLED] whatever the status it came with. */
private fun throttled(failure: Throwable): String? =
    (failure as? ThreadsException)?.takeIf { it.failure == ThreadsFailure.THROTTLED }?.let { "throttled the guest (${it.code})" }
