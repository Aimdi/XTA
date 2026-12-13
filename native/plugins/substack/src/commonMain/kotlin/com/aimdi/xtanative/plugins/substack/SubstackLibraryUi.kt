package com.aimdi.xtanative.plugins.substack

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.substack.SubstackBodySearch
import com.aimdi.xtanative.networks.substack.SubstackHighlights
import com.aimdi.xtanative.networks.substack.SubstackHomeRules
import com.aimdi.xtanative.networks.substack.SubstackLibrarySection
import com.aimdi.xtanative.networks.substack.SubstackPost
import com.aimdi.xtanative.networks.substack.SubstackPublication
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.plugins.PluginFilterChip
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.plugins.addToGroupText
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberKept
import com.aimdi.xtanative.ui.plugins.rememberShareText
import com.aimdi.xtanative.ui.plugins.pluginPlural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Library, as XTA's: the publications followed here (pinned first, each to
 * pin, put in groups or unfollow), and the posts saved and liked on this device, found by
 * title or, for those whose body the device keeps, by what they say.
 */
@Composable
internal fun LibraryPane(app: SubstackApp, state: HomeState, frame: PluginFrame) {
    val controls = state.controls
    val feed by state.feed.state.collectAsState()
    val bodies = rememberKept("substack-library-bodies") { SubstackBodySearch { post -> app.keptBody(post) } }
    val saved by app.saves.state.collectAsState()
    val liked by app.likes.state.collectAsState()
    val query = controls.libraryQuery
    val shelf = when (controls.librarySection) {
        SubstackLibrarySection.SAVED -> saved
        SubstackLibrarySection.LIKED -> liked
        else -> emptyList()
    }
    var passages by remember(query, shelf) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(query, shelf) {
        if (query.trim().length >= 2) delay(200)
        passages = withContext(Dispatchers.Default) { bodies.search(query, shelf) }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { controls.libraryQuery = it },
            placeholder = { Text(pluginString(Strings.library_search)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = if (query.isEmpty()) null else {
                { IconTip(pluginString(Strings.clear_search)) { IconButton(onClick = { controls.libraryQuery = "" }) { Icon(Icons.Default.Close, contentDescription = pluginString(Strings.clear_search)) } } }
            },
            singleLine = true,
            // It filters as it is typed: the key under the thumb only puts the keyboard away.
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubstackLibrarySection.entries.forEach { section ->
                PluginFilterChip(pluginString(sectionLabel(section)), selected = controls.librarySection == section, onClick = { controls.librarySection = section })
            }
        }
        Box(Modifier.weight(1f)) {
            when (controls.librarySection) {
                SubstackLibrarySection.FOLLOWING -> FollowingList(app, query, frame, feed.posts) { publication ->
                    controls.reset(HomePane.INBOX)
                    controls.inboxPublication = publication.baseUrl
                    app.pane.value = HomePane.INBOX
                }
                SubstackLibrarySection.SAVED -> LibraryPosts(app, saved, query, passages, Strings.saved_empty, frame)
                SubstackLibrarySection.LIKED -> LibraryPosts(app, liked, query, passages, Strings.liked_empty, frame)
                SubstackLibrarySection.HIGHLIGHTS -> HighlightList(app, saved, liked, feed.posts, query, frame)
            }
        }
    }
}

private fun sectionLabel(section: SubstackLibrarySection) = when (section) {
    SubstackLibrarySection.FOLLOWING -> Strings.library_following
    SubstackLibrarySection.SAVED -> Strings.library_saved
    SubstackLibrarySection.LIKED -> Strings.library_liked
    SubstackLibrarySection.HIGHLIGHTS -> Strings.highlights
}

@Composable
private fun FollowingList(app: SubstackApp, query: String, frame: PluginFrame, posts: List<SubstackPost>, inbox: (SubstackPublication) -> Unit) {
    val read by app.read.state.collectAsState()
    val counts = remember(posts, read) { SubstackHomeRules.unreadCounts(posts, read) }
    val publications by app.publications.collectAsState()
    val pins by app.pins.state.collectAsState()
    val list = rememberLazyListState()
    ScrollsToTop(list, frame.toTop)
    val all = publications ?: return LoadingRow()
    val shown = all.filter { SubstackHomeRules.matches(query, it) }
    PluginReadingColumn(frame.padding, list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = column) {
        if (shown.isEmpty()) {
            item(key = "empty") {
                EmptyState(pluginString(if (query.isBlank()) Strings.empty else Strings.library_search_empty)) {
                    if (query.isBlank()) {
                        TextButton(onClick = app::openAdd, modifier = Modifier.padding(top = 16.dp)) {
                            Icon(Icons.Default.Add, null, Modifier.padding(end = 8.dp))
                            Text(pluginString(Strings.add))
                        }
                    }
                }
            }
        }
        items(shown, key = { "follow-" + it.id + "\n" + it.baseUrl }) { publication ->
            FollowRow(app, publication, publication.id in pins, counts[publication.baseUrl.lowercase()] ?: 0) { inbox(publication) }
            Hairline()
        }
    } }
}

