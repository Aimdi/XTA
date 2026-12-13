package com.aimdi.xtanative.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.LocalPostCache
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.GridSkeleton
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.ProblemView
import com.aimdi.xtanative.ui.common.ShowMediaTile
import com.aimdi.xtanative.ui.common.agoText
import com.aimdi.xtanative.ui.common.mediaShown
import com.aimdi.xtanative.ui.common.rememberPicture
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_filter_count
import com.aimdi.xtanative.ui.generated.resources.pattern_label_comma_value
import com.aimdi.xtanative.ui.generated.resources.reader_gif
import com.aimdi.xtanative.ui.generated.resources.reader_media
import com.aimdi.xtanative.ui.generated.resources.reader_media_next
import com.aimdi.xtanative.ui.generated.resources.reader_media_previous
import com.aimdi.xtanative.ui.generated.resources.reader_video
import com.aimdi.xtanative.ui.media.GridTile
import com.aimdi.xtanative.ui.media.MediaGridItem
import com.aimdi.xtanative.ui.media.MediaGridItems
import com.aimdi.xtanative.ui.media.MediaGridRows
import com.aimdi.xtanative.ui.media.MediaIcons
import com.aimdi.xtanative.ui.media.WallTile
import com.aimdi.xtanative.ui.media.WallTiles
import com.aimdi.xtanative.ui.media.rememberMediaGridRows
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.NetworkPost
import com.aimdi.xtanative.ui.plugins.NetworkPostActions
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.pluginstore.LocalPlugins
import com.aimdi.xtanative.ui.post.Mutes
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.loadsManually
import com.aimdi.xtanative.ui.post.muteList
import com.aimdi.xtanative.ui.post.reason
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Whether a feed's media are drawn as a wall ([WallGrid]) rather than the
 * media grid: true under the wall's screen, false everywhere else.
 */
internal val LocalMediaWall = staticCompositionLocalOf { false }

/** The narrowest a wall's tile is drawn: the window's width decides how many stand side by side. */
private val WALL_TILE_MIN = 220.dp
private val WALL_GAP = 16.dp

/**
 * Whether the wall stands in a narrow window (a phone held upright): its
 * tiles are smaller and closer there, so two still stand side by side.
 */
internal val LocalWallNarrow = staticCompositionLocalOf { false }

/** Grows each time the source shown is picked again: its wall goes back to the top, as a tab tapped twice does. */
internal val LocalWallToTop = compositionLocalOf { 0 }

/** [state] back at its top each time the source shown is picked again ([LocalWallToTop]). */
@Composable
private fun WallToTop(state: LazyStaggeredGridState) {
    val reduced = LocalReducedMotion.current
    ScrollsToTop(LocalWallToTop.current) { if (reduced) state.scrollToItem(0) else state.animateScrollToItem(0) }
}

@Composable
private fun wallTile(): Dp = if (LocalWallNarrow.current) 150.dp else WALL_TILE_MIN

@Composable
private fun wallGap(): Dp = if (LocalWallNarrow.current) 8.dp else WALL_GAP

/**
 * A feed's pictures and videos as a wall: one card a post, its first picture
 * at its own shape over what the post says, who wrote it and when, as many
 * side by side as the window has room for. A tap on the picture opens the
 * viewer over every picture of the feed; a tap under it opens the post.
 * Reads on by itself as [FeedMediaGrid] does, and rests as it does.
 */
@Composable
internal fun WallGrid(
    threads: List<XThread>,
    canLoadMore: Boolean,
    foot: MediaFoot,
    actions: PostActions,
    contentPadding: PaddingValues,
    onMore: () -> Unit,
    updates: Flow<List<XThread>>? = null,
    onGalleryMore: () -> Unit = onMore,
) {
    val tiles = remember(threads) { MediaGridItems.of(threads) }
    val tileUpdates = remember(updates) { updates?.map(MediaGridItems::of) }
    val grid = rememberMediaGridRows(tiles, actions, tileUpdates, onGalleryMore)
    val wall = remember(tiles) { WallTiles.of(tiles) }
    val state = rememberLazyStaggeredGridState()
    WallToTop(state)
    val nearEnd by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.maxOfOrNull { it.index } ?: 0) >= info.totalItemsCount - 6
        }
    }
    val reads = rememberMediaReads(nearEnd, threads.size, tiles.size, canLoadMore, foot, state.isScrollInProgress, onMore)
    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(wallTile()),
            state = state,
            contentPadding = PaddingValues(wallGap()),
            verticalItemSpacing = wallGap(),
            horizontalArrangement = Arrangement.spacedBy(wallGap()),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(wall, key = { it.item.key }, contentType = { "tile" }) { tile -> WallCard(tile, tiles, grid, actions) }
            item(key = "media-foot", contentType = "footer", span = StaggeredGridItemSpan.FullLine) {
                MediaFootRow(foot, canLoadMore, reads, tiles.size, onMore)
            }
        }
    }
}

