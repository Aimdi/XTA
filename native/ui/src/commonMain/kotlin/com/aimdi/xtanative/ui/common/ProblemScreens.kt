package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.data.XAnswers
import com.aimdi.xtanative.data.isRateLimit
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_notice_reads_paused
import com.aimdi.xtanative.ui.generated.resources.problem_endpoint_refused_text
import com.aimdi.xtanative.ui.generated.resources.problem_endpoint_refused_title
import com.aimdi.xtanative.ui.generated.resources.problem_http_text
import com.aimdi.xtanative.ui.generated.resources.problem_no_account_text
import com.aimdi.xtanative.ui.generated.resources.problem_no_account_title
import com.aimdi.xtanative.ui.generated.resources.problem_no_working_account_text
import com.aimdi.xtanative.ui.generated.resources.problem_no_working_account_title
import com.aimdi.xtanative.ui.generated.resources.problem_offline
import com.aimdi.xtanative.ui.generated.resources.problem_offline_text
import com.aimdi.xtanative.ui.generated.resources.problem_offline_title
import com.aimdi.xtanative.ui.generated.resources.problem_oops
import com.aimdi.xtanative.ui.generated.resources.problem_other
import com.aimdi.xtanative.ui.generated.resources.problem_rate_limited
import com.aimdi.xtanative.ui.generated.resources.problem_rate_limited_text
import com.aimdi.xtanative.ui.generated.resources.problem_rate_limited_title
import com.aimdi.xtanative.ui.generated.resources.problem_refused
import com.aimdi.xtanative.ui.generated.resources.problem_request_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_request_unavailable_title
import com.aimdi.xtanative.ui.generated.resources.problem_retry_in
import com.aimdi.xtanative.ui.generated.resources.problem_service_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_service_unavailable_title
import com.aimdi.xtanative.ui.generated.resources.problem_signing
import com.aimdi.xtanative.ui.generated.resources.problem_signing_text
import com.aimdi.xtanative.ui.generated.resources.problem_signing_title
import com.aimdi.xtanative.ui.generated.resources.problem_timed_out_text
import com.aimdi.xtanative.ui.generated.resources.problem_timed_out_title
import com.aimdi.xtanative.ui.generated.resources.problem_x_forbidden
import com.aimdi.xtanative.ui.generated.resources.problem_x_guest
import com.aimdi.xtanative.ui.generated.resources.problem_x_missing
import com.aimdi.xtanative.ui.generated.resources.problem_x_private
import com.aimdi.xtanative.ui.generated.resources.problem_x_suspended
import com.aimdi.xtanative.ui.generated.resources.problem_x_user_missing
import com.aimdi.xtanative.ui.generated.resources.retry
import com.aimdi.xtanative.ui.generated.resources.settings_diagnostics
import com.aimdi.xtanative.ui.generated.resources.signin_add_account
import com.aimdi.xtanative.ui.search.DiscoverIcons
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Where a read failure's buttons lead: the sign-in that adds an X account,
 * and Diagnostics. The app's root provides them; without them, as in a
 * preview, the screens offer Retry alone.
 */
class ProblemActions(val addAccount: () -> Unit, val diagnostics: () -> Unit)

val LocalProblemActions = staticCompositionLocalOf<ProblemActions?> { null }

/** [problem] in one line, for a row under what is already shown. */
@Composable
fun problemText(problem: Problem): String = when (problem) {
    Problem.NoAccount -> stringResource(Res.string.problem_no_account_title)
    Problem.RateLimited, is Problem.RateLimitedUntil -> stringResource(Res.string.problem_rate_limited)
    is Problem.ReadsPaused -> stringResource(Res.string.home_notice_reads_paused, formatPauseUntil(problem.until, currentLocale()))
    Problem.Offline -> stringResource(Res.string.problem_offline)
    Problem.Signing -> stringResource(Res.string.problem_signing)
    is Problem.Refused -> stringResource(Res.string.problem_refused, problem.code)
    is Problem.Answer -> xAnswerText(problem.code)
    Problem.Other -> stringResource(Res.string.problem_other)
    Problem.NoWorkingAccount -> stringResource(Res.string.problem_no_working_account_title)
    Problem.EndpointRefused -> stringResource(Res.string.problem_endpoint_refused_title)
    Problem.TimedOut -> stringResource(Res.string.problem_timed_out_title)
}

