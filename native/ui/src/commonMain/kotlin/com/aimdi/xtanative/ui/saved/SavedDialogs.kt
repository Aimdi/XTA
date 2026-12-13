package com.aimdi.xtanative.ui.saved

import androidx.compose.foundation.selection.toggleable
import com.aimdi.xtanative.ui.common.BulkPace
import com.aimdi.xtanative.ui.common.destructiveTextColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.x.model.XConversation
import com.aimdi.xtanative.store.saved.SavedFolder
import com.aimdi.xtanative.store.saved.SavedPost
import com.aimdi.xtanative.ui.common.ConfirmDialog
import com.aimdi.xtanative.ui.common.KeyedSheet
import com.aimdi.xtanative.ui.common.LocalSheetCloser
import com.aimdi.xtanative.ui.common.LocalXClient
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.dialogDefault
import com.aimdi.xtanative.ui.common.rememberSheetState
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.cancel
import com.aimdi.xtanative.ui.generated.resources.close
import com.aimdi.xtanative.ui.generated.resources.pattern_label_count
import com.aimdi.xtanative.ui.generated.resources.saved_auto_download
import com.aimdi.xtanative.ui.generated.resources.saved_auto_download_description
import com.aimdi.xtanative.ui.generated.resources.saved_checking
import com.aimdi.xtanative.ui.generated.resources.saved_create
import com.aimdi.xtanative.ui.generated.resources.saved_delete
import com.aimdi.xtanative.ui.generated.resources.saved_delete_folder
import com.aimdi.xtanative.ui.generated.resources.saved_delete_folder_description
import com.aimdi.xtanative.ui.generated.resources.saved_delete_selected
import com.aimdi.xtanative.ui.generated.resources.saved_delete_selected_title
import com.aimdi.xtanative.ui.generated.resources.saved_deleted_found
import com.aimdi.xtanative.ui.generated.resources.saved_edit_folder
import com.aimdi.xtanative.ui.generated.resources.saved_find_deleted
import com.aimdi.xtanative.ui.generated.resources.saved_folder_name
import com.aimdi.xtanative.ui.generated.resources.saved_manage_folders
import com.aimdi.xtanative.ui.generated.resources.saved_new_folder
import com.aimdi.xtanative.ui.generated.resources.saved_none_deleted
import com.aimdi.xtanative.ui.generated.resources.saved_rename
import com.aimdi.xtanative.ui.generated.resources.saved_export_folder
import com.aimdi.xtanative.ui.generated.resources.posts_export_html
import com.aimdi.xtanative.ui.generated.resources.posts_export_markdown
import com.aimdi.xtanative.ui.subscriptions.ExportIcons
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import com.aimdi.xtanative.ui.generated.resources.saved_save
import com.aimdi.xtanative.ui.generated.resources.saved_some_unchecked
import com.aimdi.xtanative.ui.generated.resources.saved_tab_unfiled
import com.aimdi.xtanative.ui.home.rememberSheetList
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.pluginstore.LocalPlugins
import com.aimdi.xtanative.ui.theme.xSwitchColors
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A new folder, or [existing] renamed (folder_picker.dart): its name,
 * whether filing a post in it downloads its pictures, and the switch a
 * running plugin adds (sending what is filed there to the reader's own
 * server), offered only where one does. [onDone]'s `upload` is null when no
 * switch was offered: the folder keeps the one it has.
 */
@Composable
fun FolderDialog(existing: SavedFolder?, onDismiss: () -> Unit, onDone: (name: String, autoDownload: Boolean, upload: Boolean?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var autoDownload by rememberSaveable { mutableStateOf(existing?.autoDownload ?: false) }
    var upload by rememberSaveable { mutableStateOf(existing?.autoUpload ?: false) }
    val options = rememberFolderOptions()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = { if (name.isNotBlank()) onDone(name.trim(), autoDownload, upload.takeIf { options.isNotEmpty() }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) Res.string.saved_new_folder else Res.string.saved_edit_folder)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.saved_folder_name)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                FolderSwitch(stringResource(Res.string.saved_auto_download), stringResource(Res.string.saved_auto_download_description), autoDownload) { autoDownload = it }
                if (options.isNotEmpty()) {
                    FolderUploadSwitch(options, upload) { on -> upload = on }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = name.isNotBlank()) {
                Text(stringResource(if (existing == null) Res.string.saved_create else Res.string.saved_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** The folder upload options running plugins add, in the reader's language; empty while none does. */
@Composable
private fun rememberFolderOptions(): List<FolderOptionText> {
    val plugins = LocalPlugins.current
    val running by plugins.running.collectAsStateWithLifecycle()
    val language = currentLanguage()
    return remember(running, language) {
        plugins.folderOptions(running).mapNotNull { option ->
            runCatching { FolderOptionText(option.title(language), option.description(language)) }.getOrNull()
        }
    }
}

private class FolderOptionText(val title: String, val description: String)

/** Upload switch covering one or more running folder-upload plugins (such as Immich and Ente) without concatenating localized text. */
@Composable
private fun FolderUploadSwitch(options: List<FolderOptionText>, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            options.forEachIndexed { index, option ->
                Text(
                    option.title,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = if (index == 0) Modifier else Modifier.padding(top = 6.dp),
                )
                Text(option.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, colors = xSwitchColors())
    }
}

/** A switch of the folder dialog: the whole row turns it, [description] says what it does. */
@Composable
private fun FolderSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, colors = xSwitchColors())
    }
}

/** Deleting a folder moves its posts to Unfiled. */
@Composable
fun DeleteFolderDialog(onDismiss: () -> Unit, onDelete: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.saved_delete_folder),
        text = stringResource(Res.string.saved_delete_folder_description),
        confirm = stringResource(Res.string.saved_delete),
        destructive = true,
        onDismiss = onDismiss,
        onConfirm = onDelete,
    )
}

