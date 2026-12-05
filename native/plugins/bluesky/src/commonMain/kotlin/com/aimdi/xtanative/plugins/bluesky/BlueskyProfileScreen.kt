package com.aimdi.xtanative.plugins.bluesky

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.bluesky.BlueskyLocal
import com.aimdi.xtanative.networks.bluesky.BlueskyMediaGrid
import com.aimdi.xtanative.networks.bluesky.BlueskyMediaTile
import com.aimdi.xtanative.networks.bluesky.BlueskyPost
import com.aimdi.xtanative.networks.bluesky.BlueskyProfile
import com.aimdi.xtanative.networks.bluesky.BlueskyProfileTab
import com.aimdi.xtanative.networks.bluesky.BlueskySearchKind
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.common.countText
import com.aimdi.xtanative.ui.common.monthText
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.plugins.AddToGroupButton
import com.aimdi.xtanative.ui.plugins.LinkedText
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.MessageText
import com.aimdi.xtanative.ui.plugins.PagedItems
import com.aimdi.xtanative.ui.plugins.PagedState
import com.aimdi.xtanative.ui.plugins.PluginAvatar
import com.aimdi.xtanative.ui.plugins.PluginFeedSkeleton
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginScaffold
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.ReadsMoreNearEnd
import com.aimdi.xtanative.ui.plugins.RetryRow
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pagedRows
import com.aimdi.xtanative.ui.plugins.pluginPlural
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.problemOf
import com.aimdi.xtanative.ui.plugins.rememberKept
import com.aimdi.xtanative.ui.plugins.rememberShareText
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.search.DiscoverIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A profile's tabs (bluesky_profile_screen.dart): its posts, its replies, its media in a grid, and the posts of it liked here. */
internal enum class ProfileTab(val read: BlueskyProfileTab?, val label: PluginText) {
    POSTS(BlueskyProfileTab.POSTS, Strings.profile_posts),
    REPLIES(BlueskyProfileTab.REPLIES, Strings.profile_replies),
    MEDIA(BlueskyProfileTab.MEDIA, Strings.profile_media),
    LIKES(null, Strings.profile_likes),
    ;

    /** Its glyph before its name, as XTA's profile tabs carry one. */
    val icon: ImageVector
        get() = when (this) {
            POSTS -> PostIcons.Article
            REPLIES -> XIcons.Reply
            MEDIA -> DiscoverIcons.PermMedia
            LIKES -> PostIcons.Bookmark
        }
}

