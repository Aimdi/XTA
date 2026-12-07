package com.aimdi.xtanative.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.services.ai.AiProvider
import com.aimdi.xtanative.store.settings.AccountPrefs
import com.aimdi.xtanative.store.settings.AiPrefs
import com.aimdi.xtanative.store.settings.HomePrefs
import com.aimdi.xtanative.store.settings.NetworkPrefs
import com.aimdi.xtanative.ui.common.ConfirmDialog
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.SearchField
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.common.labelAtStart
import com.aimdi.xtanative.ui.generated.resources.*
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.discover_clear
import com.aimdi.xtanative.ui.generated.resources.groups_undo
import com.aimdi.xtanative.ui.generated.resources.pattern_label_count
import com.aimdi.xtanative.ui.generated.resources.settings_saved
import com.aimdi.xtanative.ui.home.AccountMark
import com.aimdi.xtanative.ui.home.RowSteps
import com.aimdi.xtanative.ui.home.dragSlot
import com.aimdi.xtanative.ui.home.rememberRowKeyMoves
import com.aimdi.xtanative.ui.home.rememberSlotDrag
import com.aimdi.xtanative.ui.home.rowMovedByKeys
import com.aimdi.xtanative.ui.home.slotDragHandle
import com.aimdi.xtanative.ui.home.slotViewport
import com.aimdi.xtanative.ui.saved.KeepNotices
import com.aimdi.xtanative.ui.signin.forgetWebSessions
import com.aimdi.xtanative.ui.theme.edgeColor
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// ---- Home (_home.dart) ----

@Composable
internal fun HomeSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit) {
    val session by vm.session.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val minimum = stringResource(Res.string.settings_home_minimum)
    val savedText = stringResource(Res.string.settings_saved)
    val undoText = stringResource(Res.string.groups_undo)
    val first = remember { HomePages.load(vm.settings.value, vm.session.value.groups.map { it.id }) }
    var pages by remember { mutableStateOf(first.pages) }
    LaunchedEffect(Unit) {
        // Loading the pages seeds a network's tab once and repairs an empty bar, as XTA's loadPages writes back.
        vm.update { it.with(HomePrefs.pages, first.saved).with(HomePrefs.seededNetworkTabs, first.seeded) }
    }
    fun save(next: List<HomePage>) {
        pages = next
        vm.set(HomePrefs.pages, HomePages.selectedIds(next))
    }
    SettingsPage(
        title,
        onBack,
        snackbar,
        actions = {
            IconTip(stringResource(Res.string.settings_reset_home_pages)) { IconButton(onClick = {
                val before = pages
                vm.set(HomePrefs.pages, HomePages.DEFAULTS)
                pages = HomePages.load(vm.settings.value.with(HomePrefs.pages, HomePages.DEFAULTS), session.groups.map { it.id }).pages
                // One press undoes an order arranged by hand: it can be taken back.
                if (pages != before) {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        if (snackbar.showSnackbar(savedText, undoText, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) save(before)
                    }
                }
            }) { Icon(Icons.Outlined.Refresh, stringResource(Res.string.settings_reset_home_pages)) } }
        },
    ) { padding ->
        val scroll = rememberScrollState()
        // A page's name dragged with the mouse moves it, as its arrows do; Alt+↑ and Alt+↓ too.
        val slots = rememberSlotDrag(scroll, vertical = true)
        val ids: List<Any> = pages.map { it.id }
        val moves = rememberRowKeyMoves { id, up ->
            RowSteps.step(ids, id, up)?.let { (from, to) -> save(HomePages.moved(pages, from, to)) } != null
        }
        SettingsList(padding, scroll, Modifier.slotViewport(slots)) {
            pages.forEachIndexed { index, page ->
                key(page.id) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .rowMovedByKeys(moves, page.id)
                            .dragSlot(slots, page.id, MaterialTheme.colorScheme.primary)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(start = 4.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The box carries the page's name for a screen reader; the name beside it is the mouse's drag handle.
                        val label = homePageLabel(page.id) { group -> session.groups.firstOrNull { it.id == group }?.name }
                        Checkbox(checked = page.selected, modifier = Modifier.semantics { contentDescription = label }, onCheckedChange = { on ->
                            val next = HomePages.toggled(pages, page.id, on)
                            if (next == null) scope.launch { snackbar.showSnackbar(minimum) } else save(next)
                        })
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .semantics { hideFromAccessibility() }
                                .slotDragHandle(slots, page.id, ids, mouseOnly = true) { from, to -> save(HomePages.moved(pages, from, to)) }
                                .padding(vertical = 12.dp)
                                .labelAtStart(),
                        )
                        IconTip(stringResource(Res.string.settings_move_up)) { IconButton(onClick = { save(HomePages.moved(pages, index, index - 1)) }, enabled = index > 0) {
                            Icon(Icons.Outlined.KeyboardArrowUp, stringResource(Res.string.settings_move_up))
                        } }
                        IconTip(stringResource(Res.string.settings_move_down)) { IconButton(onClick = { save(HomePages.moved(pages, index, index + 1)) }, enabled = index < pages.lastIndex) {
                            Icon(Icons.Outlined.KeyboardArrowDown, stringResource(Res.string.settings_move_down))
                        } }
                    }
                }
            }
        }
    }
}

