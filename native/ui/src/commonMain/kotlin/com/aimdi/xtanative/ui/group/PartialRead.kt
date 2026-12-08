package com.aimdi.xtanative.ui.group

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.common.ReadFailureKind
import com.aimdi.xtanative.ui.common.ReadRetries
import com.aimdi.xtanative.ui.common.ReadRetry

/**
 * What a feed says of X's sources that failed while the others answered:
 * why they did ([problem]; null when no load of this visit told), and
 * whether the reader has had the word of it ([dismissed]: closed, or
 * scrolled away from), so it does not stay over the posts.
 */
data class PartialRead(val problem: Problem? = null, val dismissed: Boolean = false) {
    /** Closed by the reader. */
    fun closed(): PartialRead = copy(dismissed = true)

    /**
     * The reader scrolls down from the top. A word that was [offered] there
     * has been seen and goes, as a snackbar does; one that came while they
     * were down the list waits for their return.
     */
    fun afterLeavingTop(offered: Boolean): PartialRead = if (offered) closed() else this

    /** After a later page that ended with [failures]: a new failure is a new word, a page without one changes nothing. */
    fun afterMore(failures: List<Throwable>): PartialRead = Problem.of(failures)?.let(::PartialRead) ?: this

    companion object {
        /** After a first page or a retry that ended with [failures]: said afresh, or nothing left to say. */
        fun after(failures: List<Throwable>): PartialRead = PartialRead(Problem.of(failures))
    }
}

/** What the word of a partial read offers beside Close. */
enum class PartialAction {
    /** Reading the failed sources again may bring them. */
    RETRY,

    /** X no longer takes the sign-in: only signing in again helps, so that is offered in Retry's place. */
    SIGN_IN,

    /** X refused the request itself: a retry would be refused again, so why is explained instead. */
    EXPLAIN,
    ;

    companion object {
        /** For [problem], null when it is not known; [canSignIn] where the screen can lead to the sign-in. */
        fun of(problem: Problem?, canSignIn: Boolean = true): PartialAction = when {
            problem == null -> RETRY
            ReadRetries.of(problem) != ReadRetry.MANUAL -> RETRY
            ReadFailureKind.of(problem) == ReadFailureKind.SESSION && canSignIn -> SIGN_IN
            else -> EXPLAIN
        }
    }
}
