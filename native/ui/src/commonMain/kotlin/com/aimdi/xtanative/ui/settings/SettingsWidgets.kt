package com.aimdi.xtanative.ui.settings

import androidx.compose.material3.ButtonDefaults
import com.aimdi.xtanative.ui.common.destructiveTextColors
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.aimdi.xtanative.ui.common.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.dialogDefault
import com.aimdi.xtanative.ui.home.verticalScrollByKeys
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.ui.common.ColumnScrollbar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.ReadingColumn
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.settings_back
import com.aimdi.xtanative.ui.generated.resources.settings_cancel
import com.aimdi.xtanative.ui.generated.resources.settings_save
import com.aimdi.xtanative.ui.theme.xSwitchColors
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch

/** A settings page: its title, Back, and what it holds, on the page's own background, no wider than [SETTINGS_MAX_WIDTH]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { if (snackbar != null) SnackbarHost(snackbar) },
        floatingActionButton = floating,
        topBar = {
            ColumnTopAppBar(
                title = { TipText(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    TopBarBack(onBack, stringResource(Res.string.settings_back))
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                column = SETTINGS_MAX_WIDTH,
            )
        },
    ) { padding ->
        // A desktop window or a tablet: the rows stay a readable column, not a line across the screen.
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = SETTINGS_MAX_WIDTH).fillMaxSize()) {
                content(padding)
            }
        }
    }
}

/** The widest a settings page grows: the reading column, as XTA's settings (kSettingsContentWidth) and the plugin store. */
internal val SETTINGS_MAX_WIDTH = ReadingColumn.MAX_WIDTH.dp

/** The rows of a page, scrolling by [scroll], with the desktop's scrollbar; [view] is on what they scroll in. */
@Composable
internal fun SettingsList(
    padding: PaddingValues,
    scroll: ScrollState = rememberScrollState(),
    view: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(padding)) {
        Column(Modifier.fillMaxSize().then(view).verticalScrollByKeys(scroll).padding(bottom = 24.dp), content = content)
        ColumnScrollbar(scroll, Modifier.align(Alignment.TopEnd))
    }
}

/** A group's heading, a small grey label on the page, and what it is about. */
@Composable
internal fun SettingsHeader(title: String?, description: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)) {
        if (title != null) Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        if (description != null) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/**
 * The row the settings search opened the page for stands out and scrolls
 * into view, as XTA's SettingsControlTarget does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.focusedSetting(focused: Boolean): Modifier {
    if (!focused) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) { requester.bringIntoView() }
    return bringIntoViewRequester(requester).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
}

@Composable
private fun RowText(title: String, description: String?, enabled: Boolean, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!description.isNullOrEmpty()) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A switch, as XTA's PrefSwitch: the whole row toggles it. */
@Composable
internal fun SwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    focused: Boolean = false,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().focusedSetting(focused)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, description, enabled, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null, colors = xSwitchColors(), enabled = enabled)
    }
}

/** A check box row, as XTA's PrefCheckbox. */
@Composable
internal fun CheckRow(title: String, description: String? = null, checked: Boolean, enabled: Boolean = true, focused: Boolean = false, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().focusedSetting(focused)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, description, enabled, Modifier.weight(1f).padding(end = 12.dp))
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A row that opens something: a section, a screen, a dialog. */
@Composable
internal fun NavigationRow(
    title: String,
    description: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    chevron: Boolean = true,
    destructive: Boolean = false,
    focused: Boolean = false,
    action: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).focusedSetting(focused).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    destructive -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
            if (!description.isNullOrEmpty()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp))
        if (chevron) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A row that only says something: laid out as [NavigationRow], with nothing to press, so no ripple and no stop for the keys. */
