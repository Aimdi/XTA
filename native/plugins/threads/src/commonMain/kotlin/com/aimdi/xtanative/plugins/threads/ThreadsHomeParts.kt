package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.threads.ThreadsPerson
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.plugins.PluginAvatar
import com.aimdi.xtanative.ui.plugins.PluginFilterChip
import com.aimdi.xtanative.ui.plugins.PluginSheet
import com.aimdi.xtanative.ui.plugins.PluginSwitchRow
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberPluginSheetState
import com.aimdi.xtanative.ui.plugins.rememberSheetClose
import com.aimdi.xtanative.ui.post.PostIcons
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Who is followed (a sheet of them) and the filters, as the tab's bar holds them in Home's strip. */
@Composable
internal fun DockRow(app: ThreadsApp, options: ThreadsFeedOptions, onAdd: () -> Unit) {
    var following by remember { mutableStateOf(false) }
    var filtering by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { following = true }) {
                Icon(PostIcons.People, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.following), modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { filtering = true }) {
                BadgedBox(badge = { if (options.filtered) Badge { Text("${options.activeCount}") } }) {
                    Icon(PostIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Text(pluginString(Strings.filters), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (options.resettable) ActiveFiltersStrip(app, options)
    }
    if (following) FollowingSheet(app, onAdd) { following = false }
    if (filtering) FilterSheet(app) { filtering = false }
}

/** Shows active Home feed filters/sort as one-tap removable chips right under [DockRow]. */
@Composable
private fun ActiveFiltersStrip(app: ThreadsApp, options: ThreadsFeedOptions) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (options.content != ThreadsFeedContent.ALL) {
            val label = if (options.content == ThreadsFeedContent.MEDIA) Strings.media else Strings.links
            MutedChip(pluginString(label)) { app.changeOptions { it.copy(content = ThreadsFeedContent.ALL) } }
        }
        if (options.sort != ThreadsFeedSort.RECENT) {
            val label = if (options.sort == ThreadsFeedSort.MOST_LIKED) Strings.sort_most_liked else Strings.sort_most_discussed
            MutedChip(pluginString(label)) { app.changeOptions { it.copy(sort = ThreadsFeedSort.RECENT) } }
        }
        if (options.hideReplies) {
            MutedChip(pluginString(Strings.hide_replies)) { app.changeOptions { it.copy(hideReplies = false) } }
        }
        if (options.hideReposts) {
            MutedChip(pluginString(Strings.hide_reposts)) { app.changeOptions { it.copy(hideReposts = false) } }
        }
        if (options.maxPostsPerAccount > 0) {
            MutedChip(pluginString(Strings.max_posts_chip, options.maxPostsPerAccount)) {
                app.changeOptions { it.copy(maxPostsPerAccount = 0) }
            }
        }
    }
}