/**
 * A Bluesky profile, as XTA shows one: its banner and picture (each opening
 * in the viewer), Add to group and Follow here, its name, handle, description, when it joined
 * and its counts (following and followers open their lists), then its tabs.
 * Its bar searches its posts and shares its link.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BlueskyProfileScreen(app: BlueskyApp, actor: String) {
    // Another AppView reads the profile anew: what the one left still answers lands in a state no longer shown.
    val server by app.prefs.appView.collectAsState()
    val profile = rememberKept("bluesky-profile:$server\n$actor") { scope -> ProfileState(app, actor, scope) }
    val state by profile.state.collectAsState()
    val follows by app.follows.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(ProfileTab.POSTS) }
    val shown = state.profile
    val pages = remember(shown, tab) { tab.read?.let(profile::pages) }
    val list = rememberLazyListState()
    val paged = pages?.state?.collectAsState()?.value ?: PagedState()
    if (pages != null) ReadsMoreNearEnd(list, paged) { pages.more() }
    val followed = shown != null && follows.orEmpty().any { it.isOf(shown.did) || it.isOf(shown.handle) }
    val share = rememberShareText()
    val noPosts = pluginString(Strings.no_posts)
    val scope = rememberCoroutineScope()
    // The open tab tapped again goes back to the top, as XTA's does.
    val selectTab: (ProfileTab) -> Unit = { chosen -> if (chosen == tab) scope.launch { list.scrollToItem(0) } else tab = chosen }

    PluginScaffold(
        title = shown?.displayName ?: actor,
        onBack = app.host::back,
        actions = {
            if (shown != null) {
                IconTip(pluginString(Strings.search)) { IconButton(onClick = { app.openSearch(author = shown.handle, kind = BlueskySearchKind.POSTS) }) { Icon(Icons.Filled.Search, pluginString(Strings.search)) } }
                IconTip(pluginString(Strings.share_link)) { IconButton(onClick = { share("https://bsky.app/profile/" + shown.handle) }) { Icon(Icons.Filled.Share, pluginString(Strings.share_link)) } }
            }
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val columns = BlueskyMediaGrid.columns(maxWidth.value)
            val hidesSensitive by app.prefs.hidesSensitive.collectAsState()
            val refresh = {
                profile.load()
                pages?.refresh()
            }
            val bottom = PaddingValues(bottom = padding.calculateBottomPadding() + 48.dp)
            PullToRefreshBox(isRefreshing = state.loading && shown != null, onRefresh = { refresh() }, modifier = Modifier.fillMaxSize()) {
                // The media grid keeps the window's width; the other tabs read in the column.
                PluginReadingColumn(bottom, list) { column -> LazyColumn(
                    state = list,
                    contentPadding = if (tab == ProfileTab.MEDIA) bottom else column,
                    modifier = Modifier.fillMaxSize().swipeTabs(if (shown != null) ProfileTab.entries else emptyList(), tab) { tab = it },
                ) {
                    item(key = "header") { Header(app, shown, actor, followed) }
                    val problem = state.problem
                    when {
                        problem != null -> item(key = "problem") { ProblemView(problem, onRetry = profile::load) }
                        state.loading && shown == null -> item(key = "loading") { PluginFeedSkeleton(count = 3) }
                    }
                    if (shown != null) {
                        stickyHeader(key = "tabs") { Tabs(tab, selectTab) }
                        when {
                            tab == ProfileTab.LIKES -> likedRows(app, shown)
                            tab == ProfileTab.MEDIA && pages != null -> mediaRows(app, paged, pages, columns, hidesSensitive, noPosts)
                            tab == ProfileTab.POSTS && pages != null -> postRows(app, profile, state, paged, pages, noPosts)
                            pages != null -> pagedRows(paged, pages, key = { it.uri }, problemText = { pluginString(errorText(it)) }, empty = noPosts) { post -> PostRow(app, post) }
                        }
                    }
                } }
            }
        }
    }
}

@Composable
private fun Header(app: BlueskyApp, profile: BlueskyProfile?, actor: String, followed: Boolean) {
    val background = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth()) {
        Box {
            AsyncImage(
                model = profile?.bannerUrl,
                contentDescription = profile?.bannerUrl?.let { profile.displayName },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(3f).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                    .clickable(enabled = profile?.bannerUrl != null, role = Role.Button) { profile?.bannerUrl?.let { app.host.openMedia(listOf(MediaItem(it)), 0) } },
            )
            val face = Modifier.align(Alignment.BottomStart).offset(x = 16.dp, y = 40.dp).border(4.dp, background, CircleShape)
            // While the profile is read, a plain disc; then its picture, or XTA's initial without one.
            if (profile == null) {
                Avatar(null, 80.dp, face)
            } else {
                val open = profile.avatarUrl?.let { url -> { app.host.openMedia(listOf(MediaItem(url)), 0) } }
                PluginAvatar(profile.avatarUrl, profile.displayName, profile.handle.ifEmpty { actor }, 80.dp, face, open)
            }
        }
        // Beside the picture's lower half, as X places it; Add to group before Follow, as XTA's.
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(start = 120.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (profile != null) {
                AddToGroupButton(app.host, profile.actor) { app.ensureFollowed(profile) }
                FollowButton(followed) { app.toggleFollow(profile) }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(profile?.displayName ?: actor, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                Text("@" + (profile?.handle ?: actor), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (profile != null) ProfileDetails(app, profile)
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
    }
}

/** Follow as bold accent text, Unfollow as plain accent text, as XTA's profile draws them. */
@Composable
private fun FollowButton(followed: Boolean, onClick: () -> Unit) {
    if (followed) {
        TextButton(onClick = onClick) { Text(pluginString(Strings.unfollow)) }
    } else {
        TextButton(onClick = onClick) { Text(pluginString(Strings.follow), fontWeight = FontWeight.Bold) }
    }
}