@Composable
internal fun InfoRow(title: String, description: String? = null, icon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!description.isNullOrEmpty()) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A line of information: a title and its value. */
@Composable
internal fun ValueRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A choice among a few values, as XTA's PrefDropdown: the row shows the one
 * chosen and opens the list, on the desktop as a drop-down under the value
 * ([ChoiceDropdown]) whose filter matches each option's [terms] (its label
 * where there are none), the focus going back to the row once it closes.
 */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    description: String? = null,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    enabled: Boolean = true,
    focused: Boolean = false,
    terms: (@Composable (T) -> List<String>)? = null,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val close = {
        open = false
        scope.launch {
            withFrameNanos {}
            withFrameNanos {}
            runCatching { row.requestFocus() }
        }
    }
    Row(
        Modifier.fillMaxWidth().focusedSetting(focused).focusRequester(row).clickable(enabled = enabled, role = Role.DropdownList) { open = true }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, description, enabled, Modifier.weight(1f).padding(end = 12.dp))
        if (isDesktop) {
            Box {
                DropdownValue(label(selected), enabled)
                if (open) {
                    val labels = options.map { label(it) }
                    val names = options.mapIndexed { at, option -> terms?.invoke(option) ?: listOf(labels[at]) }
                    ChoiceDropdown(options, selected, labels, names, onDismiss = { close() }) { choice ->
                        close()
                        onSelect(choice)
                    }
                }
            }
        } else {
            Text(label(selected), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
    if (open && !isDesktop) {
        ChoiceDialog(title, options, selected, label, onDismiss = { open = false }) { choice ->
            open = false
            onSelect(choice)
        }
    }
}

/** A row whose [value] opens a choice of its own ([onClick]: several picked in a dialog), drawn as a [ChoiceRow] is. */
@Composable
internal fun PickerRow(title: String, description: String? = null, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, description, enabled, Modifier.weight(1f).padding(end = 12.dp))
        if (isDesktop) {
            DropdownValue(value, enabled)
        } else {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
        }
    }
}

/**
 * The value a [ChoiceRow] shows on the desktop, as a desktop's drop-down
 * list does: in an outlined box, with its arrow, so it reads as a choice to
 * open rather than a link.
 */
@Composable
private fun DropdownValue(value: String, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val text = if (enabled) colors.onSurface else colors.onSurfaceVariant
    Row(
        Modifier.border(1.dp, colors.outline, RoundedCornerShape(8.dp)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = MaterialTheme.typography.bodyMedium, color = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
        Icon(Icons.Filled.ArrowDropDown, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** A text the reader types in a dialog, saved only with Save, as XTA's PrefDialogButton. */
@Composable
internal fun TextFieldDialog(
    title: String,
    initial: String,
    hint: String? = null,
    secret: Boolean = false,
    url: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    // The field has the keys as the dialog opens, its cursor after what is there, so typing goes on from it.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val text = field.text
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                placeholder = hint?.let { { Text(it) } },
                singleLine = true,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (url) KeyboardType.Uri else if (secret) KeyboardType.Password else KeyboardType.Text, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                // Enter (or the keyboard's Done) saves, as Save does.
                keyboardActions = KeyboardActions(onDone = { onSave(text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(Res.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.settings_cancel)) } },
    )
}

/** A row that edits a text in [TextFieldDialog]; [shown] is what the row says of the value. */
@Composable
internal fun TextRow(
    title: String,
    description: String?,
    value: String,
    hint: String? = null,
    secret: Boolean = false,
    url: Boolean = false,
    focused: Boolean = false,
    enabled: Boolean = true,
    onSave: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    NavigationRow(title, description, enabled = enabled, chevron = false, focused = focused) { open = true }
    if (open) {
        TextFieldDialog(title, value, hint, secret, url, onDismiss = { open = false }) {
            open = false
            onSave(it)
        }
    }
}

/** A slider, as XTA's PrefSlider: the value is saved once the finger lets go. */
@Composable
internal fun SliderRow(
    title: String,
    description: String?,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    label: (Float) -> String,
    focused: Boolean = false,
    onDone: (Float) -> Unit,
) {
    var current by remember(value) { mutableStateOf(value) }
    Column(Modifier.fillMaxWidth().focusedSetting(focused).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowText(title, description, true, Modifier.weight(1f).padding(end = 12.dp))
            Text(label(current), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        androidx.compose.material3.Slider(
            value = current,
            onValueChange = { current = it },
            valueRange = range,
            steps = steps,
            onValueChangeFinished = { onDone(current) },
        )
    }
}

/** A question asked before something that cannot be undone. */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    destructive: Boolean = false,
    confirmIsDefault: Boolean = !destructive,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = if (confirmIsDefault) Modifier.dialogDefault() else Modifier,
                colors = if (destructive) destructiveTextColors() else ButtonDefaults.textButtonColors(),
            ) { Text(confirm) }
        },
        // A destructive question (or one undoing the reader's choices, [confirmIsDefault] false) defaults to Cancel, any other to its confirm button.
        dismissButton = { TextButton(onClick = onDismiss, modifier = if (confirmIsDefault) Modifier else Modifier.dialogDefault()) { Text(dismiss) } },
    )
}

/** Between groups of rows. */
@Composable
internal fun SettingsDivider() {
    Box(Modifier.padding(top = 8.dp)) { Hairline() }
}

/** Space between widgets inside a padded form. */
internal val FormSpacing = Arrangement.spacedBy(12.dp)