/**
 * A read that brought nothing, as XTA's full-page errors say it: its mark,
 * what happened, what to do about it, and the buttons for that, Retry
 * counting down while X has said when a rate limit ends. [context] names
 * what failed ("Unable to load the community"), under a failure XTA has no
 * words of its own for, as its FullPageErrorWidget's prefix.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProblemView(problem: Problem, onRetry: () -> Unit, modifier: Modifier = Modifier, context: String? = null) {
    val look = ProblemLook.of(problem)
    val actions = LocalProblemActions.current
    val answered = (problem as? Problem.Answer)?.code
    // The empty pages' frame and words ([EmptyState]), the failure's mark in the icon's place.
    StateFrame(modifier) {
        // X's answer's own mark where it has one, else the look's: a null here had hidden every look's mark behind the warning sign.
        ProblemMark(look, answered?.let(XAnswers::emoji) ?: look.emoji)
        StateTitle(answered?.let { xAnswerText(it) } ?: stringResource(titleOf(look)))
        if (answered == null) {
            val paused = problem as? Problem.ReadsPaused
            StateBody(
                if (paused != null) stringResource(Res.string.home_notice_reads_paused, formatPauseUntil(paused.until, currentLocale()))
                else detailsOf(look),
            )
        }
        // The status X answered with, for whoever reports it: under the words, small, not the message itself.
        if (look == ProblemLook.HTTP) StateBody(stringResource(Res.string.problem_http_text, (problem as? Problem.Refused)?.code ?: 0), small = true)
        if (context != null && look == ProblemLook.OTHER) StateBody(context)
        StateActions {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (look.addAccount && actions != null) AddAccountButton(actions.addAccount)
                RetryButton(problem, onRetry, raised = look.raisedRetry)
                if (look.diagnostics && actions != null) {
                    TextButton(onClick = actions.diagnostics) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.settings_diagnostics))
                    }
                }
            }
        }
    }
}

/**
 * A read of the device's own files that failed (a store, the offline
 * library), in [ProblemView]'s frame: the warning mark, "Couldn't load
 * this", [body] saying what could not be read where there are words for it,
 * and a raised Retry. No account, network or Diagnostics advice: none of
 * them helps a file on this device.
 */
@Composable
fun DeviceProblemView(onRetry: () -> Unit, modifier: Modifier = Modifier, body: String? = null) {
    StateFrame(modifier) {
        ProblemMark(ProblemLook.OTHER)
        StateTitle(stringResource(Res.string.problem_oops))
        body?.let { StateBody(it) }
        StateActions { FilledTonalButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) } }
    }
}

/** One row in a list: a failed page under what is already shown; [context] names what failed ("Unable to load the next page of posts"). */
@Composable
fun ProblemRow(problem: Problem, onRetry: () -> Unit, modifier: Modifier = Modifier, context: String? = null) {
    Column(modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (context != null) Text(context, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Text(
            problemText(problem),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            // Said when it appears, as a page that failed to load further is not otherwise heard.
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        RetryButton(problem, onRetry, raised = false)
    }
}

/** The failure's mark, as big as an empty page's icon ([STATE_MARK]): its emoji, else the warning sign in the muted colour. The emoji keeps its size at any text size, as the mark's room does, so large text does not cut it. */
@Composable
private fun ProblemMark(look: ProblemLook, emoji: String? = look.emoji) {
    val mark = Modifier.padding(bottom = 8.dp).size(STATE_MARK.dp)
    if (emoji == null) {
        Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = mark)
    } else {
        // Its look only: the title under it says what went wrong.
        Box(mark.clearAndSetSemantics {}, contentAlignment = Alignment.Center) { Text(emoji, fontSize = PROBLEM_EMOJI.dp.unscaledSp(), textAlign = TextAlign.Center) }
    }
}

@Composable
private fun AddAccountButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(DiscoverIcons.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.signin_add_account))
    }
}

/**
 * Retry, or "Retry in m:ss", not to be pressed, while X has said when the
 * rate limit it set ends, as XTA's RateLimitRetryButton counts down.
 */