// ---- Accounts (_account.dart) ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit, onOpen: (String) -> Unit, onStartOver: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val healthChanges by vm.graph.client.accountHealthChanges.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<String?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var avatar by remember { mutableStateOf(false) }
    // Kept while Sign in or Diagnostics is open over the page.
    var filter by rememberSaveable { mutableStateOf(AccountFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    val hidden = settings[AccountPrefs.disabledAccountIds]
    val ids = session.accounts.map { it.id }
    var tick by remember { mutableIntStateOf(0) }
    val (now, inspection) = remember(session.accounts, hidden, healthChanges, tick) {
        val current = System.currentTimeMillis()
        current to AccountHub.inspect(session.accounts, hidden, vm.graph.accountHealth, vm.graph.client.rateLimits, current)
    }
    val (summary, items) = inspection
    LaunchedEffect(items, now) {
        val next = AccountHub.nextExpiryAt(items, now) ?: return@LaunchedEffect
        while (true) {
            val wait = next - System.currentTimeMillis()
            if (wait <= 0L) break
            delay(wait)
        }
        tick++
    }
    val visible = remember(items, filter, query) { AccountHub.filter(items, filter, query) }
    val retriedTemplate = pluralStringResource(Res.plurals.palette_accounts_retried, summary.attention, summary.attention)
    SettingsPage(
        title,
        onBack,
        actions = {
            IconTip(stringResource(Res.string.signin_add_account)) { IconButton(onClick = { onOpen(SettingsRoutes.SIGN_IN) }) { Icon(Icons.Outlined.Add, stringResource(Res.string.signin_add_account)) } }
        },
    ) { padding ->
        SettingsList(padding) {
            AvatarRow(session.accounts.firstOrNull(), settings[AccountPrefs.avatarRevision]) { avatar = true }
            SettingsDivider()
            if (session.accounts.isEmpty()) {
                Text(stringResource(Res.string.settings_accounts_empty), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(24.dp))
            } else {
                AccountHealthCard(
                    summary = summary,
                    onRetryAll = if (summary.attention > 0) {
                        {
                            vm.graph.keep { AccountHub.retryAll(items, vm.graph.accountHealth) }
                            KeepNotices.say(retriedTemplate)
                        }
                    } else null,
                    onDiagnostics = { onOpen(SettingsRoutes.of(SettingsSection.DIAGNOSTICS)) },
                )
                Text(
                    stringResource(Res.string.settings_accounts_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (items.size > 4) {
                    SearchField(
                        query,
                        { query = it },
                        stringResource(Res.string.account_search_hint),
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        trailing = {
                            if (query.isNotEmpty()) {
                                IconTip(stringResource(Res.string.discover_clear)) { IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, stringResource(Res.string.discover_clear)) } }
                            }
                        },
                    )
                }
                if (items.size > 2 || summary.attention > 0 || summary.hidden > 0) {
                    AccountFilterRow(summary, filter) { filter = it }
                }
                if (visible.isEmpty()) {
                    Text(
                        stringResource(Res.string.settings_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                    )
                } else {
                    visible.forEach { item ->
                        val account = item.account
                        val on = item.inFeeds
                        val rest = accountRest(item.health, now)
                        val limitNote = item.nextLimitResetAt?.let { reset ->
                            stringResource(Res.string.account_rate_limited_until, item.activeLimits.size, shortDateTime(Instant.ofEpochMilli(reset), currentLocale()))
                        }
                        AccountRow(
                            account = account,
                            on = on,
                            locked = on && !ForYouAccounts.canTurnOff(account.id, ids, hidden),
                            needsAttention = item.needsAttention,
                            rest = rest,
                            limitNote = limitNote,
                            onRetry = if (rest != null) { { vm.graph.keep { vm.graph.accountHealth.write(account.id, XAccountHealth()) } } } else null,
                            onResignIn = if (item.looksSignedOut) { { onOpen(SettingsRoutes.SIGN_IN) } } else null,
                            onDelete = { deleting = account.id },
                        ) { next ->
                            vm.update { current ->
                                ForYouAccounts.toggled(current[AccountPrefs.disabledAccountIds], account.id, next, ids)
                                    ?.let { current.with(AccountPrefs.disabledAccountIds, it) } ?: current
                            }
                        }
                    }
                }
            }
            SettingsDivider()
            NavigationRow(stringResource(Res.string.settings_clear), stringResource(Res.string.settings_clear_explained), chevron = false, destructive = true) {
                clearing = true
            }
        }
    }
    if (avatar) AvatarSheet(onDismiss = { avatar = false })
    deleting?.let { id ->
        val name = session.accounts.firstOrNull { it.id == id }?.screenName ?: stringResource(Res.string.settings_unknown_username)
        ConfirmDialog(
            stringResource(Res.string.settings_are_you_sure),
            stringResource(Res.string.settings_account_delete_confirm, name),
            stringResource(Res.string.settings_delete),
            stringResource(Res.string.settings_cancel),
            destructive = true,
            onDismiss = { deleting = null },
        ) {
            deleting = null
            vm.updateSession { it.copy(accounts = it.accounts.filterNot { account -> account.id == id }) }
            vm.update { it.with(AccountPrefs.disabledAccountIds, it[AccountPrefs.disabledAccountIds] - id) }
            vm.graph.keep { vm.graph.accountHealth.write(id, XAccountHealth()) }
            // As XTA does: the web view's session goes too, so the next sign-in shows X's form.
            forgetWebSessions()
        }
    }
    if (clearing) {
        ConfirmDialog(
            stringResource(Res.string.settings_clear),
            stringResource(Res.string.settings_clear_explained),
            stringResource(Res.string.settings_clear_confirm),
            stringResource(Res.string.settings_cancel),
            destructive = true,
            onDismiss = { clearing = false },
        ) {
            clearing = false
            vm.graph.keep {
                vm.graph.sessions.update { Session() }
                vm.graph.clearFeedCaches()
                vm.graph.signers.clear()
            }
            forgetWebSessions()
            onStartOver()
        }
    }
}

/** Your avatar (XTA's _ChromeAvatarSettingsTile): the mark as it shows in the upper left, and what a tap does. */
@Composable
private fun AvatarRow(account: XAccount?, revision: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountMark(account, 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.settings_avatar_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (revision > 0) GestureWording.avatarChange else Res.string.settings_avatar_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountHealthCard(summary: AccountHealthSummary, onRetryAll: (() -> Unit)?, onDiagnostics: () -> Unit) {
    // A card with the hairline round it, as a quoted post: Light and Lights out draw cards in the page's own colour,
    // where a fill alone would leave its rows indented under nothing.
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, edgeColor()),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val warn = summary.attention > 0
                Icon(
                    imageVector = if (warn) Icons.Outlined.Warning else Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        readTogether(
                            listOf(
                                pluralStringResource(Res.plurals.account_summary_accounts, summary.total, summary.total),
                                pluralStringResource(Res.plurals.account_summary_healthy, summary.healthy, summary.healthy),
                            ),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    val extras = buildList {
                        if (summary.attention > 0) add(pluralStringResource(Res.plurals.account_summary_attention, summary.attention, summary.attention))
                        if (summary.rateLimited > 0) add(pluralStringResource(Res.plurals.account_summary_rate_limited, summary.rateLimited, summary.rateLimited))
                    }
                    if (extras.isNotEmpty()) {
                        Text(
                            readTogether(extras),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (summary.attention > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onRetryAll != null) {
                    FilledTonalButton(onClick = onRetryAll) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.account_retry_all))
                    }
                }
                TextButton(onClick = onDiagnostics) {
                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.settings_diagnostics))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountFilterRow(summary: AccountHealthSummary, selected: AccountFilter, onSelect: (AccountFilter) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FilterChip(
            selected = selected == AccountFilter.ALL,
            onClick = { onSelect(AccountFilter.ALL) },
            label = { Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.account_filter_all), "${summary.total}")) },
        )
        if (summary.attention > 0 || selected == AccountFilter.ATTENTION) {
            FilterChip(
                selected = selected == AccountFilter.ATTENTION,
                onClick = { onSelect(AccountFilter.ATTENTION) },
                label = { Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.account_filter_attention), "${summary.attention}")) },
            )
        }
        val inFeeds = summary.total - summary.hidden
        if (summary.hidden > 0 || selected == AccountFilter.IN_FEEDS) {
            FilterChip(
                selected = selected == AccountFilter.IN_FEEDS,
                onClick = { onSelect(AccountFilter.IN_FEEDS) },
                label = { Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.account_filter_in_feeds), "$inFeeds")) },
            )
        }
        if (summary.hidden > 0 || selected == AccountFilter.HIDDEN) {
            FilterChip(
                selected = selected == AccountFilter.HIDDEN,
                onClick = { onSelect(AccountFilter.HIDDEN) },
                label = { Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.account_filter_hidden), "${summary.hidden}")) },
            )
        }
    }
}

