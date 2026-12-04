package com.aimdi.xtanative.ui.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.agoText
import com.aimdi.xtanative.ui.media.GridTile
import com.aimdi.xtanative.ui.media.MediaGridItems
import com.aimdi.xtanative.ui.media.MediaGridRows
import com.aimdi.xtanative.ui.media.WallTile
import com.aimdi.xtanative.ui.media.WallTiles
import com.aimdi.xtanative.ui.media.rememberMediaGridRows
import com.aimdi.xtanative.ui.post.PostActions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Whether a feed's media are drawn as a wall ([WallGrid]) rather than the
 * media grid: true under the wall's screen, false everywhere else.
 */
internal val LocalMediaWall = staticCompositionLocalOf { false }

/** The narrowest a wall's tile is drawn: the window's width decides how many stand side by side. */
private val WALL_TILE_MIN = 220.dp
private val WALL_GAP = 16.dp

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
) {
    val tiles = remember(threads) { MediaGridItems.of(threads) }
    val tileUpdates = remember(updates) { updates?.map(MediaGridItems::of) }
    val grid = rememberMediaGridRows(tiles, actions, tileUpdates, onMore)
    val wall = remember(tiles) { WallTiles.of(tiles) }
    val state = rememberLazyStaggeredGridState()
    val nearEnd by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.maxOfOrNull { it.index } ?: 0) >= info.totalItemsCount - 6
        }
    }
    val reads = remember { MediaReads() }
    LaunchedEffect(nearEnd, threads.size, canLoadMore, foot.loading) {
        if (foot.loading) return@LaunchedEffect
        reads.idle(tiles.size)
        if (nearEnd && canLoadMore && !reads.rests) {
            reads.asked(tiles.size)
            onMore()
        }
    }
    Box(Modifier.fillMaxSize().padding(contentPadding)) {
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(WALL_TILE_MIN),
            state = state,
            contentPadding = PaddingValues(WALL_GAP),
            verticalItemSpacing = WALL_GAP,
            horizontalArrangement = Arrangement.spacedBy(WALL_GAP),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(wall, key = { it.item.key }, contentType = { "tile" }) { tile -> WallCard(tile, grid, actions) }
            item(key = "media-foot", contentType = "footer", span = StaggeredGridItemSpan.FullLine) {
                val problem = foot.problem
                when {
                    foot.loading -> LoadingRow()
                    problem != null -> ProblemRow(problem, foot.onRetry)
                    canLoadMore && reads.rests -> MoreMediaButton {
                        reads.goOn()
                        reads.asked(tiles.size)
                        onMore()
                    }
                    !canLoadMore && foot.onContinue != null -> MoreMediaButton(foot.onContinue)
                    tiles.isEmpty() && !canLoadMore -> MediaEmpty()
                    else -> Box(Modifier.padding(bottom = 48.dp))
                }
            }
        }
    }
}

/** A wall's card: the picture as the media grid draws its tile, and under it the post's words, its author and its age, which open the post. */
@Composable
private fun WallCard(tile: WallTile, grid: MediaGridRows, actions: PostActions) {
    val item = tile.item
    val post = item.post
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Box {
            GridTile(item, tile.index, grid, Modifier.fillMaxWidth().aspectRatio(grid.plan.look.aspectOf(item)), read = true)
            if (tile.count > 1) {
                // How many pictures the post has: the viewer pages through them.
                Text(
                    tile.count.toString(),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.54f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .clearAndSetSemantics {},
                )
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
                Text(agoText(post.createdAt), style = MaterialTheme.typography.labelMedium, color = quiet, maxLines = 1)
            }
        }
    }
}
