package com.aimdi.xtanative.ui.plugins

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.XtaTab
import com.aimdi.xtanative.ui.common.countText
import com.aimdi.xtanative.ui.post.LocalMenuRowMetrics
import com.aimdi.xtanative.ui.theme.xSwitchColors

/**
 * An account in a list, as the networks' screens list people: its picture,
 * name, "@handle" and the start of its [description], the line under it;
 * a tap calls [onClick], and [trailing] sits at its end.
 */
@Composable
fun NetworkPersonRow(
    name: String,
    handle: String,
    avatarUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = if (trailing == null) 16.dp else 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(avatarUrl, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            TipText(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TipText("@$handle", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!description.isNullOrBlank()) {
                TipText(description, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        trailing?.invoke()
    }
    Hairline()
}

/** The title over a part of a plugin's settings, a heading to a screen reader, which moves from one to the next. */
@Composable
fun PluginSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() }.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

/** A setting that is on or off: the whole row turns it, [description] says what it does. */
@Composable
fun PluginSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, description: String? = null) {
    Row(
        modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { SwitchWords(label, checked, description) }
}

/** [PluginSwitchRow] with [icon] before its words, as XTA's SwitchListTile draws its secondary. */
@Composable
fun PluginSwitchRow(icon: ImageVector, label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, description: String? = null) {
    Row(
        modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { SwitchWords(label, checked, description) }
    }
}

/** A switch row's words and its switch, which the row toggles: one stop for the keyboard, not two. */
@Composable
private fun RowScope.SwitchWords(label: String, checked: Boolean, description: String?) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (!description.isNullOrBlank()) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Switch(checked = checked, onCheckedChange = null, colors = xSwitchColors())
}

/**
 * A setting that does something when tapped (clears, tests, picks): the whole
 * row is the button, [icon] before [label] in the grey of a switch row's and
 * the app's own settings' icons, [description] under it, and [trailing] at
 * its end (a spinner while it works).
 */
@Composable
fun PluginActionRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp)) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (!description.isNullOrBlank()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

/** Tabs over a list, as the app's profiles draw them, scrolling sideways when they do not fit. */
@Composable
fun PluginTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    ScrollableTabRow(
        selectedTabIndex = selected.coerceIn(0, (labels.size - 1).coerceAtLeast(0)),
        modifier = modifier,
        edgePadding = 8.dp,
        containerColor = MaterialTheme.colorScheme.background,
        divider = { Hairline() },
    ) {
        labels.forEachIndexed { index, label ->
            XtaTab(
                selected = index == selected,
                onClick = { onSelect(index) },
                text = { Text(label, maxLines = 1) },
                selectedContentColor = MaterialTheme.colorScheme.onBackground,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Numbers to read, each before what it counts: "1.2K Followers  340 Following". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PluginCounts(counts: List<Pair<Long, String>>, modifier: Modifier = Modifier) {
    val strong = MaterialTheme.colorScheme.onSurface
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        counts.forEach { (n, label) ->
            val number = countText(n)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strong)) { append(number) }
                    append(" ")
                    append(label)
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** One entry of a sheet of actions, as the app's post menu draws its own: [icon], [label], the whole row a button. */
@Composable
fun PluginMenuRow(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Denser in the desktop's pointer menu than in a phone's sheet.
    val metrics = LocalMenuRowMetrics.current
    Row(
        modifier.fillMaxWidth().heightIn(min = metrics.minHeight).clickable(onClick = onClick).padding(horizontal = metrics.padding, vertical = metrics.verticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(metrics.iconSize))
        Text(label, modifier = Modifier.padding(start = metrics.gap))
    }
}
