package com.aimdi.xtanative.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.services.util.formatByteSize
import com.aimdi.xtanative.store.backup.BackupCategory
import com.aimdi.xtanative.store.backup.BackupDocument
import com.aimdi.xtanative.store.backup.ExportChoice
import com.aimdi.xtanative.store.backup.LocalBackup
import com.aimdi.xtanative.store.backup.LocalBackupKind
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.backup.WebDavProbe
import com.aimdi.xtanative.store.backup.WebDavResult
import com.aimdi.xtanative.store.backup.WebDavSync
import com.aimdi.xtanative.store.backup.WebDavSyncAction
import com.aimdi.xtanative.store.backup.WebDavSyncLogEntry
import com.aimdi.xtanative.store.backup.WebDavSyncState
import com.aimdi.xtanative.store.backup.WebDavVersion
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.crash.CrashReport
import com.aimdi.xtanative.store.settings.DataPrefs
import com.aimdi.xtanative.ui.common.ConfirmDialog
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.common.foldToggle
import com.aimdi.xtanative.ui.common.pointerOnlyFocus
import com.aimdi.xtanative.ui.common.rememberCopyText
import com.aimdi.xtanative.ui.generated.resources.*
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_refresh
import com.aimdi.xtanative.ui.home.HomeIcons
import com.aimdi.xtanative.ui.importer.rememberBackupChooser
import com.aimdi.xtanative.ui.importer.takesDroppedBackup
import com.aimdi.xtanative.ui.media.VideoCaching
import com.aimdi.xtanative.ui.media.rememberVideoCache
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.theme.edgeColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A moment as the reader's locale writes a short date and time. */
internal fun shortDateTime(instant: Instant, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale).withZone(ZoneId.systemDefault()).format(instant)

/**
 * Shows [text] once, then [onShown] clears what it came from. The message is
 * cleared only after it was shown: clearing first would take the effect
 * showing it out of the composition, and the message with it.
 */
@Composable
internal fun SayOnce(snackbar: SnackbarHostState, text: String?, onShown: () -> Unit) {
    LaunchedEffect(text) {
        if (text != null) {
            snackbar.showSnackbar(text)
            onShown()
        }
    }
}

/** Why [read] cannot be restored, as XTA's import says it; null when it can. */
@Composable
internal fun backupProblem(read: BackupRead): String? = when (read) {
    BackupRead.NotABackup, BackupRead.Empty -> stringResource(Res.string.settings_unable_to_import)
    BackupRead.Unsupported -> stringResource(Res.string.settings_import_unsupported)
    is BackupRead.Ready -> null
}

/**
 * What a backup would restore and where it came from, before anything is
 * written (import_preview.dart); reading positions only when ticked.
 */
@Composable
internal fun ImportPreviewDialog(document: BackupDocument, onDismiss: () -> Unit, onImport: (includeReadPositions: Boolean) -> Unit) {
    var readPositions by remember { mutableStateOf(false) }
    val counts = document.counts()
    val locale = currentLocale()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.settings_import_backup)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val version = document.appVersion
                val at = XtaTime.parse(document.exportedAt)
                if (version != null && at != null) {
                    Text(
                        stringResource(Res.string.settings_import_from, version, shortDateTime(at, locale)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                counts.forEach { (category, count) ->
                    // The label only as wide as its words: one that reads the other way (Threads in Arabic) still starts the row.
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(categoryLabel(category), modifier = Modifier.weight(1f, fill = false))
                        Text(count.toString())
                    }
                }
                if (BackupCategory.READ_POSITIONS in counts) {
                    Row(
                        Modifier.fillMaxWidth().toggleable(readPositions, role = Role.Checkbox) { readPositions = it }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(Res.string.settings_import_read_positions), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(Res.string.settings_import_read_positions_description), style = MaterialTheme.typography.bodySmall)
                        }
                        Checkbox(checked = readPositions, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { onImport(readPositions) }) { Text(stringResource(Res.string.settings_import)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.settings_cancel)) } },
    )
}

/**
 * A backup the reader chose, previewed and, once they agree, restored into
 * every store, then [onRestored]. Both run to their end even when the
 * screen goes away. The sections a store refused are named after, in
 * [snackbar] or, without one, a dialog: so the caller keeps this shown
 * while [document] is null.
 */
