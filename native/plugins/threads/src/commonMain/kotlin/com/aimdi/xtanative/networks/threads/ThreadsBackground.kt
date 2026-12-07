package com.aimdi.xtanative.networks.threads

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Marks reads nobody is looking at yet (Home's followed accounts and their
 * extras): each waits while a read the reader is waiting on wants its turn,
 * so what was just opened is not queued behind Home.
 */
object ThreadsBackground : CoroutineContext.Element {
    override val key: CoroutineContext.Key<*> get() = Key

    /** How a coroutine is asked whether it reads in the background. */
    object Key : CoroutineContext.Key<ThreadsBackground>
}

/** Whether the calling read runs in [ThreadsBackground]. */
internal suspend fun inBackground(): Boolean = coroutineContext[ThreadsBackground.Key] != null