/** Every account followed here: each opens its profile and can be unfollowed, and one more can be added. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FollowingSheet(app: ThreadsApp, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val rows by app.accounts.state.collectAsState()
    val topics by app.topics.state.collectAsState()
    val prefs by app.prefs.collectAsState()
    val hasCookies = ThreadsSessions.of(prefs).hasCookies
    val accounts = remember(rows) { ThreadsAccounts.accounts(rows) }
    val followedTopics = topics.orEmpty()
    var filter by rememberSaveable { mutableStateOf("") }
    var unfollowing by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lang = currentLanguage()
    val shownAccounts = remember(accounts, filter) {
        val needle = filter.trim().removePrefix("@").lowercase()
        if (needle.isEmpty()) accounts else accounts.filter { it.handle.lowercase().contains(needle) || it.name.lowercase().contains(needle) }
    }
    PluginSheet(sheetState = rememberPluginSheetState(), onDismissRequest = onDismiss) {
        val closeSheet = rememberSheetClose()
        LazyColumn(Modifier.navigationBarsPadding().padding(horizontal = 8.dp)) {
            item(key = "title") {
                val title = if (accounts.isEmpty()) pluginString(Strings.following) else "${pluginString(Strings.following)} (${accounts.size})"
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp).semantics { heading() })
            }
            if (accounts.size >= 6) {
                item(key = "filter") {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        placeholder = { Text(pluginString(Strings.filter_following_hint)) },
                        trailingIcon = if (filter.isEmpty()) null else {
                            { IconTip(pluginString(Strings.clear)) { IconButton(onClick = { filter = "" }) { Icon(Icons.Filled.Clear, contentDescription = pluginString(Strings.clear)) } } }
                        },
                        keyboardOptions = ThreadsFilterKeys.options,
                        keyboardActions = ThreadsFilterKeys.actions(),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (shownAccounts.isEmpty() && filter.isNotBlank()) {
                item(key = "no-match") {
                    Text(
                        pluginString(Strings.no_matching_accounts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(shownAccounts, key = { it.handle }) { account ->
                ListItem(
                    leadingContent = { PluginAvatar(account.avatarUrl, account.name, account.handle, 40.dp) },
                    headlineContent = { Text("@" + account.handle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = account.name.takeIf { it.isNotBlank() && !it.equals(account.handle, ignoreCase = true) }?.let { name ->
                        { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    },
                    trailingContent = {
                        IconTip(pluginString(Strings.unfollow)) { IconButton(onClick = { unfollowing = account.handle }) {
                            Icon(ThreadsIcons.PersonRemove, contentDescription = pluginString(Strings.unfollow))
                        } }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(role = Role.Button) { closeSheet { app.openProfile(account.handle) } },
                )
            }
            if (followedTopics.isNotEmpty() && filter.isBlank()) {
                item(key = "topics-title") {
                    Text(
                        "${pluginString(Strings.search_topics)} (${followedTopics.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
                    )
                }
                items(followedTopics, key = { "topic:" + it.key }) { topic ->
                    ListItem(
                        headlineContent = {
                            val prefix = topic.emoji?.let { "$it " } ?: "#"
                            Text(prefix + topic.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            IconTip(pluginString(Strings.unfollow)) { IconButton(onClick = { app.unfollowTopic(topic.name) }) {
                                Icon(Icons.Filled.Close, contentDescription = pluginString(Strings.unfollow))
                            } }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable(role = Role.Button) { closeSheet { app.openTopic(topic) } },
                    )
                }
            }
            item(key = "add") { SheetRow(ThreadsIcons.PersonAdd, pluginString(Strings.add_account)) { closeSheet { onAdd() } } }
            if (hasCookies) {
                item(key = "import") {
                    if (importing) {
                        ListItem(
                            leadingContent = { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
                            headlineContent = { Text(pluginString(Strings.import_follows)) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        )
                    } else {
                        SheetRow(PostIcons.People, pluginString(Strings.import_follows)) {
                            importing = true
                            scope.launch {
                                try {
                                    val added = app.importFollows()
                                    app.host.tell(
                                        if (added > 0) Strings.imported_follows.get(added, lang, added) else Strings.imported_follows_none.get(lang),
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    app.host.tell(ThreadsFailures.profile(e, lang))
                                } finally {
                                    importing = false
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    unfollowing?.let { handle -> UnfollowDialog(handle, onConfirm = { app.unfollow(handle) }) { unfollowing = null } }
}

/** "Unfollow @handle?", as XTA asks before an account leaves the tab. */
@Composable
internal fun UnfollowDialog(handle: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluginString(Strings.unfollow)) },
        text = { Text("@$handle") },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(pluginString(Strings.unfollow)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(pluginString(Strings.cancel)) } },
    )
}