/**
 * One account (XTA's HomeAccountToggleTile): on or off for the feeds, a tap
 * turning it, and why it cannot be turned off when it is the last one on;
 * live health/rate-limit state, quick retry/re-sign-in, and removal.
 */
@Composable
private fun AccountRow(
    account: XAccount,
    on: Boolean,
    locked: Boolean,
    needsAttention: Boolean,
    rest: String?,
    limitNote: String?,
    onRetry: (() -> Unit)?,
    onResignIn: (() -> Unit)?,
    onDelete: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val badgeBg = when {
        needsAttention -> MaterialTheme.colorScheme.errorContainer
        on -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = when {
        needsAttention -> MaterialTheme.colorScheme.onErrorContainer
        on -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = on, enabled = !locked, role = Role.Checkbox, onValueChange = onToggle)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(badgeBg), contentAlignment = Alignment.Center) {
            Icon(
                if (needsAttention) Icons.Outlined.Warning else if (on) Icons.Filled.Person else Icons.Outlined.Person,
                null,
                tint = badgeFg,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            TipText(account.screenName ?: stringResource(Res.string.settings_unknown_username), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!on) {
                TipText(stringResource(Res.string.account_requests_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (locked) {
                TipText(stringResource(Res.string.home_filter_keep_one), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (rest != null) {
                TipText(rest, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (limitNote != null) {
                TipText(limitNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onResignIn != null) {
            TextButton(onClick = onResignIn) { Text(stringResource(Res.string.account_resign_in)) }
        }
        if (onRetry != null) {
            IconTip(stringResource(Res.string.retry)) { IconButton(onClick = onRetry) { Icon(Icons.Outlined.Refresh, stringResource(Res.string.retry)) } }
        }
        Checkbox(checked = on, onCheckedChange = null, enabled = !locked)
        IconTip(stringResource(Res.string.settings_delete)) { IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, stringResource(Res.string.settings_delete)) } }
    }
}

/** Why an account gets no reads now, and until when: X called it automated, locked it, or its sign-in looks broken. */
@Composable
private fun accountRest(health: XAccountHealth, now: Long): String? {
    val locale = currentLocale()
    return when {
        health.paused(now) -> stringResource(Res.string.settings_diagnostics_paused, shortDateTime(Instant.ofEpochMilli(health.pausedUntil!!), locale))
        health.locked(now) -> stringResource(
            Res.string.settings_diagnostics_locked,
            shortDateTime(Instant.ofEpochMilli(health.lockedAt!! + XAccountPolicy.LOCKED_COOLDOWN_MILLIS), locale),
        )
        health.flagged(now) -> stringResource(
            Res.string.settings_diagnostics_sign_in_broken,
            shortDateTime(Instant.ofEpochMilli(health.notFoundAt!! + XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS), locale),
        )
        health.needsProbe(now) -> stringResource(Res.string.account_recheck_pending)
        else -> null
    }
}

// ---- AI (_ai.dart) ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val saved = stringResource(Res.string.settings_ai_saved)
    var form by remember {
        val settings = vm.settings.value
        mutableStateOf(AiForm(settings[AiPrefs.baseUrl], settings[AiPrefs.apiKey], settings[AiPrefs.model]))
    }
    SettingsPage(title, onBack, snackbar) { padding ->
        SettingsList(padding) {
            Column(Modifier.padding(16.dp), verticalArrangement = FormSpacing) {
                Text(stringResource(Res.string.settings_ai_description), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { form = form.withPreset(AiProvider.GROK) },
                        label = { Text(stringResource(Res.string.settings_ai_grok)) },
                        leadingIcon = { Icon(Icons.Outlined.Star, null, Modifier.size(18.dp)) },
                    )
                    AssistChip(onClick = { form = form.withPreset(AiProvider.OPENROUTER) }, label = { Text(stringResource(Res.string.settings_ai_openrouter)) })
                    AssistChip(onClick = { form = form.withPreset(AiProvider.OPENAI) }, label = { Text(stringResource(Res.string.settings_ai_openai)) })
                }
                OutlinedTextField(
                    value = form.baseUrl,
                    onValueChange = { form = form.copy(baseUrl = it) },
                    label = { Text(stringResource(Res.string.settings_ai_base_url)) },
                    placeholder = { Text(AiProvider.GROK.baseUrl) },
                    supportingText = { Text(stringResource(Res.string.settings_ai_base_url_description)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.apiKey,
                    onValueChange = { form = form.copy(apiKey = it) },
                    label = { Text(stringResource(Res.string.settings_ai_api_key)) },
                    supportingText = when {
                        form.isOpenRouter -> ({ Text(stringResource(Res.string.settings_ai_openrouter_key_hint)) })
                        form.isGrok -> ({ Text(stringResource(Res.string.settings_ai_grok_key_hint)) })
                        else -> null
                    },
                    singleLine = true,
                    visualTransformation = if (form.keyHidden) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        TextButton(onClick = { form = form.copy(keyHidden = !form.keyHidden) }) {
                            Text(stringResource(if (form.keyHidden) Res.string.settings_show else Res.string.settings_hide))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.model,
                    onValueChange = { form = form.copy(model = it) },
                    label = { Text(stringResource(Res.string.settings_ai_model)) },
                    placeholder = { Text(form.modelPlaceholder) },
                    supportingText = if (form.isOpenRouter) ({ Text(stringResource(Res.string.settings_ai_openrouter_model_hint)) }) else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    val config = form.saved()
                    vm.update { it.with(AiPrefs.baseUrl, config.baseUrl).with(AiPrefs.apiKey, config.apiKey).with(AiPrefs.model, config.model) }
                    scope.launch { snackbar.showSnackbar(saved) }
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.settings_save)) }
            }
        }
    }
}

// ---- A network's section, from its preferences, until its plugin brings its own ----

@Composable
internal fun NetworkSettings(network: NetworkPrefs, vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    SettingsPage(networkName(network.id), onBack) { padding ->
        SettingsList(padding) {
            network.showTab?.let { pref ->
                SwitchRow(stringResource(Res.string.settings_show_as_tab), checked = settings[pref]) { vm.set(pref, it) }
            }
            network.inHomeFeed?.let { pref ->
                SwitchRow(stringResource(Res.string.settings_in_home_timeline), checked = settings[pref]) { vm.set(pref, it) }
            }
            NetworkSections.fields(network).forEach { field ->
                when (field) {
                    is NetworkField.Flag -> SwitchRow(fieldLabel(field.label), checked = settings[field.pref]) { vm.set(field.pref, it) }
                    is NetworkField.Text -> {
                        val value = settings[field.pref]
                        TextRow(
                            fieldLabel(field.label),
                            when {
                                value.isEmpty() -> stringResource(Res.string.settings_not_set)
                                field.secret -> "••••••••"
                                else -> value
                            },
                            value,
                            hint = fieldHint(field.label),
                            secret = field.secret,
                            url = !field.secret,
                        ) { vm.set(field.pref, it.trim()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun fieldLabel(label: NetworkFieldLabel): String = stringResource(
    when (label) {
        NetworkFieldLabel.THREADS_INSTANCE -> Res.string.settings_threads_instance
        NetworkFieldLabel.BLUESKY_INSTANCE -> Res.string.settings_bluesky_instance
        NetworkFieldLabel.MASTODON_INSTANCE -> Res.string.settings_mastodon_instance
        NetworkFieldLabel.BOORU_HOST -> Res.string.settings_booru_host
        NetworkFieldLabel.KARAKEEP_SERVER -> Res.string.settings_karakeep_server
        NetworkFieldLabel.DEEPMARKS_SERVER -> Res.string.settings_deepmarks_server
        NetworkFieldLabel.DEEPMARKS_SIGNING_KEY -> Res.string.settings_deepmarks_signing_key
        NetworkFieldLabel.IMMICH_SERVER -> Res.string.settings_immich_server
        NetworkFieldLabel.IMMICH_ALBUM_PER_FOLDER -> Res.string.settings_immich_album
        NetworkFieldLabel.IMMICH_INCLUDE_VIDEOS -> Res.string.settings_immich_videos
        NetworkFieldLabel.API_KEY -> Res.string.settings_api_key
    },
)

@Composable
private fun fieldHint(label: NetworkFieldLabel): String? = when (label) {
    NetworkFieldLabel.THREADS_INSTANCE -> stringResource(Res.string.settings_threads_instance_hint)
    NetworkFieldLabel.BLUESKY_INSTANCE -> stringResource(Res.string.settings_bluesky_instance_hint)
    NetworkFieldLabel.MASTODON_INSTANCE -> stringResource(Res.string.settings_mastodon_instance_hint)
    NetworkFieldLabel.BOORU_HOST -> stringResource(Res.string.settings_booru_host_hint)
    NetworkFieldLabel.KARAKEEP_SERVER -> stringResource(Res.string.settings_karakeep_server_hint)
    NetworkFieldLabel.IMMICH_SERVER -> stringResource(Res.string.settings_immich_server_hint)
    else -> null
}