@Composable
internal fun RestoreDialog(document: BackupDocument?, graph: AppGraph, snackbar: SnackbarHostState?, onClose: () -> Unit, onRestored: suspend () -> Unit = {}) {
    // Before the return below: the restore outlives the dialog it started in.
    val scope = rememberCoroutineScope()
    val imported = stringResource(Res.string.settings_imported)
    var skipped by remember { mutableStateOf<Set<BackupCategory>>(emptySet()) }
    val except = if (skipped.isEmpty()) null else restoredExcept(skipped)
    LaunchedEffect(except) {
        if (except == null || snackbar == null) return@LaunchedEffect
        snackbar.showSnackbar(except, withDismissAction = true, duration = SnackbarDuration.Long)
        skipped = emptySet()
    }
    if (except != null && snackbar == null) {
        AlertDialog(
            onDismissRequest = { skipped = emptySet() },
            text = { Text(except) },
            confirmButton = { TextButton(onClick = { skipped = emptySet() }) { Text(stringResource(Res.string.settings_ok)) } },
        )
    }
    if (document == null) return
    ImportPreviewDialog(document, onDismiss = onClose) { includeReadPositions ->
        onClose()
        scope.launch {
            val refused = withContext(NonCancellable + Dispatchers.Default) {
                DeviceBackup(graph).restore(document, includeReadPositions).also { skippedCategories ->
                    if (skippedCategories.isEmpty()) onRestored()
                }
            }
            if (refused.isEmpty()) snackbar?.showSnackbar(imported) else skipped = refused
        }
    }
}

// ---- Data (_data.dart, image_cache_setting.dart) ----

@Composable
internal fun DataSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var offered by remember { mutableStateOf<BackupDocument?>(null) }
    var problem by remember { mutableStateOf<BackupRead?>(null) }
    var copies by remember { mutableIntStateOf(0) }
    val takeBackup: (suspend () -> String?) -> Unit = { read ->
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { read() }.getOrNull() }
            when (val found = BackupRead.read(text)) {
                is BackupRead.Ready -> offered = found.document
                else -> problem = found
            }
        }
    }
    val choose = rememberBackupChooser(takeBackup)
    SayOnce(snackbar, problem?.let { backupProblem(it) }) { problem = null }
    SettingsPage(title, onBack, snackbar) { padding ->
        SettingsList(padding, view = Modifier.takesDroppedBackup(enabled = offered == null, onDropped = takeBackup)) {
            UnreadableFilesNotice(vm)
            NavigationRow(stringResource(Res.string.settings_downloads), icon = HomeIcons.DownloadOutlined) { onOpen(SettingsRoutes.DOWNLOADS) }
            NavigationRow(stringResource(Res.string.settings_offline), icon = SettingsIcons.OfflinePinOutlined) { onOpen(SettingsRoutes.OFFLINE) }
            ImageCacheRow()
            VideoCacheRow()
            NavigationRow(stringResource(Res.string.settings_import), stringResource(if (isDesktop) Res.string.settings_import_description_desktop else Res.string.settings_import_description), Icons.Outlined.AddCircle, chevron = false, onClick = choose)
            NavigationRow(stringResource(Res.string.settings_export), stringResource(Res.string.settings_export_description), Icons.AutoMirrored.Outlined.ExitToApp) {
                onOpen(SettingsRoutes.BACKUP)
            }
            val syncSummary = syncSummaryText(vm)
            NavigationRow(
                stringResource(Res.string.settings_sync),
                syncSummary ?: stringResource(Res.string.settings_sync_description),
                Icons.Outlined.Refresh,
                trailing = { SyncStatusBadge(vm) },
            ) {
                onOpen(SettingsRoutes.section(SettingsSection.SYNC.id))
            }
            LocalBackupRows(vm.graph, copies) { offered = it }
        }
    }
    RestoreDialog(offered, vm.graph, snackbar, onClose = { offered = null }) { copies++ }
}

/**
 * The app's latest automatic copies ([LocalBackups]), newest first, each
 * restored as a chosen backup is, after its preview; [revision] changes
 * when a restore made a new one.
 */
@Composable
private fun LocalBackupRows(graph: AppGraph, revision: Int, onOpened: (BackupDocument) -> Unit) {
    val scope = rememberCoroutineScope()
    val locale = currentLocale()
    val copies by produceState(emptyList<LocalBackup>(), revision) {
        value = LocalBackups.shown(runCatching { graph.localBackups.list() }.getOrDefault(emptyList()))
    }
    SettingsHeader(stringResource(Res.string.settings_local_backups), stringResource(Res.string.settings_local_backups_description))
    copies.forEach { copy ->
        val size = formatByteSize(copy.bytes)
        val kind = when (copy.kind) {
            LocalBackupKind.DAILY -> stringResource(Res.string.settings_local_backup_daily, size)
            LocalBackupKind.BEFORE_RESTORE -> stringResource(Res.string.settings_local_backup_before_restore, size)
        }
        NavigationRow(shortDateTime(copy.madeAt, locale), kind, chevron = false, action = stringResource(Res.string.settings_local_backup_restore)) {
            scope.launch { DeviceBackup(graph).open(copy)?.let(onOpened) }
        }
    }
}