/**
 * What the tab shows: all posts, only media or only links, with or without
 * replies and reposts, the words and the accounts muted here, and the way
 * back for the posts hidden one by one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterSheet(app: ThreadsApp, mutedOnly: Boolean = false, onDismiss: () -> Unit) {
    val options by app.options.collectAsState()
    PluginSheet(sheetState = rememberPluginSheetState(), onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text(pluginString(Strings.filters), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (!mutedOnly) {
                val contents = listOf(ThreadsFeedContent.ALL to Strings.all, ThreadsFeedContent.MEDIA to Strings.media, ThreadsFeedContent.LINKS to Strings.links)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    contents.forEachIndexed { index, (content, label) ->
                        SegmentedButton(
                            selected = options.content == content,
                            onClick = { app.changeOptions { it.copy(content = content) } },
                            shape = SegmentedButtonDefaults.itemShape(index, contents.size),
                            icon = { SegmentIcon(content) },
                        ) { Text(pluginString(label), maxLines = 1) }
                    }
                }
                SwitchRow(Strings.hide_replies, options.hideReplies) { on -> app.changeOptions { it.copy(hideReplies = on) } }
                SwitchRow(Strings.hide_reposts, options.hideReposts) { on -> app.changeOptions { it.copy(hideReposts = on) } }
                FeedSortOrder(options.sort) { sort -> app.changeOptions { it.copy(sort = sort) } }
                MaxPostsPerAccount(options.maxPostsPerAccount) { cap -> app.changeOptions { it.copy(maxPostsPerAccount = cap) } }
            }
            MutedWords(options) { app.setOptions(it) }
            MutedAccounts(options.mutedAccounts) { app.muteAccount(it, muted = false) }
            if (options.hiddenPosts.isNotEmpty()) {
                TextButton(onClick = app::showHiddenPosts, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(PostIcons.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(pluginString(Strings.show_hidden_posts), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (!mutedOnly && options.resettable) {
                TextButton(onClick = { app.setOptions(options.reset()) }) {
                    Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(pluginString(Strings.reset_filters), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun SegmentIcon(content: ThreadsFeedContent) {
    when (content) {
        ThreadsFeedContent.ALL -> Unit
        ThreadsFeedContent.MEDIA -> Icon(PostIcons.Image, contentDescription = null, modifier = Modifier.size(18.dp))
        ThreadsFeedContent.LINKS -> Icon(XIcons.Link, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

/** How the merged Home feed orders posts: newest first, most liked, or most discussed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedSortOrder(selected: ThreadsFeedSort, onChange: (ThreadsFeedSort) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(pluginString(Strings.sort_order), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val choices = listOf(
                ThreadsFeedSort.RECENT to Strings.recent,
                ThreadsFeedSort.MOST_LIKED to Strings.sort_most_liked,
                ThreadsFeedSort.MOST_DISCUSSED to Strings.sort_most_discussed,
            )
            choices.forEach { (choice, label) ->
                PluginFilterChip(
                    label = pluginString(label),
                    selected = selected == choice,
                    onClick = { onChange(choice) },
                )
            }
        }
    }
}

/** Limits how many posts any one account can place into the merged Home feed, keeping loud accounts from crowding it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaxPostsPerAccount(selected: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(pluginString(Strings.max_posts_per_account), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        Text(pluginString(Strings.max_posts_per_account_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CAP_OPTIONS.forEach { cap ->
                PluginFilterChip(
                    label = if (cap == 0) pluginString(Strings.all) else cap.toString(),
                    selected = selected == cap,
                    onClick = { onChange(cap) },
                )
            }
        }
    }
}

private val CAP_OPTIONS = listOf(0, 1, 2, 3, 5)

private enum class MuteDuration(val label: PluginText, val millis: Long?) {
    FOREVER(Strings.mute_forever, null),
    DAY(Strings.mute_24h, 24L * 60 * 60 * 1000),
    WEEK(Strings.mute_7d, 7L * 24 * 60 * 60 * 1000),
    MONTH(Strings.mute_30d, 30L * 24 * 60 * 60 * 1000),
}

private fun remainingMuteLabel(expiresAt: Long, now: Long): String {
    val leftMs = (expiresAt - now).coerceAtLeast(1L)
    val hourMs = 60L * 60 * 1000
    val dayMs = 24L * hourMs
    return if (leftMs >= dayMs) "${ceil(leftMs.toDouble() / dayMs).toLong()}d" else "${ceil(leftMs.toDouble() / hourMs).toLong()}h"
}

/**
 * The words muted on this device, as the groups' muted words are written
 * (custom_feed_muted_keywords): a field to add some, an optional mute
 * duration (forever, 24h, 7d or 30d), and a chip for each active word,
 * whose cross takes it out. They hide a post in Home and in For you.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MutedWords(options: ThreadsFeedOptions, onChange: (ThreadsFeedOptions) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf(MuteDuration.FOREVER) }
    val add = {
        if (typed.isNotBlank()) {
            val now = System.currentTimeMillis()
            val expiresAt = duration.millis?.let { now + it }
            onChange(options.muting(typed, expiresAt = expiresAt, now = now))
        }
        typed = ""
    }
    val hint = pluginString(Strings.muted_words_hint)
    val now = System.currentTimeMillis()
    val active = options.activeMutedWords(now)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(pluginString(Strings.muted_words), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        Text(pluginString(Strings.muted_words_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                singleLine = true,
                placeholder = { Text(hint) },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.weight(1f),
            )
            IconTip(hint) { IconButton(onClick = add) { Icon(Icons.Filled.Add, contentDescription = hint, tint = MaterialTheme.colorScheme.primary) } }
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MuteDuration.entries.forEach { choice ->
                PluginFilterChip(label = pluginString(choice.label), selected = duration == choice, onClick = { duration = choice })
            }
        }
        if (active.isNotEmpty()) {
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                active.forEach { word ->
                    val label = options.expiryOf(word)?.let { "$word · ${remainingMuteLabel(it, now)}" } ?: word
                    MutedChip(label) { onChange(options.unmuting(word)) }
                }
            }
        }
    }
}

/** The accounts muted on this device from a post's sheet, a chip for each, whose cross unmutes it; nothing while none is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MutedAccounts(accounts: List<String>, onUnmute: (String) -> Unit) {
    if (accounts.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(pluginString(Strings.muted_accounts), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { handle -> MutedChip("@$handle", pluginString(Strings.unmute_account, "@$handle")) { onUnmute(handle) } }
        }
    }
}

@Composable
private fun MutedChip(word: String, removes: String = pluginString(Strings.delete), onRemove: () -> Unit) {
    InputChip(
        selected = false,
        onClick = onRemove,
        label = { Text(word, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = removes, modifier = Modifier.size(16.dp)) },
    )
}

@Composable
internal fun SwitchRow(label: PluginText, on: Boolean, detail: PluginText? = null, onChange: (Boolean) -> Unit) {
    PluginSwitchRow(pluginString(label), on, onChange, description = detail?.let { pluginString(it) })
}

/**
 * The authors of the feed not followed yet, the reposted ones first
 * (plugin_feed_people.dart): folded under its title in Home's strip, each
 * opening its profile, with Follow beside it.
 */