@Composable
private fun FollowRow(app: SubstackApp, publication: SubstackPublication, pinned: Boolean, unread: Int, inbox: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { app.openPublication(publication) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PublicationLogo(publication.logoUrl, 56.dp, shape = CircleShape, name = publication.displayName)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(publication.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(SubstackHomeRules.hostOf(publication), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (unread > 0) {
            val label = pluginPlural(Strings.unread_count, unread, unread)
            IconTip(label) { TextButton(onClick = inbox) {
                Icon(SubstackIcons.Inbox, label)
                Text(unread.toString(), modifier = Modifier.padding(start = 4.dp))
            } }
        }
        IconTip(pluginString(if (pinned) Strings.unpin else Strings.pin)) { IconButton(onClick = { app.launch { app.pins.toggle(publication.id) } }) {
            Icon(if (pinned) SubstackIcons.PushPin else SubstackIcons.PushPinOutlined, pluginString(if (pinned) Strings.unpin else Strings.pin), tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        } }
        Box {
            IconTip(pluginString(Strings.more_options)) { IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, pluginString(Strings.more_options)) } }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(addToGroupText()) }, onClick = { menu = false; app.addToGroup(publication) })
                DropdownMenuItem(text = { Text(pluginString(Strings.unfollow)) }, onClick = { menu = false; confirm = true })
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(pluginString(Strings.unfollow)) },
            text = { Text(publication.name) },
            confirmButton = { Button(onClick = { confirm = false; app.unfollow(publication) }) { Text(pluginString(Strings.unfollow)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(pluginString(Strings.cancel)) } },
        )
    }
}

/** Quotes stay searchable without fetching articles or requiring a bookmark. */
@Composable
private fun HighlightList(app: SubstackApp, saved: List<SubstackPost>, liked: List<SubstackPost>, posts: List<SubstackPost>, query: String, frame: PluginFrame) {
    val quotes by app.highlights.state.collectAsState()
    val index = requireNotNull(app.highlights.sources)
    val sources by index.state.collectAsState()
    val followed by app.publications.collectAsState()
    LaunchedEffect(index) { app.launch { index.load() } }
    val groups = remember(quotes, sources, saved, liked, posts, query, followed) {
        SubstackHighlights.library(quotes, sources + saved + liked + posts, query, followed.orEmpty())
    }
    val list = rememberLazyListState()
    val share = rememberShareText()
    ScrollsToTop(list, frame.toTop)
    PluginReadingColumn(frame.padding, list) { column ->
        LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = column) {
            if (groups.isEmpty()) item {
                EmptyState(pluginString(if (query.isBlank()) Strings.highlights_empty else Strings.library_search_empty), icon = SubstackIcons.Quote)
            }
            groups.forEach { group ->
                val post = group.post
                item(key = "source-" + group.key) {
                    Row(Modifier.fillMaxWidth().clickable(enabled = post != null) { post?.let(app::openPost) }
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            if (post != null) Text(post.publicationName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(post?.title ?: group.key, style = MaterialTheme.typography.titleMedium)
                        }
                        IconTip(pluginString(Strings.highlights_share)) {
                            IconButton(onClick = {
                                share(if (post != null) SubstackHighlights.markdown(post, group.quotes)
                                else group.key + "\n\n" + group.quotes.joinToString("\n\n") { "> $it" })
                            }) { Icon(SubstackIcons.IosShare, pluginString(Strings.highlights_share)) }
                        }
                    }
                }
                items(group.quotes.size, key = { "quote-$it-" + group.key }) { index ->
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)) {
                        Icon(SubstackIcons.Quote, null, tint = MaterialTheme.colorScheme.primary)
                        SelectionContainer(Modifier.padding(start = 12.dp)) {
                            Text(group.quotes[index], style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic)
                        }
                    }
                }
                item { Hairline() }
            }
        }
    }
}

@Composable
private fun LibraryPosts(
    app: SubstackApp,
    posts: List<SubstackPost>,
    query: String,
    passages: Map<String, String>,
    empty: PluginText,
    frame: PluginFrame,
) {
    val marks = rememberMarks(app)
    val shown = SubstackHomeRules.library(posts, query, passages)
    val list = rememberLazyListState()
    ScrollsToTop(list, frame.toTop)
    PluginReadingColumn(frame.padding, list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = column) {
        if (shown.isEmpty()) item(key = "empty") { EmptyState(pluginString(if (query.isBlank()) empty else Strings.library_search_empty)) }
        items(shown, key = { "post-" + it.first.key }) { (post, passage) ->
            passage?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                )
            }
            SubstackPostCard(app, post, marks)
        }
    } }
}