/** The description, when it joined, and its counts. */
@Composable
private fun ProfileDetails(app: BlueskyApp, profile: BlueskyProfile) {
    if (profile.description.isNotBlank()) {
        val description = remember(profile) { profile.descriptionRuns() }
        LinkedText(description, app.actions.openMention, app.actions.openTag)
    }
    profile.createdAt?.let { joined ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(pluginString(Strings.joined, monthText(joined)), style = MaterialTheme.typography.bodySmall)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Count(profile.followsCount, pluginString(Strings.count_following)) { app.host.open(BlueskyRoutes.people(profile.actor, PeopleKind.FOLLOWING)) }
        Count(profile.followersCount, pluginString(Strings.count_followers)) { app.host.open(BlueskyRoutes.people(profile.actor, PeopleKind.FOLLOWERS)) }
        val posts = profile.postsCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        Text(pluginPlural(Strings.post_count, posts, countText(profile.postsCount)), style = MaterialTheme.typography.bodySmall)
    }
}

/** A count to tap: its number in bold, what it counts after it. */
@Composable
private fun Count(n: Long, label: String, onClick: () -> Unit) {
    val strong = MaterialTheme.colorScheme.onSurface
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strong)) { append(countText(n)) }
            append(" ")
            append(label)
        },
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp),
    )
}