/** The device's files that could not be read, while there are any: their notes or drafts show as empty, and changes to them are refused. */
@Composable
private fun UnreadableFilesNotice(vm: SettingsViewModel) {
    val unreadable by vm.graph.unreadableFiles.collectAsStateWithLifecycle()
    if (unreadable.isEmpty()) return
    Text(
        stringResource(Res.string.settings_unreadable_files, unreadable.sorted().joinToString()),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** How much the video cache holds, and a way to empty it; nothing where the platform keeps none. */
@Composable
private fun VideoCacheRow() {
    val cache = rememberVideoCache() ?: return
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val size by produceState<Long?>(null, revision) {
        value = withContext(Dispatchers.IO) { runCatching { cache.size() }.getOrNull() }
    }
    NavigationRow(
        stringResource(Res.string.settings_video_cache),
        size?.let { stringResource(Res.string.settings_video_cache_size, formatByteSize(it), formatByteSize(VideoCaching.MAX_BYTES)) },
        Icons.Outlined.Delete,
        chevron = false,
    ) { confirm = true }
    if (confirm) {
        ConfirmDialog(
            stringResource(Res.string.settings_video_cache_clear_question),
            stringResource(Res.string.settings_video_cache_clear_description),
            stringResource(Res.string.settings_image_cache_clear),
            stringResource(Res.string.settings_cancel),
            onDismiss = { confirm = false },
        ) {
            confirm = false
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { cache.clear() } }
                revision++
            }
        }
    }
}

/** How much the picture cache holds, and a way to empty it. */
@Composable
private fun ImageCacheRow() {
    val context = LocalPlatformContext.current
    val loader = remember(context) { SingletonImageLoader.get(context) }
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val size by produceState<Long?>(null, revision) {
        value = withContext(Dispatchers.IO) { runCatching { loader.diskCache?.size }.getOrNull() }
    }
    NavigationRow(
        stringResource(Res.string.settings_image_cache),
        size?.let { pluralStringResource(Res.plurals.settings_image_cache_size, ImageCacheAge.MAX_AGE_DAYS, formatByteSize(it), ImageCacheAge.MAX_AGE_DAYS) },
        Icons.Outlined.Delete,
        chevron = false,
    ) { confirm = true }
    if (confirm) {
        ConfirmDialog(
            stringResource(Res.string.settings_image_cache_clear_question),
            stringResource(Res.string.settings_image_cache_clear_description),
            stringResource(Res.string.settings_image_cache_clear),
            stringResource(Res.string.settings_cancel),
            onDismiss = { confirm = false },
        ) {
            confirm = false
            loader.memoryCache?.clear()
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { loader.diskCache?.clear() } }
                revision++
            }
        }
    }
}

// ---- Export (settings_export_screen.dart), at `backup` ----

/** XTA's export: the categories to put in the file, then the file, saved where the reader says. */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    val graph = LocalGraph.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var choice by remember { mutableStateOf(ExportChoice()) }
    var working by remember { mutableStateOf(false) }
    var exported by remember { mutableStateOf<String?>(null) }
    val save = rememberBackupSaver { name ->
        working = false
        exported = name
    }
    SayOnce(snackbar, exported?.let { stringResource(Res.string.settings_exported_to, it) }) { exported = null }
    fun change(next: ExportChoice) {
        // Members only mean something with the subscriptions and groups they join.
        choice = if (!next.subscriptions || !next.groups) next.copy(groupMembers = false) else next
    }
    SettingsPage(
        stringResource(Res.string.settings_export),
        onBack,
        snackbar,
        floating = {
            if (!choice.isEmpty && !working) {
                FloatingActionButton(onClick = {
                    working = true
                    scope.launch {
                        val text = withContext(Dispatchers.IO) { DeviceBackup(graph).export(choice) }
                        save(BackupExport.fileName(LocalDate.now()), text)
                    }
                }) { Icon(Icons.Outlined.Share, stringResource(Res.string.settings_export)) }
            }
        },
    ) { padding ->
        SettingsList(padding) {
            CheckRow(stringResource(Res.string.settings_export_settings), checked = choice.settings) { change(choice.copy(settings = it)) }
            CheckRow(stringResource(Res.string.settings_export_subscriptions), checked = choice.subscriptions) { change(choice.copy(subscriptions = it)) }
            CheckRow(stringResource(Res.string.settings_export_groups), checked = choice.groups) { change(choice.copy(groups = it)) }
            CheckRow(
                stringResource(Res.string.settings_export_group_members),
                checked = choice.groupMembers,
                enabled = choice.subscriptions && choice.groups,
            ) { change(choice.copy(groupMembers = it)) }
            CheckRow(stringResource(Res.string.settings_export_posts), stringResource(Res.string.settings_export_annotations), choice.savedPosts) {
                change(choice.copy(savedPosts = it))
            }
            CheckRow(stringResource(Res.string.settings_export_folders), checked = choice.savedFolders) { change(choice.copy(savedFolders = it)) }
            CheckRow(stringResource(Res.string.settings_export_likes), checked = choice.likedPosts) { change(choice.copy(likedPosts = it)) }
            CheckRow(stringResource(Res.string.settings_export_filters), checked = choice.filters) { change(choice.copy(filters = it)) }
            CheckRow(stringResource(Res.string.settings_export_read_positions), checked = choice.readPositions) { change(choice.copy(readPositions = it)) }
            CheckRow(stringResource(Res.string.settings_export_accounts), stringResource(Res.string.settings_export_accounts_details), choice.accounts) {
                change(choice.copy(accounts = it))
            }
            if (working) LoadingRow()
        }
    }
}

