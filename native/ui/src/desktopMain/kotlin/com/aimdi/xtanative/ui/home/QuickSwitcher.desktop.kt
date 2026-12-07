package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.savedstate.read
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.saved.SavedLibrary
import com.aimdi.xtanative.store.settings.DataPrefs
import com.aimdi.xtanative.store.settings.DeckPrefs
import com.aimdi.xtanative.store.settings.DesignPrefs
import com.aimdi.xtanative.store.settings.PostsPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.ThemeBackground
import com.aimdi.xtanative.store.settings.ThemePrefs
import com.aimdi.xtanative.ui.ForwardRoutes
import com.aimdi.xtanative.ui.Routes
import com.aimdi.xtanative.ui.chrome.push
import com.aimdi.xtanative.ui.common.SearchField
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_antennas
import com.aimdi.xtanative.ui.generated.resources.home_deck
import com.aimdi.xtanative.ui.generated.resources.home_deck_layout_loaded
import com.aimdi.xtanative.ui.generated.resources.home_groups
import com.aimdi.xtanative.ui.generated.resources.home_home
import com.aimdi.xtanative.ui.generated.resources.home_saved
import com.aimdi.xtanative.ui.generated.resources.keys_refresh
import com.aimdi.xtanative.ui.generated.resources.keys_title
import com.aimdi.xtanative.ui.generated.resources.palette_accounts_all_healthy
import com.aimdi.xtanative.ui.generated.resources.palette_accounts_resting
import com.aimdi.xtanative.ui.generated.resources.palette_accounts_retried
import com.aimdi.xtanative.ui.generated.resources.palette_action_clear_image_cache
import com.aimdi.xtanative.ui.generated.resources.palette_action_cycle_theme
import com.aimdi.xtanative.ui.generated.resources.palette_action_retry_accounts
import com.aimdi.xtanative.ui.generated.resources.palette_footer_hints
import com.aimdi.xtanative.ui.generated.resources.palette_hint
import com.aimdi.xtanative.ui.generated.resources.palette_image_cache_cleared
import com.aimdi.xtanative.ui.generated.resources.palette_kind_account
import com.aimdi.xtanative.ui.generated.resources.palette_kind_action
import com.aimdi.xtanative.ui.generated.resources.palette_mode_all
import com.aimdi.xtanative.ui.generated.resources.palette_mode_commands
import com.aimdi.xtanative.ui.generated.resources.palette_mode_people
import com.aimdi.xtanative.ui.generated.resources.palette_recent
import com.aimdi.xtanative.ui.generated.resources.palette_state_off
import com.aimdi.xtanative.ui.generated.resources.palette_state_on
import com.aimdi.xtanative.ui.generated.resources.palette_theme_set
import com.aimdi.xtanative.ui.generated.resources.palette_toggle_state
import com.aimdi.xtanative.ui.generated.resources.pattern_label_count
import com.aimdi.xtanative.ui.generated.resources.settings
import com.aimdi.xtanative.ui.generated.resources.settings_design_high_contrast
import com.aimdi.xtanative.ui.generated.resources.settings_dim
import com.aimdi.xtanative.ui.generated.resources.settings_downloads
import com.aimdi.xtanative.ui.generated.resources.settings_import_unsupported
import com.aimdi.xtanative.ui.generated.resources.settings_light
import com.aimdi.xtanative.ui.generated.resources.settings_lights_out
import com.aimdi.xtanative.ui.generated.resources.settings_no_results
import com.aimdi.xtanative.ui.generated.resources.settings_offline
import com.aimdi.xtanative.ui.generated.resources.settings_sync_conflict
import com.aimdi.xtanative.ui.generated.resources.settings_sync_downloaded
import com.aimdi.xtanative.ui.generated.resources.settings_sync_failed_short
import com.aimdi.xtanative.ui.generated.resources.settings_sync_insecure
import com.aimdi.xtanative.ui.generated.resources.settings_sync_merged
import com.aimdi.xtanative.ui.generated.resources.settings_sync_network_error
import com.aimdi.xtanative.ui.generated.resources.settings_sync_not_configured
import com.aimdi.xtanative.ui.generated.resources.settings_sync_not_found
import com.aimdi.xtanative.ui.generated.resources.settings_sync_now
import com.aimdi.xtanative.ui.generated.resources.settings_sync_server_error
import com.aimdi.xtanative.ui.generated.resources.settings_sync_syncing
import com.aimdi.xtanative.ui.generated.resources.settings_sync_unauthorized
import com.aimdi.xtanative.ui.generated.resources.settings_sync_unsafe
import com.aimdi.xtanative.ui.generated.resources.settings_sync_up_to_date
import com.aimdi.xtanative.ui.generated.resources.settings_sync_uploaded
import com.aimdi.xtanative.ui.generated.resources.settings_system
import com.aimdi.xtanative.ui.generated.resources.settings_unable_to_import
import com.aimdi.xtanative.ui.generated.resources.settings_zen_mode
import com.aimdi.xtanative.ui.generated.resources.signin_add_account
import com.aimdi.xtanative.ui.saved.KeepNotice
import com.aimdi.xtanative.ui.saved.KeepNotices
import com.aimdi.xtanative.ui.saved.SavedRequests
import com.aimdi.xtanative.ui.search.DiscoverIcons
import com.aimdi.xtanative.ui.settings.AccountHub
import com.aimdi.xtanative.ui.settings.BackupRead
import com.aimdi.xtanative.ui.settings.SettingsRoutes
import com.aimdi.xtanative.ui.settings.SettingsSection
import com.aimdi.xtanative.ui.settings.SmartSyncResult
import com.aimdi.xtanative.ui.settings.said
import com.aimdi.xtanative.ui.settings.sectionTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The command palette (Ctrl+P, Ctrl+K, Ctrl+Shift+P): a field at the top of
 * the window over the reader's own places, followed accounts and built-in
 * actions ([rememberQuickTargets]), filtered as it is typed into
 * ([QuickSwitch.matching]). ↑ ↓ (round), Page Up and Down move the choice,
 * Enter or a click runs or opens it ([onPick]), Esc or a click beside it
 * closes it; the keys go back to the page either way ([onDismiss]).
 */