/**
 * Pictures and videos the device already holds ([items], a Saved folder's)
 * as a wall: nothing is read, so nothing loads at its end.
 */
@Composable
internal fun KeptWall(items: List<MediaGridItem>, actions: PostActions) {
    if (items.isEmpty()) {
        MediaEmpty()
        return
    }
    val posts = LocalPostCache.current
    // "Open post" under a card draws the kept post at once.
    LaunchedEffect(items) { items.forEach { posts.remember(it.post) } }
    val grid = rememberMediaGridRows(items, actions)
    val wall = remember(items) { WallTiles.of(items) }
    val state = rememberLazyStaggeredGridState()
    WallToTop(state)
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(wallTile()),
        state = state,
        contentPadding = PaddingValues(wallGap()),
        verticalItemSpacing = wallGap(),
        horizontalArrangement = Arrangement.spacedBy(wallGap()),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(wall, key = { it.item.key }, contentType = { "tile" }) { tile -> WallCard(tile, items, grid, actions) }
    }
}

/** A wall's card: the picture as the media grid draws its tile, and under it the post's words, its author and its age, which open the post. */
@Composable
private fun WallCard(tile: WallTile, all: List<MediaGridItem>, grid: MediaGridRows, actions: PostActions) {
    val item = tile.item
    val post = item.post
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        // The card keeps its first picture's shape while it pages, as Folo's cards do.
        Box(Modifier.fillMaxWidth().aspectRatio(grid.plan.look.aspectOf(item))) {
            WallPages(tile.count) { page ->
                val at = tile.pages[page]
                all.getOrNull(at)?.let { GridTile(it, at, grid, Modifier.fillMaxSize(), read = true) }
            }
        }
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { actions.openPost(post.id) }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item.excerpt?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.author.avatarUrl, 18.dp)
                Text(
                    post.author.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                WallAge(post.createdAt, quiet)
            }
        }
    }
}

/**
 * A card's "5m", in [color]. It moves on at each whole minute ([agoText]):
 * read here, a tick redraws this word alone, not the card around it, whose
 * pages, picture and words stay as they are.
 */
