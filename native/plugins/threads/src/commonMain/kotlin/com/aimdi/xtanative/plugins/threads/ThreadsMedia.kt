package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.store.settings.MediaPrefs
import com.aimdi.xtanative.ui.common.AltBadge
import com.aimdi.xtanative.ui.common.AltTextDialog
import com.aimdi.xtanative.ui.plugins.LocalMediaSave
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.MediaPager
import com.aimdi.xtanative.ui.plugins.MediaTiles
import com.aimdi.xtanative.ui.plugins.onContextClick
import com.aimdi.xtanative.ui.plugins.pluginEdgeColor
import com.aimdi.xtanative.ui.plugins.pluginString
import kotlin.math.roundToInt

private val MediaShape = RoundedCornerShape(16.dp)

/**
 * A post's pictures and videos (threads_media.dart): one at its own shape
 * across the width, several along one row at one height that scrolls
 * sideways, the next one's edge in view, with a dot for each under it. A tap opens the app's viewer at
 * that one, with Open post where the post [opens] on a tap; in a
 * conversation ([LocalThreadsGallery]) among all its pictures. Each tile loads
 * the size Meta offers that fills its pixels ([ThreadsMediaItems.tile]); the
 * viewer shows, and a download saves, the largest.
 */
@Composable
internal fun ThreadsPostMedia(app: ThreadsApp, post: ThreadsPost, modifier: Modifier = Modifier, opens: Boolean = true) {
    val media = post.media
    if (media.isEmpty()) return
    val settings by app.prefs.collectAsState()
    val quality = settings[MediaPrefs.videoQuality]
    val gallery = LocalThreadsGallery.current
    var revealed by rememberSaveable(post.id) { mutableStateOf(false) }
    if (!revealed && ThreadsMediaCover.covers(post, settings)) return MediaCover(modifier, post.mediaCoverWords) { revealed = true }
    var holding by remember(post) { mutableStateOf<Int?>(null) }
    var describing by remember(post) { mutableStateOf<String?>(null) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val layout = ThreadsStrip.layout(width, media.map { it.aspectRatio })
        val items = remember(post, quality, layout) {
            media.indices.map { ThreadsMediaItems.tile(post, media[it], quality, layout.widths[it].roundToInt(), layout.height.roundToInt()) }
        }
        val tile: @Composable (Int, Modifier) -> Unit = { index, sized ->
            CompositionLocalProvider(LocalMediaSave provides { item: MediaItem -> app.saveMedia(post, index, item) }) {
                MediaTile(items[index], index + 1, media.size, sized, onHold = { holding = index }) { app.openMedia(post, index, opens, gallery) }
            }
        }
        if (media.size == 1) {
            tile(0, Modifier.fillMaxWidth().aspectRatio(ThreadsStrip.plugin(media.single().aspectRatio)))
        } else {
            val toDp = { px: Float -> with(density) { px.toDp() } }
            val row = rememberLazyListState()
            val shown by remember(row, layout.widths) {
                derivedStateOf {
                    val first = row.firstVisibleItemIndex
                    ThreadsStrip.shown(first, row.firstVisibleItemScrollOffset, layout.widths.getOrElse(first) { 0f }, !row.canScrollForward, layout.widths.size)
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(toDp(layout.height))) {
                    LazyRow(Modifier.fillMaxSize(), state = row, horizontalArrangement = Arrangement.spacedBy(ThreadsStrip.GAP.dp)) {
                        itemsIndexed(media, key = { index, item -> "$index:${item.url}" }) { index, _ ->
                            tile(index, Modifier.width(toDp(layout.widths[index])).height(toDp(layout.height)))
                        }
                    }
                    Text(
                        "${shown + 1} / ${media.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clearAndSetSemantics {},
                    )
                }
                StripDots(shown, layout.widths.size)
            }
        }
        holding?.let { index ->
            ThreadsMediaSheet(app, post, index, items, opens, onDescribe = { describing = items[index].description }) { holding = null }
        }
    }
    describing?.let { AltTextDialog(it) { describing = null } }
}

/** Which of a row's tiles is in view, as a dot for each: more than XTA draws, so a reader sees how many there are and where they are. */
@Composable
private fun StripDots(shown: Int, count: Int) {
    val on = MaterialTheme.colorScheme.onSurfaceVariant
    val off = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(count) { index -> Box(Modifier.size(6.dp).clip(CircleShape).background(if (index == shown) on else off)) }
    }
}

/**
 * One tile, as XTA's (plugin_post_media.dart): a video plays in place as
 * the app's X videos do, under Settings › Media, its ⋮ menu's Download
 * naming the file as [ThreadsMediaFiles] does; a described picture carries
 * "ALT", one without a description is named by its [place] of [count], and a
 * long press offers what can be done with it ([ThreadsMediaSheet]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(item: MediaItem, place: Int, count: Int, modifier: Modifier, onHold: () -> Unit, onClick: () -> Unit) {
    if (item.kind != MediaItem.Kind.PHOTO) return MediaTiles(listOf(item), onOpen = { onClick() }, modifier = modifier.onContextClick(onHold), playing = true)
    var describing by remember { mutableStateOf(false) }
    val description = item.description
    val named = description ?: if (count > 1) pluginString(Strings.media_picture_of, place, count) else pluginString(Strings.media_picture)
    Box(
        modifier
            .clip(MediaShape)
            .border(Dp.Hairline, pluginEdgeColor(), MediaShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .onContextClick(onHold)
            .combinedClickable(onClick = onClick, onLongClick = onHold, onLongClickLabel = pluginString(Strings.more_options)),
    ) {
        AsyncImage(
            model = item.tileUrl,
            contentDescription = named,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
            modifier = Modifier.fillMaxSize(),
        )
        if (description != null) AltBadge({ describing = true }, Modifier.align(Alignment.BottomStart))
    }
    if (describing && description != null) AltTextDialog(description) { describing = false }
}

/**
 * The viewer the post's media opened in: the app's, with each video's
 * qualities in its menu and Download saving the one shown through the app's
 * downloads, named after the post ([ThreadsMediaFiles]).
 */
@Composable
internal fun ThreadsMediaScreen(app: ThreadsApp, route: ThreadsRoute.Media) {
    val viewed = app.shelf.viewed(route.media)
    val post = viewed?.post
    MediaPager(
        viewed?.items.orEmpty(),
        route.start,
        onClose = app.host::back,
        qualities = viewed?.qualities.orEmpty(),
        onDownload = { item -> viewed?.source?.let { app.saveMedia(it, viewed.items.indexOf(item).coerceAtLeast(0), item) } ?: app.host.download(item) },
        onOpenPost = post?.let { { app.openPost(it) } },
    )
}

/** The posts of the conversation on screen, in order, whose pictures a viewer opened there swipes through; null elsewhere. */
internal val LocalThreadsGallery = staticCompositionLocalOf<List<ThreadsPost>?> { null }

/** A little space under what is above: the gap between a post's parts. */
internal val PartGap = 10.dp

internal fun Modifier.partGap(): Modifier = padding(top = PartGap)