// ---- Sync (sync_screen.dart) ----

@Composable
internal fun SyncSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val syncState by vm.graph.webDavSyncState.state.collectAsStateWithLifecycle()
    val coordinator = vm.graph.webDavSync
    val syncing by coordinator.syncing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.graph.webDavSyncState.load() }

    val persistedUrl = settings[DataPrefs.webDavUrl]
    val persistedUsername = settings[DataPrefs.webDavUsername]
    val persistedPassword = settings[DataPrefs.webDavPassword]
    var seenUrl by rememberSaveable { mutableStateOf(persistedUrl) }
    var seenUsername by rememberSaveable { mutableStateOf(persistedUsername) }
    var seenPassword by remember { mutableStateOf(persistedPassword) }
    var url by rememberSaveable { mutableStateOf(persistedUrl) }
    var username by rememberSaveable { mutableStateOf(persistedUsername) }
    var password by remember { mutableStateOf(persistedPassword) }
    var passwordHidden by rememberSaveable { mutableStateOf(true) }
    var localBusy by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var probe by remember { mutableStateOf<WebDavProbe?>(null) }
    LaunchedEffect(persistedUrl, persistedUsername, persistedPassword) {
        var changed = false
        if (persistedUrl != seenUrl) {
            if (url.trim() == seenUrl) {
                url = persistedUrl
                changed = true
            }
            seenUrl = persistedUrl
        }
        if (persistedUsername != seenUsername) {
            if (username.trim() == seenUsername) {
                username = persistedUsername
                changed = true
            }
            seenUsername = persistedUsername
        }
        if (persistedPassword != seenPassword) {
            if (password == seenPassword) {
                password = persistedPassword
                changed = true
            }
            seenPassword = persistedPassword
        }
        if (changed) probe = null
    }
    var conflictOpen by remember { mutableStateOf(false) }
    var offered by remember { mutableStateOf<Pair<BackupDocument, WebDavResult?>?>(null) }
    var versions by remember { mutableStateOf<List<WebDavVersion>?>(null) }
    var message by remember { mutableStateOf<WebDavResult?>(null) }
    var smartNotice by remember { mutableStateOf<SmartSyncResult?>(null) }
    var savedNotice by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<BackupRead?>(null) }

    val trimmedUrl = url.trim()
    val trimmedUser = username.trim()
    val config = WebDavConfig(trimmedUrl, trimmedUser, password)
    val dirty = trimmedUrl != settings[DataPrefs.webDavUrl] ||
        trimmedUser != settings[DataPrefs.webDavUsername] ||
        password != settings[DataPrefs.webDavPassword]
    val nextcloudSuggestion = remember(trimmedUrl, trimmedUser) { WebDavConfig.nextcloudSuggestion(trimmedUrl, trimmedUser) }
    val busy = localBusy || syncing
    val locale = currentLocale()

    suspend fun saveCredentials() {
        withContext(NonCancellable) {
            vm.graph.settings.update {
                it.with(DataPrefs.webDavUrl, url.trim())
                    .with(DataPrefs.webDavUsername, username.trim())
                    .with(DataPrefs.webDavPassword, password)
            }
        }
    }

    fun act(action: suspend () -> WebDavResult?) {
        if (busy || testing) return
        localBusy = true
        scope.launch {
            val result = try {
                saveCredentials()
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                WebDavResult(WebDavOutcome.NETWORK_ERROR)
            } finally {
                localBusy = false
            }
            if (result != null) message = result
        }
    }

    fun runSmartSync() {
        if (busy || testing) return
        localBusy = true
        scope.launch {
            val outcome = try {
                saveCredentials()
                coordinator.syncNow(config, settings[DataPrefs.webDavIncludeAccounts])
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                SmartSyncResult.Failed(WebDavResult(WebDavOutcome.NETWORK_ERROR))
            } finally {
                localBusy = false
            }
            when (outcome) {
                is SmartSyncResult.Failed -> {
                    if (outcome.backupProblem != null) problem = outcome.backupProblem else message = outcome.result
                }
                else -> smartNotice = outcome
            }
        }
    }

    suspend fun offer(result: WebDavResult, acknowledge: Boolean) {
        when (val read = BackupRead.read(result.body)) {
            is BackupRead.Ready -> offered = read.document to result.takeIf { acknowledge }
            else -> problem = read
        }
    }

    SayOnce(snackbar, message?.let { webDavMessage(it) }) { message = null }
    SayOnce(snackbar, smartNotice?.let { smartSyncMessage(it) }) { smartNotice = null }
    SayOnce(snackbar, if (savedNotice) stringResource(Res.string.settings_saved) else null) { savedNotice = false }
    SayOnce(snackbar, problem?.let { backupProblem(it) }) { problem = null }

    SettingsPage(title, onBack, snackbar) { padding ->
        SettingsList(padding) {
            val last = XtaTime.parse(settings[DataPrefs.webDavLastSyncAt]) ?: XtaTime.parse(syncState.lastSuccessAt)
            SyncStatusCard(busy = busy, lastSynced = last, state = syncState, host = config.address?.host, locale = locale)

            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = FormSpacing) {
                Text(stringResource(Res.string.settings_sync_nextcloud_tip), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; probe = null },
                    label = { Text(stringResource(Res.string.settings_sync_url)) },
                    placeholder = { Text(stringResource(Res.string.settings_sync_url_hint)) },
                    supportingText = if (config.resolvesFolderToDefaultFile && config.address != null) {
                        { Text(stringResource(Res.string.settings_sync_resolved_url, config.address.toString())) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (nextcloudSuggestion != null) {
                    AssistChip(
                        onClick = { url = nextcloudSuggestion; probe = null },
                        label = { Text(stringResource(Res.string.settings_sync_nextcloud_fill)) },
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; probe = null },
                    label = { Text(stringResource(Res.string.settings_sync_username)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; probe = null },
                    label = { Text(stringResource(Res.string.settings_sync_password)) },
                    singleLine = true,
                    visualTransformation = if (passwordHidden) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    trailingIcon = {
                        TextButton(onClick = { passwordHidden = !passwordHidden }) {
                            Text(stringResource(if (passwordHidden) Res.string.settings_show else Res.string.settings_hide))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (busy || testing) return@OutlinedButton
                            testing = true
                            probe = null
                            scope.launch {
                                try {
                                    saveCredentials()
                                    probe = coordinator.testConnection(config)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    probe = WebDavProbe(WebDavResult(WebDavOutcome.NETWORK_ERROR))
                                } finally {
                                    testing = false
                                }
                            }
                        },
                        enabled = !busy && !testing,
                    ) { Text(stringResource(Res.string.settings_sync_test)) }
                    TextButton(
                        onClick = {
                            scope.launch {
                                saveCredentials()
                                savedNotice = true
                            }
                        },
                        enabled = dirty && !busy && !testing,
                    ) { Text(stringResource(Res.string.settings_save)) }
                }
                if (testing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(stringResource(Res.string.settings_sync_testing), style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    probe?.let { tested ->
                        val (text, color) = when {
                            tested.notBackupDocument -> stringResource(Res.string.settings_sync_test_not_backup) to MaterialTheme.colorScheme.error
                            tested.isSuccess && tested.remoteFound -> {
                                val label = tested.remoteExportedAt?.let {
                                    stringResource(Res.string.settings_sync_test_found, shortDateTime(it, locale))
                                } ?: stringResource(Res.string.settings_sync_test_found_plain)
                                label to MaterialTheme.colorScheme.primary
                            }
                            tested.isSuccess -> stringResource(Res.string.settings_sync_test_ready) to MaterialTheme.colorScheme.primary
                            else -> webDavMessage(tested.result) to MaterialTheme.colorScheme.error
                        }
                        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
                    }
                }
            }

            SwitchRow(
                stringResource(Res.string.settings_sync_auto),
                stringResource(Res.string.settings_sync_auto_description),
                syncState.autoSync,
            ) { enabled ->
                scope.launch {
                    if (enabled && dirty) saveCredentials()
                    coordinator.setAutoSync(enabled)
                }
            }
            SwitchRow(
                stringResource(Res.string.settings_sync_include_accounts),
                stringResource(Res.string.settings_sync_include_accounts_description),
                settings[DataPrefs.webDavIncludeAccounts],
            ) { vm.set(DataPrefs.webDavIncludeAccounts, it) }

            if (busy) {
                LoadingRow()
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { runSmartSync() },
                        enabled = !testing,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(Res.string.settings_sync_now)) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                act {
                                    val result = coordinator.uploadOnly(config, settings[DataPrefs.webDavIncludeAccounts])
                                    if (result.outcome == WebDavOutcome.CONFLICT) {
                                        conflictOpen = true
                                        null
                                    } else {
                                        result
                                    }
                                }
                            },
                            enabled = !testing,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(Res.string.settings_sync_upload)) }
                        TextButton(
                            onClick = {
                                act {
                                    val result = coordinator.download(config)
                                    if (result.isSuccess) {
                                        offer(result, acknowledge = true)
                                        null
                                    } else {
                                        result
                                    }
                                }
                            },
                            enabled = !testing,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(Res.string.settings_sync_download)) }
                    }
                }
            }
            TextButton(
                onClick = {
                    act {
                        val current = coordinator.download(config)
                        if (current.isSuccess) {
                            versions = withContext(Dispatchers.Default) { WebDavSync.versionsIn(current.body) }
                            null
                        } else {
                            current
                        }
                    }
                },
                enabled = !busy && !testing,
                modifier = Modifier.padding(horizontal = 8.dp),
            ) { Text(stringResource(Res.string.settings_sync_history)) }

            if (syncState.history.isNotEmpty()) {
                SettingsHeader(stringResource(Res.string.settings_sync_activity))
                syncState.history.forEach { entry ->
                    SyncActivityRow(entry, locale)
                }
            }
        }
    }

    if (conflictOpen) {
        AlertDialog(
            onDismissRequest = { conflictOpen = false },
            title = { Text(stringResource(Res.string.settings_sync_conflict_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.settings_sync_conflict_body))
                    TextButton(
                        onClick = {
                            conflictOpen = false
                            act {
                                val result = coordinator.download(config)
                                if (result.isSuccess) {
                                    offer(result, acknowledge = true)
                                    null
                                } else {
                                    result
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(Res.string.settings_sync_download)) }
                    TextButton(
                        onClick = {
                            conflictOpen = false
                            act { coordinator.uploadOnly(config, settings[DataPrefs.webDavIncludeAccounts], force = true) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(Res.string.settings_sync_conflict_overwrite), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    conflictOpen = false
                    runSmartSync()
                }) { Text(stringResource(Res.string.settings_sync_conflict_merge)) }
            },
            dismissButton = {
                TextButton(onClick = { conflictOpen = false }) { Text(stringResource(Res.string.settings_cancel)) }
            },
        )
    }

    versions?.let { list ->
        AlertDialog(
            onDismissRequest = { versions = null },
            title = { Text(stringResource(Res.string.settings_sync_history)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (list.isEmpty()) Text(stringResource(Res.string.settings_no_results), modifier = Modifier.padding(16.dp))
                    list.forEach { version ->
                        val at = XtaTime.parse(version.at)
                        TextButton(onClick = {
                            versions = null
                            act {
                                val result = coordinator.downloadVersion(config, version)
                                if (result.isSuccess) {
                                    offer(result, acknowledge = false)
                                    null
                                } else {
                                    result
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(at?.let { shortDateTime(it, locale) } ?: version.at) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { versions = null }) { Text(stringResource(Res.string.settings_cancel)) } },
        )
    }

    val downloaded = offered?.second
    RestoreDialog(offered?.first, vm.graph, snackbar, onClose = { offered = null }) {
        // Only a confirmed restore becomes the baseline the next upload is checked against, and updates sync telemetry.
        coordinator.recordRestore(config, downloaded)
    }
}

/**
 * Compact live sync indicator shown on Settings › Data and the main Settings list once WebDAV is configured.
 * [spoken] where no line beside it says the same ([syncSummaryText]): a screen reader then hears that line from the mark.
 */
@Composable
internal fun SyncStatusBadge(vm: SettingsViewModel, size: Dp = 18.dp, spoken: Boolean = false) {
    val said = if (spoken) syncSummaryText(vm) else null
    val settings by vm.settings.collectAsStateWithLifecycle()
    val syncState by vm.graph.webDavSyncState.state.collectAsStateWithLifecycle()
    val syncing by vm.graph.webDavSync.syncing.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.graph.webDavSyncState.load() }
    val configured = WebDavConfig(
        settings[DataPrefs.webDavUrl],
        settings[DataPrefs.webDavUsername],
        settings[DataPrefs.webDavPassword],
    ).let { it.isComplete && it.address != null }
    if (!configured) return
    val last = XtaTime.parse(settings[DataPrefs.webDavLastSyncAt]) ?: XtaTime.parse(syncState.lastSuccessAt)
    val failed = !syncing && syncState.lastAction == WebDavSyncAction.FAILED && syncState.lastError != null
    when {
        syncing -> CircularProgressIndicator(Modifier.size(size).semantics { said?.let { contentDescription = it } }, strokeWidth = 2.dp)
        failed -> Icon(Icons.Outlined.Warning, said, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(size))
        last != null -> Icon(Icons.Outlined.CheckCircle, said, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size))
    }
}

/** One-line live sync status summary for Settings rows when WebDAV is configured; null when not configured. */
@Composable
internal fun syncSummaryText(vm: SettingsViewModel): String? {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val syncState by vm.graph.webDavSyncState.state.collectAsStateWithLifecycle()
    val syncing by vm.graph.webDavSync.syncing.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.graph.webDavSyncState.load() }
    val configured = WebDavConfig(
        settings[DataPrefs.webDavUrl],
        settings[DataPrefs.webDavUsername],
        settings[DataPrefs.webDavPassword],
    ).let { it.isComplete && it.address != null }
    if (!configured) return null
    val locale = currentLocale()
    if (syncing) return stringResource(Res.string.settings_sync_syncing)
    if (syncState.lastAction == WebDavSyncAction.FAILED && syncState.lastError != null) {
        return stringResource(Res.string.settings_sync_failed_short, webDavMessage(WebDavResult(syncState.lastError!!, detail = syncState.lastDetail)))
    }
    val last = XtaTime.parse(settings[DataPrefs.webDavLastSyncAt]) ?: XtaTime.parse(syncState.lastSuccessAt)
    if (last != null) {
        val base = stringResource(Res.string.settings_sync_last, shortDateTime(last, locale))
        return if (syncState.autoSync) "$base · ${stringResource(Res.string.settings_sync_auto_on)}" else base
    }
    return stringResource(Res.string.settings_sync_never)
}

@Composable
private fun SyncStatusCard(
    busy: Boolean,
    lastSynced: Instant?,
    state: WebDavSyncState,
    host: String?,
    locale: Locale,
) {
    val failed = !busy && state.lastAction == WebDavSyncAction.FAILED && state.lastError != null
    // The hairline makes it a card in every theme, as the account health card: Light and Lights out have no tonal lift.
    Surface(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, edgeColor()),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                busy -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                failed -> Icon(Icons.Outlined.Warning, null, tint = MaterialTheme.colorScheme.error)
                lastSynced != null -> Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                else -> Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    when {
                        busy -> stringResource(Res.string.settings_sync_syncing)
                        lastSynced != null -> stringResource(Res.string.settings_sync_last, shortDateTime(lastSynced, locale))
                        else -> stringResource(Res.string.settings_sync_never)
                    },
                    style = MaterialTheme.typography.titleSmall,
                )
                val subtitle = when {
                    busy -> null
                    failed -> webDavMessage(WebDavResult(state.lastError!!, detail = state.lastDetail))
                    state.lastAction != null -> syncActionLabel(state.lastAction!!)
                    else -> null
                }
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val metaParts = buildList {
                    if (!host.isNullOrBlank()) add(host)
                    if (state.autoSync) add(stringResource(Res.string.settings_sync_auto_on))
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val subs = state.lastSubscriptions
                val groups = state.lastGroups
                val saved = state.lastSavedPosts
                val bytes = state.lastBytes
                if (subs != null && groups != null && saved != null && bytes != null) {
                    Text(
                        readTogether(
                            listOf(
                                pluralStringResource(Res.plurals.settings_sync_summary_follows, subs, subs),
                                pluralStringResource(Res.plurals.settings_sync_summary_groups, groups, groups),
                                pluralStringResource(Res.plurals.settings_sync_summary_saved, saved, saved),
                                formatByteSize(bytes),
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncActivityRow(entry: WebDavSyncLogEntry, locale: Locale) {
    val failed = entry.action == WebDavSyncAction.FAILED
    val whenText = XtaTime.parse(entry.at)?.let { shortDateTime(it, locale) } ?: entry.at
    val label = if (failed && entry.error != null) {
        webDavMessage(WebDavResult(entry.error!!, detail = entry.detail))
    } else {
        syncActionLabel(entry.action)
    }
    val details = buildList {
        add(whenText)
        entry.bytes?.let { add(formatByteSize(it)) }
    }.joinToString(" · ")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            if (failed) Icons.Outlined.Warning else Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun syncActionLabel(action: WebDavSyncAction): String = when (action) {
    WebDavSyncAction.UP_TO_DATE -> stringResource(Res.string.settings_sync_up_to_date)
    WebDavSyncAction.MERGED -> stringResource(Res.string.settings_sync_merged)
    WebDavSyncAction.UPLOADED -> stringResource(Res.string.settings_sync_uploaded)
    WebDavSyncAction.DOWNLOADED -> stringResource(Res.string.settings_sync_downloaded)
    WebDavSyncAction.FAILED -> stringResource(Res.string.settings_sync_server_error)
}

@Composable
private fun smartSyncMessage(result: SmartSyncResult): String = when (result) {
    SmartSyncResult.UpToDate -> stringResource(Res.string.settings_sync_up_to_date)
    SmartSyncResult.Uploaded -> stringResource(Res.string.settings_sync_uploaded)
    SmartSyncResult.Downloaded -> stringResource(Res.string.settings_sync_downloaded)
    SmartSyncResult.Merged -> stringResource(Res.string.settings_sync_merged)
    is SmartSyncResult.Failed -> webDavMessage(result.result)
}

/** What the reader is told a sync or a test of the server came to. */
internal val WebDavOutcome.said: StringResource
    get() = when (this) {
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

@Composable
private fun webDavMessage(result: WebDavResult): String {
    val text = stringResource(result.outcome.said)
    val detail = result.detail?.takeIf { !result.isSuccess && it.isNotEmpty() }
    return if (detail == null) text else stringResource(Res.string.pattern_label_count, text, detail)
}

// ---- Diagnostics (diagnostics_screen.dart) ----

@Composable
internal fun DiagnosticsSettings(title: String, vm: SettingsViewModel, onBack: () -> Unit) {
    val graph = vm.graph
    val session by vm.session.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val copyText = rememberCopyText()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val locale = currentLocale()
    var revision by remember { mutableIntStateOf(0) }
    val crashes by produceState(emptyList<CrashReport>(), revision) { value = withContext(Dispatchers.IO) { graph.crashReports.list() } }
    // Only the Android app runs the watchdog, as only XTA's Android app does.
    val stalls by produceState<String?>(null, revision) {
        value = withContext(Dispatchers.IO) { MainThreadStalls.summary(graph.mainThreadStallFile.takeUnless { isDesktop }) }
    }
    val report = remember(session.accounts, settings, crashes, stalls, revision) {
        DiagnosticsReport.of(
            graph.version,
            session.accounts,
            graph.client.endpoints,
            graph.client.rateLimits,
            settings,
            crashes.size,
            Instant.now(),
            health = graph.accountHealth,
            operations = graph.client.reads.snapshot(),
            mainThreadStalls = stalls,
        )
    }
    var readsShown by rememberSaveable { mutableStateOf(false) }
    val copied = stringResource(Res.string.settings_diagnostics_copied)
    SettingsPage(
        title,
        onBack,
        snackbar,
        actions = {
            IconTip(stringResource(Res.string.home_refresh)) { IconButton(onClick = { revision++ }) { Icon(Icons.Outlined.Refresh, stringResource(Res.string.home_refresh)) } }
            IconTip(stringResource(Res.string.settings_diagnostics_copy)) { IconButton(onClick = {
                copyText((listOf(report.toPlainText()) + crashes.map { it.text }).joinToString("\n\n"))
                scope.launch { snackbar.showSnackbar(copied) }
            }) { Icon(PostIcons.ContentCopy, stringResource(Res.string.settings_diagnostics_copy)) } }
        },
    ) { padding ->
        SettingsList(padding) {
            RecentReads(report.operations, readsShown) { readsShown = !readsShown }
            SettingsHeader(stringResource(Res.string.settings_account))
            if (report.accounts.isEmpty()) InfoRow(stringResource(Res.string.settings_diagnostics_no_accounts), icon = Icons.Outlined.Info)
            report.accounts.forEach { account -> AccountHealthRow(account, locale) }
            SettingsHeader(stringResource(Res.string.settings_diagnostics_endpoints))
            InfoRow(
                report.registryFetchedAt?.let { stringResource(Res.string.settings_diagnostics_checked, shortDateTime(it, locale)) }
                    ?: stringResource(Res.string.settings_diagnostics_never_checked),
                if (report.registryEnabled) null else stringResource(Res.string.settings_disabled),
                Icons.Outlined.Refresh,
            )
            report.endpoints.forEach { endpoint ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(endpoint.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (endpoint.overridden) "${endpoint.queryId} · ${stringResource(Res.string.settings_diagnostics_updated)}" else endpoint.queryId,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(endpoint.host, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SettingsHeader(stringResource(Res.string.settings_crash_title))
            if (crashes.isEmpty()) InfoRow(stringResource(Res.string.settings_crash_none), icon = Icons.Outlined.CheckCircle)
            crashes.forEach { crash ->
                NavigationRow(
                    shortDateTime(crash.at, locale),
                    crash.text.lineSequence().dropWhile { it != "```" }.drop(1).firstOrNull(),
                    Icons.Outlined.Warning,
                    chevron = false,
                ) {
                    copyText(crash.text)
                    scope.launch { snackbar.showSnackbar(copied) }
                }
            }
        }
    }
}

/** XTA's "Recent read operations" fold: the reads asked of X lately, one line each, to select and copy. */
@Composable
private fun RecentReads(lines: List<String>, shown: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).foldToggle(shown, onToggle).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.settings_diagnostics_recent_reads), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(if (shown) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (shown) {
        SelectionContainer(Modifier.pointerOnlyFocus()) {
            Text(lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(16.dp))
        }
    }
}

/** An account as XTA's diagnostics show it: working, or its sign-in resting until when and the endpoints X limits it on. */
@Composable
private fun AccountHealthRow(account: AccountDiagnostics, locale: Locale) {
    val problems = listOfNotNull(
        account.signInBrokenUntil?.let { stringResource(Res.string.settings_diagnostics_sign_in_broken, shortDateTime(it, locale)) },
        account.lockedUntil?.let { stringResource(Res.string.settings_diagnostics_locked, shortDateTime(it, locale)) },
        account.pausedUntil?.let { stringResource(Res.string.settings_diagnostics_paused, shortDateTime(it, locale)) },
        account.rateLimited.size.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.settings_diagnostics_rate_limited, it, it) },
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (account.isHealthy) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
            null,
            tint = if (account.isHealthy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(account.screenName?.let { "@$it" } ?: stringResource(Res.string.settings_account), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (problems.isEmpty()) stringResource(Res.string.settings_diagnostics_ok) else problems.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