@Composable
internal fun PeopleStrip(app: ThreadsApp, people: List<ThreadsPerson>, startOpen: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth()) {
        ListItem(
            leadingContent = { BadgedBox(badge = { Badge { Text("${people.size}") } }) { Icon(PostIcons.People, contentDescription = null, modifier = Modifier.size(20.dp)) } },
            headlineContent = { Text(pluginString(Strings.from_feed), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = { Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(role = Role.Button) { open = !open }
                .semantics { if (open) collapse { open = false; true } else expand { open = true; true } },
        )
        if (open) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 16.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                people.forEach { person -> PersonChip(app, person) }
            }
        }
    }
}

/** Accounts to follow before following anyone: each opens its profile, with Follow beside it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StarterPeople(app: ThreadsApp, people: List<ThreadsPerson>) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(pluginString(Strings.try_public), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp).semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            people.forEach { person -> PersonChip(app, person) }
        }
    }
}

@Composable
private fun PersonChip(app: ThreadsApp, person: ThreadsPerson) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AssistChip(
            onClick = { app.openProfile(person.handle) },
            label = { Text("@" + person.handle) },
            leadingIcon = { PluginAvatar(person.avatarUrl, person.name, person.handle, 20.dp) },
        )
        TextButton(onClick = { app.follow(ThreadsAccount(person.handle, person.name, person.avatarUrl)) }) {
            Text(pluginString(Strings.follow))
        }
    }
}

/**
 * Asks for a handle, takes "@zuck", "zuck" or a profile link alike, or
 * several split by spaces, commas or lines, and follows them.
 */
@Composable
internal fun AddAccountDialog(app: ThreadsApp, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    val submit = {
        val handles = ThreadsAccounts.handlesIn(text)
        if (handles == null) {
            invalid = true
        } else {
            onDismiss()
            app.followHandles(handles)
        }
    }
    // The field takes the keys as the dialog opens.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluginString(Strings.add_account)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; invalid = false },
                maxLines = 4,
                prefix = { Text("@") },
                placeholder = { Text(pluginString(Strings.account_hint)) },
                isError = invalid,
                supportingText = { Text(pluginString(if (invalid) Strings.invalid_handle else Strings.add_accounts_hint)) },
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = submit) { Text(pluginString(Strings.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(pluginString(Strings.cancel)) } },
    )
}
