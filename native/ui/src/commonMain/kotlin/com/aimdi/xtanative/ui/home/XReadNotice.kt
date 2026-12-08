package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.close
import com.aimdi.xtanative.ui.generated.resources.home_notice_locked
import com.aimdi.xtanative.ui.generated.resources.home_notice_reads_paused
import com.aimdi.xtanative.ui.generated.resources.home_notice_signed_out
import com.aimdi.xtanative.ui.generated.resources.settings_account
import com.aimdi.xtanative.ui.settings.shortDateTime
import java.time.Instant
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/** What Home tells the reader about X's side of the reads, the most pressing first. */
sealed interface XReadNotice {
    /** Every X read is paused until [until] (epoch milliseconds): X called two accounts automated. */
    data class Paused(val until: Long) : XReadNotice

    /** These accounts' sign-ins look broken: their reads were refused again and again. */
    data class SignedOut(val names: List<String>, val accountIds: List<String> = emptyList()) : XReadNotice

    /** X temporarily locked these accounts (code 326): they are resting rather than signed out. */
    data class Locked(val names: List<String>, val accountIds: List<String> = emptyList()) : XReadNotice

    companion object {
        /**
         * The notice for now, or none: [health] is each account's, by id.
         * Dismissed pauses ([dismissedPausedUntil]) and accounts whose current
         * signed-out or locked notice was already closed stay hidden until a
         * new incident happens.
         */
        fun of(
            accounts: List<XAccount>,
            health: (String) -> XAccountHealth,
            pausedUntil: Long?,
            now: Long,
            dismissedPausedUntil: Long? = null,
        ): XReadNotice? {
            if (pausedUntil != null && pausedUntil > now && (dismissedPausedUntil == null || pausedUntil > dismissedPausedUntil)) {
                return Paused(pausedUntil)
            }
            val signedOut = accounts.filter {
                val state = health(it.id)
                !state.signedOutNoticeDismissed &&
                    (state.flagged(now) || (state.notFoundAt != null && state.consecutiveNotFound >= XAccountPolicy.NOT_FOUND_THRESHOLD))
            }
            if (signedOut.isNotEmpty()) {
                return SignedOut(signedOut.map { "@" + (it.screenName ?: "?") }, signedOut.map { it.id })
            }
            val locked = accounts.filter {
                val state = health(it.id)
                !state.lockedNoticeDismissed &&
                    (state.locked(now) || (state.lockedAt != null && state.consecutiveNotFound < XAccountPolicy.NOT_FOUND_THRESHOLD))
            }
            return if (locked.isEmpty()) null else Locked(locked.map { "@" + (it.screenName ?: "?") }, locked.map { it.id })
        }

        /** Persists dismissal of [notice] so it does not reappear on navigation, restarts, or repeated probes. */
        fun dismiss(notice: XReadNotice, health: XAccountHealthStore, onDismissPause: (Long) -> Unit) {
            when (notice) {
                is Paused -> onDismissPause(notice.until)
                is SignedOut -> notice.accountIds.forEach { id ->
                    health.update(id) { it.withSignedOutNoticeDismissed() }
                }
                is Locked -> notice.accountIds.forEach { id ->
                    health.update(id) { it.withLockedNoticeDismissed() }
                }
            }
        }

        /** Whether [page] of Home's bar reads X, so that the notice stands over it: not a plugin's page, nor the saved posts. */
        fun shownOver(page: BarPage): Boolean = page !is BarPage.Network && page != BarPage.Saved

        /** When [notice] changes on its own, with nothing read: a pause ends. */
        fun endsAt(notice: XReadNotice?): Long? = (notice as? Paused)?.until
    }
}

/**
 * What Home's X pages are told now ([XReadNotice.of]), read again as the
 * accounts' health changes and once a pause ends; null while there is nothing.
 */
@Composable
internal fun rememberXReadNotice(): XReadNotice? {
    val graph = LocalGraph.current
    val session by graph.sessions.state.collectAsStateWithLifecycle()
    val paused by graph.client.readsPausedUntil.collectAsStateWithLifecycle()
    val dismissedPaused by graph.dismissedReadPauseUntil.collectAsStateWithLifecycle()
    val changes by graph.client.accountHealthChanges.collectAsStateWithLifecycle()
    var tick by remember { mutableLongStateOf(0L) }
    val notice = remember(session, paused, dismissedPaused, changes, tick) {
        XReadNotice.of(session?.accounts.orEmpty(), graph.accountHealth::read, paused, System.currentTimeMillis(), dismissedPaused)
    }
    LaunchedEffect(notice, paused, dismissedPaused, changes) {
        val ends = XReadNotice.endsAt(notice) ?: return@LaunchedEffect
        delay((ends - System.currentTimeMillis()).coerceAtLeast(0) + 1_000)
        tick = System.currentTimeMillis()
    }
    return notice
}

/**
 * A thin row over Home's X pages while X pauses the reads or an account looks
 * signed out: what happened, Accounts for the latter, and Close, which
 * remembers the dismissal across navigation, restarts and repeated probes
 * until the account recovers or another incident happens. On a phone it
 * stands under the status bar, whose room it takes over from the page below
 * while it shows ([belowXReadNotice]), as the offline bar does.
 */
@Composable
internal fun XReadNoticeBar(notice: XReadNotice, onAccounts: (() -> Unit)?) {
    val graph = LocalGraph.current
    val text = when (notice) {
        is XReadNotice.Paused -> stringResource(Res.string.home_notice_reads_paused, shortDateTime(Instant.ofEpochMilli(notice.until), currentLocale()))
        is XReadNotice.SignedOut -> stringResource(Res.string.home_notice_signed_out, notice.names.joinToString(", "))
        is XReadNotice.Locked -> stringResource(Res.string.home_notice_locked, notice.names.joinToString(", "))
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.statusBarsPadding().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp))
            if ((notice is XReadNotice.SignedOut || notice is XReadNotice.Locked) && onAccounts != null) TextButton(onClick = onAccounts) { Text(stringResource(Res.string.settings_account)) }
            IconTip(stringResource(Res.string.close)) {
                IconButton(onClick = {
                    if (notice is XReadNotice.Paused) {
                        graph.dismissReadPause(notice.until)
                    } else {
                        graph.keep { XReadNotice.dismiss(notice, graph.accountHealth, graph::dismissReadPause) }
                    }
                }) { Icon(Icons.Filled.Close, stringResource(Res.string.close), modifier = Modifier.size(18.dp)) }
            }
        }
    }
}

/**
 * The page under [XReadNoticeBar]: while the bar shows ([shown]) it has taken
 * the status bar's room, so the page's own top bar does not leave it again.
 */
@Composable
internal fun Modifier.belowXReadNotice(shown: Boolean): Modifier =
    if (shown) consumeWindowInsets(WindowInsets.statusBars) else this