@Composable
private fun WallAge(then: Instant?, color: Color) {
    Text(agoText(then), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** What a plugin's wall has read: its posts, whether it is reading, and why its last read failed. */
private data class PluginWallState(val posts: List<NetworkPost> = emptyList(), val loaded: Boolean = false, val loading: Boolean = true, val problem: Problem? = null)

/** A plugin's posts a wall can show, decided apart from its grid. */
internal object PluginWallPosts {
    /**
     * Of [posts], those with a picture or a video to stand as a card, each
     * once: one behind a content warning is left to its own timeline, where
     * the reader opens it knowingly.
     */
    fun shown(posts: List<NetworkPost>): List<NetworkPost> = posts.filter { it.media.isNotEmpty() && it.warning == null }.distinctBy { it.id }

    /** A card's words: the post's title where it has one, else what it says, on one line; null when it says nothing. */
    fun words(post: NetworkPost): String? =
        (post.title?.takeIf { it.isNotBlank() } ?: post.text.joinToString("") { it.text }).replace(SPACES, " ").trim().ifEmpty { null }

    private val SPACES = Regex("\\s+")
}

/**
 * The accounts followed in plugin [source] as a wall: what its feed answers
 * ([PluginFeeds.posts]), read again each time [reads] grows. A card's
 * picture opens the plugin's viewer over the post's media, its words the
 * post, as the plugin's row in a timeline does.
 */
@Composable
internal fun PluginWall(source: String, reads: Int) {
    val feeds = LocalPlugins.current.feeds
    val plugin = rememberRunningPlugins()[source]
    val actions = plugin?.postActions ?: rememberLinkActions(source)
    val mutes = muteList()
    var state by remember(source) { mutableStateOf(PluginWallState()) }
    var retried by remember(source) { mutableIntStateOf(0) }
    val first = remember(source) { reads }
    LaunchedEffect(source, reads, retried) {
        state = state.copy(loading = true, problem = null)
        state = try {
            PluginWallState(feeds.posts(source, SourceAsk(followed = true), force = reads > first || retried > 0), loaded = true, loading = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.copy(loading = false, problem = Problem.of(e))
        }
    }
    val shown = remember(state.posts, mutes) { PluginWallPosts.shown(state.posts).filter { Mutes.reason(mutes, source, it) == null } }
    val problem = state.problem
    when {
        shown.isEmpty() && problem != null -> ProblemView(problem, { retried++ })
        shown.isEmpty() && !state.loaded -> GridSkeleton(Modifier.padding(wallGap()))
        shown.isEmpty() -> MediaEmpty()
        else -> Box(Modifier.fillMaxSize()) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(wallTile()),
                state = rememberLazyStaggeredGridState().also { WallToTop(it) },
                contentPadding = PaddingValues(wallGap()),
                verticalItemSpacing = wallGap(),
                horizontalArrangement = Arrangement.spacedBy(wallGap()),
                modifier = Modifier.fillMaxSize(),
            ) {
                // A read again that failed says so over the cards the last one brought, where it is seen.
                if (problem != null) {
                    item(key = "problem", span = StaggeredGridItemSpan.FullLine) { ProblemRow(problem, { retried++ }) }
                }
                items(shown, key = { it.id }, contentType = { "tile" }) { post -> PluginWallCard(post, actions) }
            }
            // Reading again with cards on view: a line along the top says so.
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

/** A plugin's post as a wall's card: its first picture at its own shape, and under it its words, its author and its age. */
@Composable
private fun PluginWallCard(post: NetworkPost, actions: NetworkPostActions) {
    val media = post.media.first()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val url = media.tileUrl
    var revealed by remember(post.id) { mutableStateOf(false) }
    val shown = !loadsManually() || mediaShown(url, revealed) { revealed = true }
    val aspect = (media.aspectRatio ?: 1f).let { if (it.isFinite() && it > 0f) it.coerceIn(0.5f, 2f) else 1f }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().aspectRatio(aspect).background(Color.Black)) {
            if (!shown) {
                ShowMediaTile(stringResource(Res.string.reader_media), MediaIcons.ImageOutlined, onShow = { revealed = true }, modifier = Modifier.fillMaxSize(), compact = true)
            } else {
                WallPages(post.media.size) { page ->
                    val shownMedia = post.media[page]
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = rememberPicture(shownMedia.tileUrl),
                            contentDescription = wallMediaSaid(shownMedia),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clickable(role = Role.Button) { actions.openMedia(post, page) },
                        )
                        if (shownMedia.kind != MediaItem.Kind.PHOTO) {
                            Box(Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.54f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                    }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { actions.open(post) }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            remember(post) { PluginWallPosts.words(post) }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(post.avatarUrl, 18.dp)
                Text(
                    post.authorName,
                    style = MaterialTheme.typography.labelMedium,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                )
                WallAge(post.createdAt, quiet)
            }
        }
    }
}

/**
 * A card's pictures, [count] of them, one at a time ([page] draws each):
 * swiped through on a touch screen, turned with ‹ and › under a mouse, the
 * place told by the badge in the corner and the dots along the foot. One
 * picture is drawn alone, with nothing to turn.
 */
@Composable
private fun WallPages(count: Int, page: @Composable (Int) -> Unit) {
    if (count <= 1) {
        page(0)
        return
    }
    val pager = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    // Under the keyboard too: a picture focused shows ‹ and ›, which Tab then reaches.
    var focused by remember { mutableStateOf(false) }
    val turn: (Int) -> Unit = { by -> scope.launch { pager.animateScrollToPage((pager.currentPage + by).coerceIn(0, count - 1)) } }
    Box(Modifier.fillMaxSize().hoverable(hover).onFocusChanged { focused = it.hasFocus }) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { at -> page(at) }
        WallCount(stringResource(Res.string.home_filter_count, pager.currentPage + 1, count), Modifier.align(Alignment.TopEnd))
        WallDots(count, pager.currentPage, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
        if (hovered || focused) {
            val colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.54f), contentColor = Color.White)
            Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pager.currentPage > 0) {
                    IconTip(stringResource(Res.string.reader_media_previous)) {
                        FilledIconButton(onClick = { turn(-1) }, colors = colors, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(Res.string.reader_media_previous))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (pager.currentPage < count - 1) {
                    IconTip(stringResource(Res.string.reader_media_next)) {
                        FilledIconButton(onClick = { turn(1) }, colors = colors, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.reader_media_next))
                        }
                    }
                }
            }
        }
    }
}

/** Where a card's pages are: a dot each, the one shown filled; read out by the badge instead. */
@Composable
private fun WallDots(count: Int, current: Int, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.38f)).padding(horizontal = 6.dp, vertical = 4.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(count.coerceAtMost(MAX_DOTS)) { at ->
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (at == current.coerceAtMost(MAX_DOTS - 1)) Color.White else Color.White.copy(alpha = 0.45f)))
        }
    }
}

/** The most dots a card draws: a post of many pictures says where it is by its badge. */
private const val MAX_DOTS = 8

/** Which of a card's pictures is shown, of how many: the viewer pages through them all. */
@Composable
private fun WallCount(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier
            .padding(8.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.54f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * What a screen reader hears of a wall's picture: its description, or
 * "Media"; a video or a GIF says so first, as the play sign over it shows.
 */
@Composable
private fun wallMediaSaid(media: MediaItem): String {
    val described = media.alt?.takeIf { it.isNotBlank() }
    val kind = when (media.kind) {
        MediaItem.Kind.PHOTO -> null
        MediaItem.Kind.VIDEO -> stringResource(Res.string.reader_video)
        MediaItem.Kind.GIF -> stringResource(Res.string.reader_gif)
    }
    return when {
        kind == null -> described ?: stringResource(Res.string.reader_media)
        described == null -> kind
        else -> stringResource(Res.string.pattern_label_comma_value, kind, described)
    }
}
