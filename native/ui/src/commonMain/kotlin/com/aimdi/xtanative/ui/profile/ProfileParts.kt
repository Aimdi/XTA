package com.aimdi.xtanative.ui.profile

import androidx.compose.ui.semantics.heading
import com.aimdi.xtanative.ui.generated.resources.saved_note_hint
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.aimdi.xtanative.ui.common.KeyedSheet
import com.aimdi.xtanative.ui.common.LocalSheetCloser
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.tabLeavesField
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import com.aimdi.xtanative.ui.common.FlatFilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.rememberSheetState
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.pattern_label_value
import com.aimdi.xtanative.ui.generated.resources.posts_filters
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_basis
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_many
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_one
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_three
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_title
import com.aimdi.xtanative.ui.generated.resources.posts_followed_by_two
import com.aimdi.xtanative.ui.generated.resources.posts_hide_replies
import com.aimdi.xtanative.ui.generated.resources.posts_hide_replies_description
import com.aimdi.xtanative.ui.generated.resources.posts_hide_retweets
import com.aimdi.xtanative.ui.generated.resources.posts_hide_retweets_description
import com.aimdi.xtanative.ui.generated.resources.posts_profile_note_add
import com.aimdi.xtanative.ui.generated.resources.posts_profile_note_hint
import com.aimdi.xtanative.ui.generated.resources.posts_profile_note_save
import com.aimdi.xtanative.ui.generated.resources.posts_profile_note_short
import com.aimdi.xtanative.ui.generated.resources.posts_profile_note_title
import com.aimdi.xtanative.ui.generated.resources.posts_quiet_account
import com.aimdi.xtanative.ui.generated.resources.posts_quiet_account_description
import com.aimdi.xtanative.ui.generated.resources.posts_quiet_account_off
import com.aimdi.xtanative.ui.home.verticalScrollByKeys
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.theme.xSwitchColors
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the feeds hide of this account (profile_feed_settings.dart): its
 * reposts, its replies to others, and for an account followed here, the
 * most of its posts one group feed load keeps.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FeedSettingsSheet(state: ProfileUi, follow: FollowUi, vm: ProfileViewModel, onDismiss: () -> Unit) {
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        Column(Modifier.verticalScrollByKeys(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text(stringResource(Res.string.posts_filters), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
            SwitchRow(stringResource(Res.string.posts_hide_retweets), stringResource(Res.string.posts_hide_retweets_description), state.repostsHidden, vm::hideReposts)
            SwitchRow(stringResource(Res.string.posts_hide_replies), stringResource(Res.string.posts_hide_replies_description), state.repliesHidden, vm::hideReplies)
            if (follow.followed) {
                Text(stringResource(Res.string.posts_quiet_account), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp))
                Text(
                    stringResource(Res.string.posts_quiet_account_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietAccount.CHOICES.forEach { choice ->
                        FlatFilterChip(
                            selected = choice == follow.maxPosts,
                            onClick = { vm.capPosts(choice) },
                            label = { Text(choice?.toString() ?: stringResource(Res.string.posts_quiet_account_off)) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, colors = xSwitchColors())
    }
}

/**
 * The handle, and after it the private note as a subtitle: the note in the
 * accent's italic, cut to the line, behind a pencil, or a muted "+ Note"
 * without one; either opens the editor. Without [onNote] only the handle.
 */
@Composable
internal fun HandleLine(handle: String, note: String, onNote: (() -> Unit)?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(handle, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (onNote != null) {
            Text(" · ", color = muted)
            NoteInline(note, onNote)
        }
    }
}

@Composable
private fun RowScope.NoteInline(note: String, onEdit: () -> Unit) {
    val empty = note.isEmpty()
    val color = if (empty) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
    val label = if (empty) stringResource(Res.string.posts_profile_note_add) else stringResource(Res.string.pattern_label_value, stringResource(Res.string.posts_profile_note_title), note)
    Row(
        Modifier
            .weight(1f, fill = false)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onEdit)
            .semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (empty) Icons.Filled.Add else Icons.Filled.Edit, null, tint = color, modifier = Modifier.size(14.dp))
        TipText(
            if (empty) stringResource(Res.string.posts_profile_note_short) else note,
            color = color,
            fontStyle = if (empty) FontStyle.Normal else FontStyle.Italic,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 5.dp),
        )
    }
}

/** The private note's editor: only on this device, never synced; an empty note removes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteSheet(note: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    // The caret after the note kept, ready to add to it.
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(note, TextRange(note.length))) }
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        // The field has the keys as the editor opens: it is all there is to do in it.
        val field = remember { FocusRequester() }
        LaunchedEffect(field) { runCatching { field.requestFocus() } }
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.posts_profile_note_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(stringResource(Res.string.posts_profile_note_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(stringResource(Res.string.saved_note_hint)) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth().focusRequester(field).tabLeavesField(),
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Button(onClick = { onSave(text.text) }) { Text(stringResource(Res.string.posts_profile_note_save)) }
            }
        }
    }
}

/** X's "Followed by" line under the counts, from the Following lists already read; nothing until one names this profile. */
@Composable
internal fun FollowedByLine(followedBy: FollowedBy, onOpen: () -> Unit) {
    val label = followedByText(followedBy) ?: return
    val faces = followedBy.followers.take(3)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
        if (faces.isNotEmpty()) {
            // As wide as the overlapping faces, so the text keeps one gap after the last of them.
            Box(Modifier.width(FACE_STEP * (faces.size - 1) + FACE_SIZE)) {
                faces.forEachIndexed { index, member ->
                    Box(Modifier.offset(x = FACE_STEP * index).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(1.5.dp)) {
                        Avatar(member.avatarUrl, 20.dp)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        }
        TipText(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How far each face of the "Followed by" line sits from the one before it: less than its width, so they overlap. */
private val FACE_STEP = 16.dp

/** A face of the "Followed by" line: its 20dp picture in a 1.5dp ring of the page. */
private val FACE_SIZE = 23.dp

@Composable
private fun followedByText(followedBy: FollowedBy): String? = when (val label = followedBy.label) {
    null -> null
    is FollowedBy.Label.Many -> pluralStringResource(Res.plurals.posts_followed_by_many, label.others, label.first, label.second, label.others)
    is FollowedBy.Label.Names -> when (label.names.size) {
        1 -> stringResource(Res.string.posts_followed_by_one, label.names[0])
        2 -> stringResource(Res.string.posts_followed_by_two, label.names[0], label.names[1])
        else -> stringResource(Res.string.posts_followed_by_three, label.names[0], label.names[1], label.names[2])
    }
}

/** The followed accounts behind the line, and how many of the reader's follows the app could check. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FollowedBySheet(followedBy: FollowedBy, actions: PostActions, onDismiss: () -> Unit) {
    KeyedSheet(sheetState = rememberSheetState(), onDismissRequest = onDismiss) {
        val closer = LocalSheetCloser.current
        Column(Modifier.verticalScrollByKeys(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(stringResource(Res.string.posts_followed_by_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }.padding(horizontal = 16.dp, vertical = 8.dp))
            followedBy.followers.forEach { member ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        closer.close { actions.openUser(member.screenName, member.id) }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(member.avatarUrl, 40.dp)
                    Column(Modifier.padding(start = 12.dp)) {
                        TipText(member.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("@" + member.screenName, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Text(
                pluralStringResource(Res.plurals.posts_followed_by_basis, followedBy.total, followedBy.checked, followedBy.total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