@Composable
internal fun QuickSwitcher(
    targets: List<QuickTarget>,
    recentIds: List<String>,
    initialQuery: String,
    onPick: (QuickTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember(initialQuery) { mutableStateOf(paletteQuery(initialQuery)) }
    val queryText = query.text
    var chosen by remember { mutableIntStateOf(0) }
    val mode = remember(queryText) { QuickSwitch.modeOf(queryText) }
    val blankQuery = remember(queryText) { QuickSwitch.stripPrefix(queryText).isEmpty() }
    val recentSet = remember(recentIds) { recentIds.toHashSet() }
    val shown = remember(targets, queryText, recentIds) { QuickSwitch.matching(targets, queryText, recentIds) }
    val list = rememberLazyListState()
    val field = remember { FocusRequester() }
    LaunchedEffect(shown) { chosen = 0 }
    LaunchedEffect(chosen, shown) {
        // Only as far as the chosen row needs to show, as a menu's list moves.
        val seen = list.layoutInfo.visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= list.layoutInfo.viewportEndOffset }
        val first = seen.firstOrNull()?.index ?: return@LaunchedEffect
        QuickSwitch.scrolledTo(chosen, first, seen.last().index)?.let { list.scrollToItem(it) }
    }
    LaunchedEffect(Unit) {
        // The popup's window may take the keys a frame late, dropping a focus asked for before.
        repeat(FOCUS_TRIES) {
            withFrameNanos {}
            if (runCatching { field.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    val pick = { index: Int -> shown.getOrNull(index)?.let { onDismiss(); onPick(it) } }
    val setMode = { next: QuickMode ->
        query = paletteQueryWithMode(query.text, next)
        runCatching { field.requestFocus() }
        Unit
    }
    Popup(popupPositionProvider = OverWindow, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(
            Modifier.fillMaxSize()
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .padding(top = TOP, start = 16.dp, end = 16.dp)
                    .widthIn(max = WIDTH)
                    .focusProperties { canFocus = false }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || event.isAltPressed || event.isCtrlPressed) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionDown -> chosen = QuickSwitch.moved(chosen, shown.size, 1)
                            Key.DirectionUp -> chosen = QuickSwitch.moved(chosen, shown.size, -1)
                            Key.PageDown -> chosen = QuickSwitch.paged(chosen, shown.size, PAGE)
                            Key.PageUp -> chosen = QuickSwitch.paged(chosen, shown.size, -PAGE)
                            Key.Enter, Key.NumPadEnter -> pick(chosen)
                            Key.Escape -> onDismiss()
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    val hint = stringResource(Res.string.palette_hint)
                    SearchField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = hint,
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 6.dp).focusRequester(field),
                        onSearch = { pick(chosen) },
                        onEscapeClear = { query = paletteQuery("") },
                    )
                    ModeChips(mode, setMode)
                    if (shown.isEmpty()) {
                        Text(
                            stringResource(Res.string.settings_no_results),
                            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val recentLabel = stringResource(Res.string.palette_recent)
                    LazyColumn(Modifier.heightIn(max = LIST_HEIGHT).padding(bottom = 4.dp), state = list) {
                        itemsIndexed(shown, key = { _, target -> target.id }) { index, target ->
                            val recent = blankQuery && target.id in recentSet
                            QuickRow(target, chosen = index == chosen, recent = recent, recentLabel = recentLabel) { pick(index) }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    // Wraps rather than cuts: with large text or long words the last keys would be lost to an ellipsis.
                    Text(
                        stringResource(Res.string.palette_footer_hints),
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The three modes as chips, the last ones going onto a line of their own where the row cannot hold them whole (long names, large text). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeChips(selected: QuickMode, onSelect: (QuickMode) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selected == QuickMode.ALL,
            onClick = { onSelect(QuickMode.ALL) },
            label = { Text(stringResource(Res.string.palette_mode_all)) },
        )
        FilterChip(
            selected = selected == QuickMode.COMMANDS,
            onClick = { onSelect(QuickMode.COMMANDS) },
            label = { Text("> " + stringResource(Res.string.palette_mode_commands)) },
        )
        FilterChip(
            selected = selected == QuickMode.ACCOUNTS,
            onClick = { onSelect(QuickMode.ACCOUNTS) },
            label = { Text("@ " + stringResource(Res.string.palette_mode_people)) },
        )
    }
}

/** One place or command: leading icon, title, optional muted subtitle, and kind badge at the end. */
@Composable
private fun QuickRow(target: QuickTarget, chosen: Boolean, recent: Boolean, recentLabel: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val content = if (chosen) colors.onSecondaryContainer else colors.onSurface
    val muted = if (chosen) colors.onSecondaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .background(if (chosen) colors.secondaryContainer else colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (recent) DiscoverIcons.History else rowIcon(target),
            contentDescription = null,
            tint = muted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                target.title,
                style = MaterialTheme.typography.bodyLarge,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (target.subtitle.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    target.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val badge = if (recent) recentLabel else target.label
        badge.takeIf { it.isNotEmpty() }?.let { label ->
            Text(label, style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1)
        }
    }
}

/** A row's icon: a screen shows the icon the window's side column gives it, so the screens are told apart; every other row its kind's. */
private fun rowIcon(target: QuickTarget): ImageVector {
    val destination = HomeDestination.entries.firstOrNull { "screen:" + it.route == target.id }
    return when {
        target.id == "home" -> HomeBarIcons.Home
        target.id == "screen:signin" -> DiscoverIcons.PersonAdd
        destination != null -> barIcon(destination) ?: menuIcon(destination, selected = false)
        else -> kindIcon(target.kind)
    }
}

/** The outline a bar page has in the side column ([BarPageIcon]); null for a screen that is no bar page. */
private fun barIcon(destination: HomeDestination): ImageVector? = when (destination.barPage) {
    HomeBar.SUBSCRIPTIONS -> HomeBarIcons.Subscriptions
    HomeBar.TRENDING -> HomeBarIcons.Discover
    HomeBar.SAVED -> HomeBarIcons.Saved
    else -> null
}

private fun kindIcon(kind: QuickKind): ImageVector = when (kind) {
    QuickKind.SCREEN -> Icons.Outlined.Home
    QuickKind.TIMELINE -> HomeIcons.ViewColumnOutlined
    QuickKind.GROUP -> HomeIcons.PeopleOutlined
    QuickKind.ANTENNA -> HomeIcons.Sensors
    QuickKind.FOLDER -> HomeIcons.Bookmark
    QuickKind.SETTINGS -> Icons.Outlined.Settings
    QuickKind.ACCOUNT -> Icons.Outlined.Person
    QuickKind.ACTION -> Icons.Filled.PlayArrow
}

@Composable
private fun kindLabel(kind: QuickKind): String? = when (kind) {
    QuickKind.SCREEN -> null
    QuickKind.TIMELINE -> stringResource(Res.string.home_home)
    QuickKind.GROUP -> stringResource(Res.string.home_groups)
    QuickKind.ANTENNA -> stringResource(Res.string.home_antennas)
    QuickKind.FOLDER -> stringResource(Res.string.home_saved)
    QuickKind.SETTINGS -> stringResource(Res.string.settings)
    QuickKind.ACCOUNT -> stringResource(Res.string.palette_kind_account)
    QuickKind.ACTION -> stringResource(Res.string.palette_kind_action)
}

@Composable
private fun themeLabel(background: ThemeBackground): String = when (background) {
    ThemeBackground.SYSTEM -> stringResource(Res.string.settings_system)
    ThemeBackground.LIGHT -> stringResource(Res.string.settings_light)
    ThemeBackground.DIM -> stringResource(Res.string.settings_dim)
    ThemeBackground.LIGHTS_OUT -> stringResource(Res.string.settings_lights_out)
}

/**
 * The places, followed accounts and commands the palette lists, read from
 * the device only: Home and the screens of its menu, Home's timelines and bar
 * pages, groups, antennas, Saved's folders, Settings' pages, followed X
 * accounts, and built-in actions.
 */
@Composable
internal fun rememberQuickTargets(nav: NavHostController): List<QuickTarget> {
    val graph = LocalGraph.current
    val session by graph.sessions.state.collectAsState()
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    val healthChanges by graph.client.accountHealthChanges.collectAsStateWithLifecycle()
    val antennas by produceState(graph.antennas.state.value.orEmpty(), graph) { value = graph.antennas.load() }
    val library by produceState(SavedLibrary(), graph) { value = graph.saved.library() }
    val home = remember(nav) { runCatching { nav.getBackStackEntry(Routes.HOME) }.getOrNull() }
    val ui = home?.let { frameModel(it).ui.collectAsStateWithLifecycle().value }
    val bar = ui?.bar.orEmpty()
    val barIds = bar.mapTo(HashSet()) { it.id }
    val exists = { route: String -> runCatching { nav.graph.findNode(route) != null }.getOrDefault(false) }
    val homeLabel = stringResource(Res.string.home_home)
    val screens = buildList {
        if (home != null && bar.isNotEmpty()) add(QuickTarget("home", homeLabel, QuickKind.SCREEN, QuickGo.HomePage(HomeBar.startPage(bar, ui?.initialBarIndex ?: 0).id)))
        (HomeMenu.list + HomeDestination.SETTINGS).filter { exists(it.route) }.forEach { destination ->
            val page = destination.barPage?.takeIf { home != null && it in barIds }
            add(QuickTarget("screen:" + destination.route, menuLabel(destination), QuickKind.SCREEN, page?.let(QuickGo::HomePage) ?: QuickGo.Route(destination.route)))
        }
        if (exists(Routes.SIGN_IN)) {
            add(QuickTarget("screen:signin", stringResource(Res.string.signin_add_account), QuickKind.SCREEN, QuickGo.Route(Routes.SIGN_IN), keywords = "login x account"))
        }
    }
    val timelines = ui?.let { now ->
        now.tabs.map { tab -> QuickTarget("tab:" + tab.key, tabLabel(tab, now), QuickKind.TIMELINE, QuickGo.Timeline(tab.key)) } +
            now.bar.filter { it is BarPage.Network || it is BarPage.Group }
                .map { page -> QuickTarget("page:" + page.id, barLabel(page, now), QuickKind.TIMELINE, QuickGo.HomePage(page.id)) }
    }.orEmpty()
    val onBar = bar.filterIsInstance<BarPage.Group>().mapTo(HashSet()) { it.groupId }
    val groups = FollowGroup.ordered(session?.groups.orEmpty()).filter { it.id !in onBar }
        .map { QuickTarget("group:" + it.id, it.name, QuickKind.GROUP, QuickGo.Route(Routes.group(it.id))) }
    val antennaTargets = antennas.map { QuickTarget("antenna:" + it.id, it.name, QuickKind.ANTENNA, QuickGo.Route(Routes.antenna(it.id))) }
    val folders = SavedLibrary.ordered(library.folders).map { QuickTarget("folder:" + it.id, it.name, QuickKind.FOLDER, QuickGo.SavedTab(it.id, onBar = HomeBar.SAVED in barIds)) }
    val settingsTargets = QUICK_SETTINGS_SECTIONS.map { section ->
        QuickTarget("settings:" + section.id, stringResource(sectionTitle(section)), QuickKind.SETTINGS, QuickGo.Route(SettingsRoutes.of(section)))
    } + listOf(
        QuickTarget("settings:downloads", stringResource(Res.string.settings_downloads), QuickKind.SETTINGS, QuickGo.Route(SettingsRoutes.DOWNLOADS)),
        QuickTarget("settings:offline", stringResource(Res.string.settings_offline), QuickKind.SETTINGS, QuickGo.Route(SettingsRoutes.OFFLINE)),
    )
    val followed = remember(session?.following) {
        session?.following.orEmpty()
            .filter { it.screenName.isNotBlank() }
            .sortedBy { it.screenName.lowercase() }
            .map { account ->
                val handle = "@" + account.screenName
                QuickTarget(
                    id = "follow:" + account.id,
                    title = account.name.ifBlank { handle },
                    kind = QuickKind.ACCOUNT,
                    go = QuickGo.Route(Routes.profile(account.screenName, account.id)),
                    subtitle = handle,
                )
            }
    }
    val currentSettings = settings ?: Settings()
    val background = currentSettings[ThemePrefs.background]
    val highContrast = currentSettings[DesignPrefs.highContrast]
    val zenMode = currentSettings[PostsPrefs.zenMode]
    val restingCount = remember(session?.accounts, healthChanges) {
        val now = System.currentTimeMillis()
        session?.accounts.orEmpty().count { account ->
            AccountHub.needsAttention(graph.accountHealth.read(account.id), now)
        }
    }
    val onText = stringResource(Res.string.palette_state_on)
    val offText = stringResource(Res.string.palette_state_off)
    val actions = listOf(
        QuickTarget("action:refresh", stringResource(Res.string.keys_refresh), QuickKind.ACTION, QuickGo.Action(QuickAction.REFRESH), keywords = "reload feed"),
        QuickTarget("action:sync", stringResource(Res.string.settings_sync_now), QuickKind.ACTION, QuickGo.Action(QuickAction.SYNC_NOW), keywords = "nextcloud webdav backup cloud"),
        QuickTarget("action:theme-cycle", stringResource(Res.string.palette_action_cycle_theme), QuickKind.ACTION, QuickGo.Action(QuickAction.CYCLE_THEME), subtitle = themeLabel(background), keywords = "dark light dim black appearance"),
        QuickTarget("action:theme-lights-out", stringResource(Res.string.palette_theme_set, stringResource(Res.string.settings_lights_out)), QuickKind.ACTION, QuickGo.Action(QuickAction.THEME_LIGHTS_OUT), keywords = "dark black oled theme"),
        QuickTarget("action:theme-dim", stringResource(Res.string.palette_theme_set, stringResource(Res.string.settings_dim)), QuickKind.ACTION, QuickGo.Action(QuickAction.THEME_DIM), keywords = "dark blue theme"),
        QuickTarget("action:theme-light", stringResource(Res.string.palette_theme_set, stringResource(Res.string.settings_light)), QuickKind.ACTION, QuickGo.Action(QuickAction.THEME_LIGHT), keywords = "white bright theme"),
        QuickTarget("action:theme-system", stringResource(Res.string.palette_theme_set, stringResource(Res.string.settings_system)), QuickKind.ACTION, QuickGo.Action(QuickAction.THEME_SYSTEM), keywords = "auto theme"),
        QuickTarget("action:high-contrast", stringResource(Res.string.settings_design_high_contrast), QuickKind.ACTION, QuickGo.Action(QuickAction.TOGGLE_HIGH_CONTRAST), subtitle = if (highContrast) onText else offText, keywords = "accessibility aaa contrast"),
        QuickTarget("action:zen-mode", stringResource(Res.string.settings_zen_mode), QuickKind.ACTION, QuickGo.Action(QuickAction.TOGGLE_ZEN_MODE), subtitle = if (zenMode) onText else offText, keywords = "calm quiet hide stats"),
        QuickTarget(
            "action:retry-accounts",
            stringResource(Res.string.palette_action_retry_accounts),
            QuickKind.ACTION,
            QuickGo.Action(QuickAction.RETRY_X_ACCOUNTS),
            subtitle = if (restingCount > 0) pluralStringResource(Res.plurals.palette_accounts_resting, restingCount, restingCount) else stringResource(Res.string.palette_accounts_all_healthy),
            keywords = "health signed out locked reset",
        ),
        QuickTarget("action:clear-image-cache", stringResource(Res.string.palette_action_clear_image_cache), QuickKind.ACTION, QuickGo.Action(QuickAction.CLEAR_IMAGE_CACHE), keywords = "storage disk pictures"),
        QuickTarget("action:shortcuts", stringResource(Res.string.keys_title), QuickKind.ACTION, QuickGo.Action(QuickAction.SHOW_SHORTCUTS), keywords = "help keys hotkeys"),
    )
    val deckLayouts = remember(currentSettings[DeckPrefs.presets]) {
        DeckPresets.decode(currentSettings[DeckPrefs.presets])
    }.map { preset ->
        QuickTarget(
            id = "deck-layout:" + preset.id,
            title = preset.name,
            kind = QuickKind.TIMELINE,
            go = QuickGo.DeckLayout(preset.id),
            subtitle = stringResource(Res.string.home_deck),
            keywords = "deck layout workspace preset",
        )
    }
    val labels = QuickKind.entries.associateWith { kindLabel(it).orEmpty() }
    return QuickSwitch.distinct(screens + timelines + deckLayouts + groups + antennaTargets + folders + settingsTargets + actions + followed)
        .map { it.copy(label = labels.getValue(it.kind)) }
}

/**
 * Goes where [go] leads in [nav], or executes a built-in [QuickAction].
 */
internal fun quickGo(
    nav: NavHostController,
    go: QuickGo,
    graph: AppGraph? = null,
    scope: CoroutineScope? = null,
    onShowShortcuts: () -> Unit = {},
    onRefresh: () -> Boolean = { false },
) {
    when (go) {
        is QuickGo.HomePage -> {
            HomeRequests.showPage(go.id)
            nav.popBackStack(Routes.HOME, inclusive = false)
        }
        is QuickGo.Timeline -> {
            HomeRequests.show(go.key)
            nav.popBackStack(Routes.HOME, inclusive = false)
        }
        is QuickGo.SavedTab -> {
            SavedRequests.show(go.tab)
            quickGo(nav, if (go.onBar) QuickGo.HomePage(HomeBar.SAVED) else QuickGo.Route(Routes.SAVED))
        }
        is QuickGo.Route -> {
            val entry = nav.currentBackStackEntry
            val pattern = entry?.destination?.route
            val args = entry?.arguments?.read { toMap() }.orEmpty()
            if (!isSameQuickRoute(pattern, args, go.route)) nav.push(go.route)
        }
        is QuickGo.DeckLayout -> if (graph != null && scope != null) {
            scope.launch {
                val raw = (graph.settings.state.value ?: graph.settings.load())[DeckPrefs.presets]
                val preset = DeckPresets.decode(raw).firstOrNull { it.id == go.presetId } ?: return@launch
                graph.sessions.update { DeckPresets.apply(it, preset) }
                KeepNotices.say(getString(Res.string.home_deck_layout_loaded, preset.name))
            }
            quickGo(nav, QuickGo.Route(Routes.DECK))
        }
        is QuickGo.Action -> if (graph != null && scope != null) runQuickAction(go.action, nav, graph, scope, onShowShortcuts, onRefresh)
    }
}

private fun runQuickAction(
    action: QuickAction,
    nav: NavHostController,
    graph: AppGraph,
    scope: CoroutineScope,
    onShowShortcuts: () -> Unit,
    onRefresh: () -> Boolean,
) {
    when (action) {
        QuickAction.REFRESH -> onRefresh()
        QuickAction.SHOW_SHORTCUTS -> onShowShortcuts()
        QuickAction.CYCLE_THEME -> scope.launch {
            val current = (graph.settings.state.value ?: graph.settings.load())[ThemePrefs.background]
            val order = ThemeBackground.entries
            val next = order[(order.indexOf(current) + 1) % order.size]
            graph.settings.set(ThemePrefs.background, next)
            KeepNotices.say(getString(Res.string.palette_theme_set, themeName(next)))
        }
        QuickAction.THEME_SYSTEM -> setTheme(graph, scope, ThemeBackground.SYSTEM)
        QuickAction.THEME_LIGHT -> setTheme(graph, scope, ThemeBackground.LIGHT)
        QuickAction.THEME_DIM -> setTheme(graph, scope, ThemeBackground.DIM)
        QuickAction.THEME_LIGHTS_OUT -> setTheme(graph, scope, ThemeBackground.LIGHTS_OUT)
        QuickAction.TOGGLE_HIGH_CONTRAST -> scope.launch {
            val current = (graph.settings.state.value ?: graph.settings.load())[DesignPrefs.highContrast]
            val next = !current
            graph.settings.set(DesignPrefs.highContrast, next)
            KeepNotices.say(
                getString(
                    Res.string.palette_toggle_state,
                    getString(Res.string.settings_design_high_contrast),
                    getString(if (next) Res.string.palette_state_on else Res.string.palette_state_off),
                ),
            )
        }
        QuickAction.TOGGLE_ZEN_MODE -> scope.launch {
            val current = (graph.settings.state.value ?: graph.settings.load())[PostsPrefs.zenMode]
            val next = !current
            graph.settings.set(PostsPrefs.zenMode, next)
            KeepNotices.say(
                getString(
                    Res.string.palette_toggle_state,
                    getString(Res.string.settings_zen_mode),
                    getString(if (next) Res.string.palette_state_on else Res.string.palette_state_off),
                ),
            )
        }
        QuickAction.RETRY_X_ACCOUNTS -> scope.launch {
            val now = System.currentTimeMillis()
            val accounts = graph.sessions.state.value?.accounts.orEmpty()
            val resting = accounts.filter { account ->
                AccountHub.needsAttention(graph.accountHealth.read(account.id), now)
            }
            if (resting.isEmpty()) {
                KeepNotices.say(getString(Res.string.palette_accounts_all_healthy))
            } else {
                withContext(Dispatchers.IO) {
                    resting.forEach { graph.accountHealth.write(it.id, XAccountHealth()) }
                }
                KeepNotices.say(getPluralString(Res.plurals.palette_accounts_retried, resting.size, resting.size))
            }
        }
        QuickAction.CLEAR_IMAGE_CACHE -> scope.launch {
            val loader = SingletonImageLoader.get(PlatformContext.INSTANCE)
            loader.memoryCache?.clear()
            withContext(Dispatchers.IO) { runCatching { loader.diskCache?.clear() } }
            KeepNotices.say(getString(Res.string.palette_image_cache_cleared))
        }
        QuickAction.SYNC_NOW -> scope.launch {
            val settings = graph.settings.state.value ?: graph.settings.load()
            val config = WebDavConfig(settings[DataPrefs.webDavUrl], settings[DataPrefs.webDavUsername], settings[DataPrefs.webDavPassword])
            if (!isSyncConfigured(config)) {
                quickGo(nav, QuickGo.Route(SettingsRoutes.of(SettingsSection.SYNC)))
                return@launch
            }
            KeepNotices.show(KeepNotice.Said(getString(Res.string.settings_sync_syncing), working = true))
            val result = try {
                graph.webDavSync.syncNow()
            } finally {
                KeepNotices.endWorking()
            }
            val message = when (result) {
                SmartSyncResult.UpToDate -> getString(Res.string.settings_sync_up_to_date)
                SmartSyncResult.Uploaded -> getString(Res.string.settings_sync_uploaded)
                SmartSyncResult.Downloaded -> getString(Res.string.settings_sync_downloaded)
                SmartSyncResult.Merged -> getString(Res.string.settings_sync_merged)
                is SmartSyncResult.Failed -> getString(Res.string.settings_sync_failed_short, syncFailureReason(result))
            }
            KeepNotices.say(message)
        }
    }
}

/** Settings sections surfaced directly in the command palette. */
internal val QUICK_SETTINGS_SECTIONS: List<SettingsSection> =
    SettingsSection.everyday + SettingsSection.ACCOUNT + SettingsSection.DATA + SettingsSection.SYNC + SettingsSection.advanced

/** A command palette field value with the caret placed at the end of [text]. */
internal fun paletteQuery(text: String): TextFieldValue = TextFieldValue(text, TextRange(text.length))

/** Switches the command palette query to [next] mode while placing the caret at the end. */
internal fun paletteQueryWithMode(current: String, next: QuickMode): TextFieldValue {
    val body = QuickSwitch.stripPrefix(current)
    val nextText = when (next) {
        QuickMode.ALL -> body
        QuickMode.COMMANDS -> "> $body"
        QuickMode.ACCOUNTS -> "@$body"
    }
    return paletteQuery(nextText)
}

/** Whether the current backstack entry ([pattern], [args]) already points at [targetRoute]'s path. */
internal fun isSameQuickRoute(pattern: String?, args: Map<String, Any?>, targetRoute: String): Boolean {
    val currentConcrete = pattern?.let { ForwardRoutes.routeOf(it, args) ?: it }
    return currentConcrete?.substringBefore('?') == targetRoute.substringBefore('?')
}

/** Localized resource describing why a palette smart sync failed, matching Settings › Sync. */
internal fun syncFailureResource(failed: SmartSyncResult.Failed): StringResource = when (failed.backupProblem) {
    BackupRead.NotABackup, BackupRead.Empty -> Res.string.settings_unable_to_import
    BackupRead.Unsupported -> Res.string.settings_import_unsupported
    is BackupRead.Ready, null -> when (failed.result.outcome) {
        WebDavOutcome.SUCCESS -> Res.string.settings_sync_uploaded
        WebDavOutcome.NOT_CONFIGURED -> Res.string.settings_sync_not_configured
        WebDavOutcome.INSECURE_URL -> Res.string.settings_sync_insecure
        WebDavOutcome.UNAUTHORIZED -> Res.string.settings_sync_unauthorized
        WebDavOutcome.NOT_FOUND -> Res.string.settings_sync_not_found
        WebDavOutcome.SERVER_ERROR -> Res.string.settings_sync_server_error
        WebDavOutcome.NETWORK_ERROR -> Res.string.settings_sync_network_error
        WebDavOutcome.CONFLICT -> Res.string.settings_sync_conflict
        WebDavOutcome.UNSAFE_SERVER -> Res.string.settings_sync_unsafe
    }
}

/** Whether [config] has complete credentials and a valid HTTPS WebDAV address. */
internal fun isSyncConfigured(config: WebDavConfig): Boolean = config.isComplete && config.address != null

/** Optional technical detail appended to [syncFailureResource] when the failure is not a backup-read problem. */
internal fun syncFailureDetail(failed: SmartSyncResult.Failed): String? {
    if (failed.backupProblem != null && failed.backupProblem !is BackupRead.Ready) return null
    return failed.result.detail?.takeIf { !failed.result.isSuccess && it.isNotEmpty() }
}

private suspend fun syncFailureReason(failed: SmartSyncResult.Failed): String {
    val text = getString(syncFailureResource(failed))
    val detail = syncFailureDetail(failed)
    return if (detail == null) text else getString(Res.string.pattern_label_count, text, detail)
}

private fun setTheme(graph: AppGraph, scope: CoroutineScope, background: ThemeBackground) {
    scope.launch {
        graph.settings.set(ThemePrefs.background, background)
        KeepNotices.say(getString(Res.string.palette_theme_set, themeName(background)))
    }
}

private suspend fun themeName(background: ThemeBackground): String = when (background) {
    ThemeBackground.SYSTEM -> getString(Res.string.settings_system)
    ThemeBackground.LIGHT -> getString(Res.string.settings_light)
    ThemeBackground.DIM -> getString(Res.string.settings_dim)
    ThemeBackground.LIGHTS_OUT -> getString(Res.string.settings_lights_out)
}

/** The command palette while the window's keys asked for it, over the places of its navigation. */
@Composable
internal actual fun QuickSwitchHost() {
    // Keep the scope alive after the popup closes so async palette commands (sync, theme, cache clear) finish.
    val scope = rememberCoroutineScope()
    val request = LocalQuickSwitch.current ?: return
    if (!request.open) return
    val graph = LocalGraph.current
    QuickSwitcher(
        targets = rememberQuickTargets(request.nav),
        recentIds = request.recentIds,
        initialQuery = request.initialQuery,
        onPick = { target ->
            request.record(target.id)
            quickGo(request.nav, target.go, graph, scope, request.onShowShortcuts, request.onRefresh)
        },
        onDismiss = request::close,
    )
}

/** A popup laid over the whole window, from its top left corner. */
private object OverWindow : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset.Zero
}

private val TOP = 72.dp
private val WIDTH = 600.dp
private val LIST_HEIGHT = 420.dp

/** How many rows Page Up and Down move the choice. */
private const val PAGE = 8

/** How many frames the field is asked to take the focus before giving up. */
private const val FOCUS_TRIES = 10
