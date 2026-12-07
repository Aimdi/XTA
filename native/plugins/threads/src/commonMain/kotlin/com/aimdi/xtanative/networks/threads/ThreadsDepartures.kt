package com.aimdi.xtanative.networks.threads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * When a request to Meta may leave. Requests leave one at a time, the gap
 * of [pacing] apart, and a read the reader is waiting on goes ahead of a
 * [ThreadsBackground] one. A session read first waits in the session lane,
 * one at a time from waiting out its spacing until Meta answered it, as the
 * [guard] allows; a guest read waits out the [guestRest] Meta's last limit set.
 */
internal class ThreadsDepartures(
    private val pacing: ThreadsPacing,
    private val clock: () -> Long,
    private val guard: ThreadsAccountGuard,
    private val guestRest: ThreadsGuestRest,
) {
    private val departures = Mutex()

    /** The line session reads take, one at a time from waiting out their spacing until Meta answered. */
    private val sessionLane = Mutex()

    /** How many reads the reader is waiting on (not [ThreadsBackground]) are waiting for their turn to leave. */
    private val waitingInFront = MutableStateFlow(0)

    /** The line [ThreadsBackground] reads take, one at a time, before they queue for a departure. */
    private val backgroundLane = Mutex()
    private var lastDeparture: Long? = null

    /**
     * [request] sent in the session lane, which it holds until it is
     * answered: refused when the [guard] says no; else spaced from the last
     * session read as a person reads ([ThreadsPacing.sessionSpacing]), then
     * paced with every request, counted, and sent.
     */
    suspend fun <T> inSessionLane(paging: Boolean, request: suspend () -> T): T = sessionLane.withLock {
        guard.refusal()?.let { throw it }
        guard.lastSent()?.let { last -> pause(pacing.sessionSpacing(guard.streak(), paging) - (clock() - last)) }
        inTurn(asGuest = false)
        request()
    }

    /**
     * Waits for this request's turn to leave, a read run in [ThreadsBackground]
     * (Home's followed accounts) first letting every read the reader is
     * waiting on (a profile, a post, a search) go ahead of it.
     */
    suspend fun inTurn(asGuest: Boolean) {
        if (inBackground()) {
            // One background read at a time queues for a departure, so a read the reader waits on is behind one of them at most.
            return backgroundLane.withLock {
                waitingInFront.first { it == 0 }
                depart(asGuest)
            }
        }
        waitingInFront.update { it + 1 }
        try {
            depart(asGuest)
        } finally {
            waitingInFront.update { it - 1 }
        }
    }

    /**
     * Waits for this request's turn to leave. Departures are serialised and
     * spaced, but the turn is released as the request leaves, not when it is
     * answered: one slow answer must not hold every request behind it.
     */
    private suspend fun depart(asGuest: Boolean) = departures.withLock {
        refusal(asGuest)?.let { throw it }
        lastDeparture?.let { last -> pause(pacing.gap(asGuest) - (clock() - last)) }
        // A warning that came in while this one waited its turn holds it too.
        refusal(asGuest)?.let { throw it }
        lastDeparture = clock()
        if (!asGuest) guard.departed()
    }

    /** Why a request may not leave now: the session guard's word for a session read, a guest rest for a guest one. */
    private fun refusal(asGuest: Boolean): ThreadsException? = if (asGuest) guestRest.refusal() else guard.refusal()

    private suspend fun pause(millis: Long) {
        if (millis > 0) pacing.sleep(millis)
    }
}
