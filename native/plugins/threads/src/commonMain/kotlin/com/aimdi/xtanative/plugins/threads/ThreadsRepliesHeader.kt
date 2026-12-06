package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.threads.ThreadsConversation
import com.aimdi.xtanative.networks.threads.ThreadsReplyOrder
import com.aimdi.xtanative.networks.threads.ThreadsThreadView
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.plugins.PluginFilterChip
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.post.PostIcons

/** "Replies", the author's own replies alone when there are any, the order, and a search toggle for loaded replies. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepliesHeader(
    app: ThreadsApp,
    conversation: ThreadsConversation,
    view: ThreadsThreadView,
    onAuthorOnly: () -> Unit,
    searchingReplies: Boolean,
    onSearchToggle: () -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            pluginString(Strings.replies),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() },
        )
        if (conversation.authorReplies.isNotEmpty()) {
            PluginFilterChip(pluginString(Strings.author_replies), selected = view.authorOnly, onClick = onAuthorOnly)
        }
        OrderMenu(view.order) { app.replyOrder.value = it }
        if (conversation.replyCount >= 4 || searchingReplies || view.query.isNotBlank()) {
            IconTip(pluginString(Strings.search_replies_hint)) {
                IconButton(onClick = onSearchToggle) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = pluginString(Strings.search_replies_hint),
                        tint = if (searchingReplies || view.query.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The orders a Threads page's replies offer: Meta's own (Relevant), Recent and Oldest. */
@Composable
private fun OrderMenu(order: ThreadsReplyOrder, onOrder: (ThreadsReplyOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.primary
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(orderIcon(order), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(pluginString(orderLabel(order)), color = color, modifier = Modifier.padding(start = 6.dp))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = pluginString(Strings.sort_order), tint = color)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ThreadsReplyOrder.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(pluginString(orderLabel(option))) },
                    leadingIcon = { Icon(orderIcon(option), contentDescription = null) },
                    trailingIcon = if (option == order) { { Icon(Icons.Filled.Check, contentDescription = null) } } else null,
                    onClick = {
                        open = false
                        if (option != order) onOrder(option)
                    },
                )
            }
        }
    }
}

private fun orderLabel(order: ThreadsReplyOrder): PluginText = when (order) {
    ThreadsReplyOrder.TOP -> Strings.sort_relevant
    ThreadsReplyOrder.NEWEST -> Strings.recent
    ThreadsReplyOrder.OLDEST -> Strings.sort_oldest
    ThreadsReplyOrder.MOST_LIKED -> Strings.sort_most_liked
}

private fun orderIcon(order: ThreadsReplyOrder): ImageVector = when (order) {
    ThreadsReplyOrder.TOP -> PostIcons.Sparkle
    ThreadsReplyOrder.NEWEST -> PostIcons.Schedule
    ThreadsReplyOrder.OLDEST -> PostIcons.History
    ThreadsReplyOrder.MOST_LIKED -> ThreadsHeart.Outlined
}
