package com.aimdi.xtanative.ui.community

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.aimdi.xtanative.core.x.model.XCommunity
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.BoxWithConstraints
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.FeedSkeleton
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.KeepsClearOfStickyHeader
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.ProblemView
import com.aimdi.xtanative.ui.common.ReadingColumn
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.common.XtaTab
import com.aimdi.xtanative.ui.common.countText
import com.aimdi.xtanative.ui.common.currentLocale
import com.aimdi.xtanative.ui.common.datePattern
import com.aimdi.xtanative.ui.common.pointerOnlyFocus
import com.aimdi.xtanative.ui.common.rememberStickyHeaderRoom
import com.aimdi.xtanative.ui.common.scrollToTop
import com.aimdi.xtanative.ui.common.swipeTabs
import com.aimdi.xtanative.ui.feed.feedThreads
import com.aimdi.xtanative.ui.feed.rememberFeedLayout
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.discover_community_about
import com.aimdi.xtanative.ui.generated.resources.discover_community_created
import com.aimdi.xtanative.ui.generated.resources.discover_community_members
import com.aimdi.xtanative.ui.generated.resources.discover_community_rules
import com.aimdi.xtanative.ui.generated.resources.discover_member_count
import com.aimdi.xtanative.ui.generated.resources.discover_no_results
import com.aimdi.xtanative.ui.generated.resources.discover_popular
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_community
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_members
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_next_page_of_tweets
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_tweets
import com.aimdi.xtanative.ui.home.DesktopKeys
import com.aimdi.xtanative.ui.home.DesktopShortcuts
import com.aimdi.xtanative.ui.media.SharedFeedPlayer
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.post.LocalCommunityPage
import com.aimdi.xtanative.ui.post.LocalWindowOpens
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.ThreadRows
import com.aimdi.xtanative.ui.post.clickableOrWindow
import com.aimdi.xtanative.ui.search.DiscoverIcons
import com.aimdi.xtanative.ui.search.LoadMoreNearEnd
import com.aimdi.xtanative.ui.search.PageRows
import com.aimdi.xtanative.ui.search.PersonDivider
import com.aimdi.xtanative.ui.search.PersonRow
import com.aimdi.xtanative.ui.search.pageStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** An X community, read only, as XTA shows one: its header, its Top posts and its About tab. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CommunityScreen(id: String, about: Boolean, actions: PostActions, openMembers: (String) -> Unit, onBack: () -> Unit) {
    val graph = LocalGraph.current
    val vm: CommunityViewModel = viewModel { CommunityViewModel(graph, id, about) }
    val state by vm.ui.collectAsStateWithLifecycle()
    val posts by vm.posts.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val room = rememberStickyHeaderRoom(list, TABS_KEY)
    if (state.tab == CommunityTab.TOP) LoadMoreNearEnd(list, posts, vm::morePosts)
    val layout = rememberFeedLayout(posts.items)
    // The shown tab picked again takes the community back to its top, as Home's timelines do.
    var retaps by rememberSaveable { mutableIntStateOf(0) }
    val reduced = LocalReducedMotion.current
    ScrollsToTop(retaps) { list.scrollToTop(reduced) }
    val pickTab: (CommunityTab) -> Unit = { tab -> if (tab == state.tab) retaps++ else vm.select(tab) }
    // F5 and Ctrl+R read the community's posts again (the community, once it failed); ← → and Ctrl+Tab turn its tabs, as on Home.
    DesktopShortcuts(
        refresh = { if (state.community != null) vm.retryPosts() else if (state.problem != null) vm.load() },
        turn = { by -> if (state.community != null) DesktopKeys.turned(state.tab.ordinal, CommunityTab.entries.size, by)?.let { vm.select(CommunityTab.entries[it]) } },
        jump = { digit -> if (state.community != null) DesktopKeys.pageAt(digit, CommunityTab.entries.size)?.let { pickTab(CommunityTab.entries[it]) } },
        isOpen = { false },
        close = {},
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ColumnTopAppBar(
                navigationIcon = {
                    TopBarBack(onBack)
                },
                title = { TipText(state.community?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val community = state.community
        val problem = state.problem
        val below = Modifier.padding(top = padding.calculateTopPadding())
        when {
            community == null && problem != null -> ProblemView(problem, vm::load, below, context = stringResource(Res.string.problem_unable_to_load_the_community))
            // Posts taking shape in the reading column the community will fill.
            community == null -> Box(below.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                FeedSkeleton(Modifier.widthIn(max = ReadingColumn.MAX_WIDTH.dp), count = 4)
            }
            // Padding, not content padding: the tabs stick below the bar, not under it.
            // The tiles take turns at one player: a video started pauses the one playing.
            else -> SharedFeedPlayer { WithReadingColumn(PaddingValues(bottom = padding.calculateBottomPadding()), list) { column -> KeepsClearOfStickyHeader(room) { LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize().then(below).swipeTabs(CommunityTab.entries, state.tab, vm::select)) {
                item(key = "header", contentType = "header") { CommunityHeader(community) { openMembers(community.id) } }
                stickyHeader(key = TABS_KEY, contentType = "tabs") { CommunityTabs(state.tab, pickTab, room.header) }
                when (state.tab) {
                    CommunityTab.TOP -> {
                        feedThreads(posts.items, layout, actions, keyOf = { "post-" + it.id }) { thread ->
                            CompositionLocalProvider(LocalCommunityPage provides community.id) { ThreadRows(thread, actions, pinnedIds = state.pinnedIds) }
                        }
                        pageStatus(posts, Res.string.discover_no_results, vm::retryPosts, vm::morePosts, firstFailed = Res.string.problem_unable_to_load_the_tweets, moreFailed = Res.string.problem_unable_to_load_the_next_page_of_tweets, rows = PageRows.POSTS)
                    }
                    CommunityTab.ABOUT -> item(key = "about", contentType = "about") { CommunityAbout(community) }
                }
            } } } }
        }
    }
}

/** The key of the community's sticky tabs in its list. */
private const val TABS_KEY = "tabs"

/** A community's members, each opening their profile. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityMembersScreen(id: String, actions: PostActions, onBack: () -> Unit) {
    val graph = LocalGraph.current
    val vm: CommunityMembersViewModel = viewModel { CommunityMembersViewModel(graph, id) }
    val members by vm.members.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    LoadMoreNearEnd(list, members, vm::more)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ColumnTopAppBar(
                navigationIcon = {
                    TopBarBack(onBack)
                },
                title = { Text(stringResource(Res.string.discover_community_members)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        WithReadingColumn(padding, list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(members.items, key = { _, user -> user.id }, contentType = { _, _ -> "person" }) { index, user ->
                PersonRow(user, onOpen = { actions.openUser(user.screenName, user.id) })
                if (index < members.items.lastIndex) PersonDivider()
            }
            pageStatus(
                members,
                Res.string.discover_no_results,
                vm::retry,
                vm::more,
                icon = DiscoverIcons.Groups,
                firstFailed = Res.string.problem_unable_to_load_the_members,
                moreFailed = Res.string.problem_unable_to_load_the_members,
            )
        } }
    }
}

/** A community in a list, as XTA's community tile: its banner, name and member count. */
@Composable
fun CommunityRow(community: XCommunity, onOpen: () -> Unit) {
    // Ctrl+click and a middle click open the community in a window of its own, on the desktop.
    val windows = LocalWindowOpens.current
    Row(
        Modifier.fillMaxWidth().clickableOrWindow(windows?.let { open -> { open.community(community.id) } }, onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A banner is about three times as wide as it is tall: shown in that shape, not cut to a square.
        Box(
            Modifier.size(width = BANNER_THUMB_WIDTH, height = BANNER_THUMB_HEIGHT).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            val banner = community.bannerUrl
            if (banner == null) {
                Icon(DiscoverIcons.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                AsyncImage(model = banner, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            TipText(community.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(memberCount(community), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "20.7K members", the number as the app writes counts in the reader's language ([countText]). */
@Composable
private fun memberCount(community: XCommunity): String {
    val count = community.memberCount.coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    return pluralStringResource(Res.plurals.discover_member_count, count, countText(community.memberCount.coerceAtLeast(0)))
}

/** A community's banner in a list: its own shape, about 3:1, at the height of a row's two lines. */
private val BANNER_THUMB_WIDTH = 96.dp
private val BANNER_THUMB_HEIGHT = 32.dp

/** Banner, name, topic and the start of the description; the member count opens the members. */
@Composable
private fun CommunityHeader(community: XCommunity, onMembers: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        community.bannerUrl?.let { banner ->
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = banner,
                    // The name is the line under it.
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(CommunityPage.bannerHeight(maxWidth.value).dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Text(community.name, style = MaterialTheme.typography.titleLarge)
            community.topic?.let { topic ->
                Text(topic, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // In full, and only here: X keeps a community's description short, so About does not say it again.
            CommunityPage.description(community)?.let { description ->
                SelectionContainer(Modifier.pointerOnlyFocus()) { Text(description, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onMembers).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val faces = CommunityPage.faces(community)
            faces.forEach { url -> Avatar(url, 24.dp, Modifier.padding(end = 4.dp)) }
            Text(
                memberCount(community),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = if (faces.isEmpty()) 0.dp else 4.dp),
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CommunityTabs(selected: CommunityTab, onSelect: (CommunityTab) -> Unit, modifier: Modifier = Modifier) {
    TabRow(
        selectedTabIndex = selected.ordinal,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        divider = { Hairline() },
    ) {
        CommunityTab.entries.forEach { tab ->
            XtaTab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = {
                    Text(stringResource(if (tab == CommunityTab.TOP) Res.string.discover_popular else Res.string.discover_community_about))
                },
                selectedContentColor = MaterialTheme.colorScheme.onBackground,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The rules and when the community was made; the description is the header's, just above. */
@Composable
private fun CommunityAbout(community: XCommunity) {
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        val rules = CommunityPage.numberedRules(community)
        if (rules.isNotEmpty()) {
            Text(
                stringResource(Res.string.discover_community_rules),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            rules.forEach { (number, rule) ->
                Row(Modifier.padding(vertical = 8.dp)) {
                    Text(number.toString(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.widthIn(min = 32.dp).padding(end = 4.dp))
                    Text(rule)
                }
            }
        }
        community.createdAt?.let { created ->
            Text(
                stringResource(Res.string.discover_community_created, dayText(created)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/** "Oct 12, 2026", as the reader's locale writes a day. */
@Composable
private fun dayText(then: Instant): String {
    val locale = currentLocale()
    return DateTimeFormatter.ofPattern(datePattern(locale, "yMMMd"), locale).format(then.atZone(ZoneId.systemDefault()))
}