@Composable
private fun RetryButton(problem: Problem, onRetry: () -> Unit, raised: Boolean) {
    val resetsAt = RetryCountdown.resetOf(problem)
    val seconds by produceState(resetsAt?.let { RetryCountdown.secondsLeft(it, System.currentTimeMillis()) } ?: 0, resetsAt) {
        if (resetsAt == null) return@produceState
        while (true) {
            value = RetryCountdown.secondsLeft(resetsAt, System.currentTimeMillis())
            if (value == 0) break
            delay(1_000 - System.currentTimeMillis() % 1_000)
        }
    }
    val label = if (seconds > 0) stringResource(Res.string.problem_retry_in, RetryCountdown.format(seconds)) else stringResource(Res.string.retry)
    when {
        // The way on from a whole screen's failure stands out, as XTA's raised button did.
        raised -> FilledTonalButton(onClick = onRetry) { Text(label) }
        problem.isRateLimit -> TextButton(onClick = onRetry, enabled = seconds == 0) {
            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label)
        }
        else -> TextButton(onClick = onRetry) { Text(label) }
    }
}

@Composable
private fun xAnswerText(code: Int): String = when (code) {
    22 -> stringResource(Res.string.problem_x_private)
    34 -> stringResource(Res.string.problem_x_missing)
    50 -> stringResource(Res.string.problem_x_user_missing)
    63 -> stringResource(Res.string.problem_x_suspended)
    200 -> stringResource(Res.string.problem_x_forbidden)
    239 -> stringResource(Res.string.problem_x_guest)
    else -> stringResource(Res.string.problem_other)
}

private fun titleOf(look: ProblemLook): StringResource = when (look) {
    ProblemLook.NO_ACCOUNT -> Res.string.problem_no_account_title
    ProblemLook.RATE_LIMITED, ProblemLook.READS_PAUSED -> Res.string.problem_rate_limited_title
    ProblemLook.NO_WORKING_ACCOUNT -> Res.string.problem_no_working_account_title
    ProblemLook.ENDPOINT_REFUSED -> Res.string.problem_endpoint_refused_title
    ProblemLook.SIGNING -> Res.string.problem_signing_title
    ProblemLook.OFFLINE -> Res.string.problem_offline_title
    ProblemLook.TIMED_OUT -> Res.string.problem_timed_out_title
    ProblemLook.SERVICE_UNAVAILABLE -> Res.string.problem_service_unavailable_title
    // A status the app has no words of its own for: X turned the request away, said calmly (its number follows, small).
    ProblemLook.REQUEST_UNAVAILABLE, ProblemLook.HTTP -> Res.string.problem_request_unavailable_title
    ProblemLook.OTHER -> Res.string.problem_oops
}

@Composable
private fun detailsOf(look: ProblemLook): String = when (look) {
    ProblemLook.NO_ACCOUNT -> stringResource(Res.string.problem_no_account_text)
    ProblemLook.RATE_LIMITED, ProblemLook.READS_PAUSED -> stringResource(Res.string.problem_rate_limited_text)
    ProblemLook.NO_WORKING_ACCOUNT -> stringResource(Res.string.problem_no_working_account_text)
    ProblemLook.ENDPOINT_REFUSED -> stringResource(Res.string.problem_endpoint_refused_text)
    ProblemLook.SIGNING -> stringResource(Res.string.problem_signing_text)
    ProblemLook.OFFLINE -> stringResource(Res.string.problem_offline_text)
    ProblemLook.TIMED_OUT -> stringResource(Res.string.problem_timed_out_text)
    ProblemLook.SERVICE_UNAVAILABLE -> stringResource(Res.string.problem_service_unavailable_text)
    ProblemLook.REQUEST_UNAVAILABLE, ProblemLook.HTTP -> stringResource(Res.string.problem_request_unavailable_text)
    ProblemLook.OTHER -> stringResource(Res.string.problem_other)
}

private fun formatPauseUntil(epochMillis: Long, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMillis))

/** How big a failure's emoji is drawn in its [STATE_MARK] room, in dp. */
private const val PROBLEM_EMOJI = 36