/** What a long press on a folder's chip offers: rename it, delete it, export it, or manage every folder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FolderMenuSheet(onRename: () -> Unit, onDelete: () -> Unit, onManage: () -> Unit, onExport: () -> Unit, onDismiss: () -> Unit) {
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            SheetRow(Icons.Filled.Edit, stringResource(Res.string.saved_rename), onRename)
            SheetRow(Icons.Filled.Delete, stringResource(Res.string.saved_delete), onDelete)
            SheetRow(GroupIcons.FileDownloadOutlined, stringResource(Res.string.saved_export_folder), onExport)
            SheetRow(SavedIcons.Folder, stringResource(Res.string.saved_manage_folders), onManage)
        }
    }
}

@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(role = Role.Button, onClick = LocalSheetCloser.current.closing(onClick)).padding(horizontal = 8.dp),
    )
}

/** The kind of file a folder's export writes: Markdown for a notes app, or a page to print. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportFormatSheet(onDismiss: () -> Unit, onPick: (ExportFormat) -> Unit) {
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            SheetRow(GroupIcons.FileDownloadOutlined, stringResource(Res.string.posts_export_markdown)) { onPick(ExportFormat.MARKDOWN) }
            SheetRow(ExportIcons.PrintOutlined, stringResource(Res.string.posts_export_html)) { onPick(ExportFormat.HTML) }
        }
    }
}

/** Where the selected posts go: out of every folder, or into one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveSheet(folders: List<SavedFolder>, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        LazyColumn(Modifier.padding(bottom = 16.dp), state = rememberSheetList()) {
            item(key = "unfiled") { SheetRow(SavedIcons.NoFolder, stringResource(Res.string.saved_tab_unfiled)) { onPick(null) } }
            items(folders, key = { it.id }) { folder -> SheetRow(SavedIcons.Folder, folder.name) { onPick(folder.id) } }
        }
    }
}

/** Removing the selected posts from the device asks first, saying how many. */
@Composable
internal fun RemoveSelectedDialog(count: Int, onDismiss: () -> Unit, onRemove: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.saved_delete_selected_title),
        text = pluralStringResource(Res.plurals.saved_delete_selected, count, count),
        confirm = stringResource(Res.string.saved_delete),
        destructive = true,
        onDismiss = onDismiss,
        onConfirm = onRemove,
    )
}

/**
 * Find deleted posts (saved_cleanup.dart): each saved X post is read again,
 * gently, and those X no longer has are listed to remove; a rate limit stops
 * the scan, keeping what it did not reach.
 */
@Composable
internal fun CleanupDialog(posts: List<SavedPost>, onDismiss: () -> Unit) {
    val keeper = LocalKeeper.current
    val client = LocalXClient.current
    val items = remember { posts.toList() }
    var scan by remember { mutableStateOf(CleanupScan(items.size)) }
    LaunchedEffect(items) {
        for (post in items) {
            val check = SavedCleanup.check(post) { id -> XConversation.of(client.conversation(id), id) }
            scan = scan.after(post, check)
            if (scan.done) break
            if (SavedCleanup.isXPost(post)) BulkPace.pause()
        }
        if (!scan.done) scan = scan.finished()
    }
    val done = scan.done
    // Esc or a click beside it closes it as Cancel does: a scan still running stops, and nothing is removed.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.saved_find_deleted)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!done) {
                    LinearProgressIndicator(progress = { scan.fraction }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.size(16.dp))
                    Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.saved_checking), "${scan.checked} / ${scan.total}"))
                } else {
                    Text(stringResource(if (scan.broken.isEmpty()) Res.string.saved_none_deleted else Res.string.saved_deleted_found))
                    scan.broken.forEach { post ->
                        TipText(SavedCleanup.label(post), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.heightIn(min = 32.dp).padding(top = 8.dp))
                    }
                    if (scan.unreachable > 0) {
                        Text(
                            stringResource(Res.string.saved_some_unchecked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (done && scan.broken.isNotEmpty()) {
                TextButton(onClick = {
                    val ids = scan.broken.map { it.id }
                    keeper.keep { SavedUndo.offer(keeper.saved.removeTaking(ids), keeper.saved::putBack) }
                    onDismiss()
                }, colors = destructiveTextColors()) { Text(stringResource(Res.string.pattern_label_count, stringResource(Res.string.saved_delete), "${scan.broken.size}")) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(if (done) Res.string.close else Res.string.cancel)) }
            }
        },
        dismissButton = if (done && scan.broken.isNotEmpty()) {
            { TextButton(onClick = onDismiss, modifier = Modifier.dialogDefault()) { Text(stringResource(Res.string.cancel)) } }
        } else {
            null
        },
    )
}