@Composable
private fun Tabs(selected: ProfileTab, onSelect: (ProfileTab) -> Unit) {
    TabRow(selectedTabIndex = selected.ordinal, containerColor = MaterialTheme.colorScheme.background, divider = { Hairline() }) {
        ProfileTab.entries.forEach { tab ->
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(tab.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(pluginString(tab.label), maxLines = 1)
                    }
                },
                selectedContentColor = MaterialTheme.colorScheme.onBackground,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The Posts tab: the post its author pinned first, read on its own, once
 * the first page is in; when it could not be read, "Pinned post: …" over
 * the posts with Retry, as XTA says it.
 */
private fun LazyListScope.postRows(app: BlueskyApp, profile: ProfileState, state: ProfileState.State, paged: PagedState<BlueskyPost>, pages: PagedItems<BlueskyPost>, empty: String) {
    state.pinFailure?.let { failure ->
        item(key = "pin-problem") { RetryRow(pluginString(Strings.pinned_post) + ": " + pluginString(errorText(failure)), profile::retryPin) }
    }
    val listed = if (paged.loaded) paged.copy(items = BlueskyProfileTab.POSTS.withPin(paged.items, state.pinned)) else paged
    pagedRows(listed, pages, key = { it.uri }, problemText = { pluginString(errorText(it)) }, empty = empty) { post -> PostRow(app, post, pinned = post.uri == state.pinned?.uri) }
}

/** The posts of [profile] liked on this device, under the reminder that likes stay here. */
private fun LazyListScope.likedRows(app: BlueskyApp, profile: BlueskyProfile) {
    item(key = "likes-note") { NoteText(pluginString(Strings.likes_stay_notice), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) }
    item(key = "likes") {
        val likes by app.likes.state.collectAsState()
        val posts by app.prefs.likedPosts.collectAsState()
        val liked = remember(likes, posts, profile) { BlueskyLocal.likedBy(BlueskyLocal.library(posts, likes.orEmpty()), profile.did, profile.handle) }
        Column {
            if (liked.isEmpty()) MessageText(pluginString(Strings.liked_empty))
            liked.forEach { post -> PostRow(app, post) }
        }
    }
}

/**
 * The Media tab: a grid of the posts with media, [columns] across, read page
 * by page as the list is; sensitive media covered while the reader hides it
 * ([hidesSensitive]).
 */
private fun LazyListScope.mediaRows(
    app: BlueskyApp,
    paged: PagedState<BlueskyPost>,
    pages: PagedItems<BlueskyPost>,
    columns: Int,
    hidesSensitive: Boolean,
    empty: String,
) {
    val rows = BlueskyMediaGrid.rows(paged.items, columns, hidesSensitive)
    val starts = rows.associateBy { it.first().post.uri }
    pagedRows(paged, pages, key = { it.uri }, problemText = { pluginString(errorText(it)) }, empty = empty) { post ->
        starts[post.uri]?.let { row -> MediaGridRow(app, row, columns) }
    }
}

/** One row of the grid; each tile opens its picture in the viewer, or its post for a video or what is covered. */
@Composable
private fun MediaGridRow(app: BlueskyApp, row: List<BlueskyMediaTile>, columns: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        row.forEach { tile -> MediaTile(app, tile, Modifier.weight(1f)) }
        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun MediaTile(app: BlueskyApp, tile: BlueskyMediaTile, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val post = tile.post
    val label = tile.label(currentLanguage())
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(colors.surfaceContainerHighest).clickable {
            if (tile.opensPost) app.openPost(post.uri) else app.host.openMedia(post.media.map { it.toMediaItem(post.url) }, 0) { app.openPost(post.uri) }
        }.clearAndSetSemantics { contentDescription = label; role = Role.Button },
    ) {
        if (tile.covered) {
            Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(PostIcons.VisibilityOff, contentDescription = null)
                Text(
                    pluginString(if (post.isUnavailable) Strings.content_unavailable else Strings.content_warning),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        } else {
            AsyncImage(model = tile.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (tile.isVideo) TileBadge(Modifier.align(Alignment.Center)) { Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White) }
            if (tile.alt != null) TileBadge(Modifier.align(Alignment.BottomStart)) { Text(pluginString(Strings.alt_badge), color = Color.White, fontSize = 12.sp) }
        }
        if (tile.many) TileBadge(Modifier.align(Alignment.TopEnd)) { Icon(PostIcons.Layers, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
    }
}

/**
 * What a tile is announced as, as XTA's grid says it: its author, then its
 * picture's description, "Media" without one, and only "Content warning"
 * for what is covered, whose description is not read out either.
 */
internal fun BlueskyMediaTile.label(language: String): String =
    post.authorName + " · " + (if (covered) Strings.content_warning.get(language) else alt ?: Strings.media.get(language))

/** A mark over a tile, white on a dark ground: a video, a picture's description, more than one picture. */
@Composable
private fun TileBadge(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.padding(6.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.54f)).padding(horizontal = 5.dp, vertical = 3.dp)) {
        content()
    }
}

/**
 * One profile, read once the screen opens, and a paged list per tab read
 * from the AppView, made the first time the tab is shown; the post the
 * author pinned is read on its own beside them (bluesky_profile_store.dart),
 * kept through a reload of the profile that still pins it.
 */
internal class ProfileState(private val app: BlueskyApp, private val actor: String, private val scope: CoroutineScope) {
    data class State(
        val profile: BlueskyProfile? = null,
        val loading: Boolean = true,
        val problem: Problem? = null,
        /** The post the author pinned, at the head of Posts. */
        val pinned: BlueskyPost? = null,
        /** Why the pinned post could not be read, said over the posts. */
        val pinFailure: Throwable? = null,
    )

    private val mutable = MutableStateFlow(State())
    val state: StateFlow<State> = mutable.asStateFlow()

    private val tabs = HashMap<BlueskyProfileTab, PagedItems<BlueskyPost>>()

    init {
        load()
    }

    fun load() {
        scope.launch {
            mutable.update { it.copy(loading = true, problem = null) }
            try {
                val profile = app.client.profile(actor)
                // A handle now naming another account: the old one's pages go.
                if (state.value.profile?.did.let { it != null && it != profile.did }) tabs.clear()
                mutable.update { State(profile, loading = false, pinned = it.pinned?.takeIf { pin -> pin.uri == profile.pinnedPostUri }) }
                readPin(profile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(loading = false, problem = problemOf(e)) }
            }
        }
    }

    /** The pinned post read again, after it could not be. */
    fun retryPin() {
        val profile = state.value.profile ?: return
        scope.launch { readPin(profile) }
    }

    /** [tab]'s posts, once the profile is known. */
    fun pages(tab: BlueskyProfileTab): PagedItems<BlueskyPost>? {
        val profile = state.value.profile ?: return null
        return tabs.getOrPut(tab) { PagedItems(scope, key = { it.uri }) { cursor -> app.client.profileTab(profile, tab, cursor) } }
    }

    private suspend fun readPin(profile: BlueskyProfile) {
        mutable.update { it.copy(pinFailure = null) }
        try {
            val pin = app.client.pinnedPost(profile)
            mutable.update { it.copy(pinned = pin) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutable.update { it.copy(pinFailure = e) }
        }
    }
}
