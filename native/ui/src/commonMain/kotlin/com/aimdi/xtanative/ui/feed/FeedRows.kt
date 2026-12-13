package com.aimdi.xtanative.ui.feed

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.foldToggle
import com.aimdi.xtanative.ui.common.resizing
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.groups_fold_hide_again
import com.aimdi.xtanative.ui.generated.resources.groups_fold_matched
import com.aimdi.xtanative.ui.generated.resources.groups_media_empty
import com.aimdi.xtanative.ui.generated.resources.posts_show_more
import com.aimdi.xtanative.ui.media.MediaGridItems
import com.aimdi.xtanative.ui.media.mediaGrid
import com.aimdi.xtanative.ui.media.rememberMediaGridRows
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.post.ThreadRows
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

/** A thread folded behind why (folded_chain.dart): a tap shows it, and hides it again. */
@Composable
internal fun FoldedThread(thread: XThread, reason: String, actions: PostActions) {
    var open by rememberSaveable(thread.id) { mutableStateOf(false) }
    Column(Modifier.resizing(LocalReducedMotion.current)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).foldToggle(open) { open = !open }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val accent = if (open) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Icon(if (open) GroupIcons.ExpandLess else GroupIcons.VisibilityOffOutlined, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (open) stringResource(Res.string.groups_fold_hide_again) else stringResource(Res.string.groups_fold_matched, reason),
                style = if (open) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
                color = accent,
                modifier = Modifier.weight(1f),
            )
            if (!open) Icon(GroupIcons.ExpandMore, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
        if (open) ThreadRows(thread, actions) else Hairline()
    }
}

/** A thread as a feed shows it: folded behind [fold] when its rules fold it, else whole. */
@Composable
internal fun FeedThread(thread: XThread, fold: String?, actions: PostActions) {
    if (fold != null) FoldedThread(thread, fold, actions) else ThreadRows(thread, actions)
}

/** What a feed's media grid has to say at its foot: reading more, why reading failed, or nothing. */
data class MediaFoot(
    val loading: Boolean,
    val problem: Problem?,
    /** Reads on past a pause the feed made of itself (zen's pages, the place last read); null while there is none. */
    val onContinue: (() -> Unit)? = null,
    val onRetry: () -> Unit,
)

/**
 * How a media grid reads on by itself. A page of posts may bring no photo or
 * video, and then nothing the grid watches would change: so each read's end
 * is looked at, and the next asked for while the grid's end is in sight.
 * Each read is a search for every chunk of the feed, of the fifty X allows
 * an account in a quarter of an hour, so the grid reads on only so far
 * unasked. It rests, with a button to go on, after [restsAfter] reads in a
 * row that brought no media (a feed of words is not read to its end), and
 * after [unaskedReads] reads in a row the reader did nothing for (a feed
 * with a picture every few pages is not read page after page to fill the
 * screen). The reader scrolling the grid starts the second count again;
 * the button starts both.
 */
internal class MediaReads(private val restsAfter: Int = RESTS_AFTER, private val unaskedReads: Int = UNASKED_READS) {
    private var askedAt = -1

    /** Reads in a row that brought nothing to show. */
    var empty by mutableIntStateOf(0)
        private set

    /** Reads in a row the grid asked for by itself, since the reader last scrolled it or asked to go on. */
    var unasked by mutableIntStateOf(0)
        private set

    val rests: Boolean get() = empty >= restsAfter || unasked >= unaskedReads

    /** Whether the grid asks for the next read by itself now: its end is in sight ([nearEnd]), the feed has more, and it does not rest. */
    fun readsOn(nearEnd: Boolean, canLoadMore: Boolean): Boolean = nearEnd && canLoadMore && !rests

    /** A read was asked for with [tiles] in the grid: by the grid itself, unless [byReader]. */
    fun asked(tiles: Int, byReader: Boolean = false) {
        askedAt = tiles
        if (!byReader) unasked++
    }

    /** No read is under way: the one asked for, if any, ended with [tiles] in the grid. */
    fun idle(tiles: Int) {
        if (askedAt < 0) return
        empty = if (tiles > askedAt) 0 else empty + 1
        askedAt = -1
    }

    /** The reader scrolled the grid: it reads on for them again, unless pages without media made it rest. */
    fun moved() {
        unasked = 0
    }

    /** The reader asked to go on. */
    fun goOn() {
        empty = 0
        unasked = 0
    }

    companion object {
        /** A page without media and one more, as XTA's media page looked one page ahead. */
        const val RESTS_AFTER = 2

        /** The reads a grid makes by itself before the reader scrolls on or asks for more. */
        const val UNASKED_READS = 3
    }
}

/**
 * A media grid's [MediaReads], reading on by itself: each time the grid
 * stops loading it looks at how the read ended, and asks [onMore] for the
 * next while its end is in sight ([nearEnd]) and it does not rest.
 * [scrolling] is the grid being scrolled, which is the reader going on.
 */
@Composable
internal fun rememberMediaReads(nearEnd: Boolean, threads: Int, tiles: Int, canLoadMore: Boolean, foot: MediaFoot, scrolling: Boolean, onMore: () -> Unit): MediaReads {
    val reads = remember { MediaReads() }
    LaunchedEffect(scrolling) { if (scrolling) reads.moved() }
    LaunchedEffect(nearEnd, threads, canLoadMore, foot.loading, reads.rests) {
        if (foot.loading) return@LaunchedEffect
        reads.idle(tiles)
        if (reads.readsOn(nearEnd, canLoadMore)) {
            reads.asked(tiles)
            onMore()
        }
    }
    return reads
}

/**
 * A media grid's foot: the read under way, why it failed, a way on while
 * [reads] rests (which reads the next page) or the feed paused itself, that
 * a grid of no [tiles] with nothing more to read has no media, or room.
 */
@Composable
internal fun MediaFootRow(foot: MediaFoot, canLoadMore: Boolean, reads: MediaReads, tiles: Int, onMore: () -> Unit) {
    val problem = foot.problem
    when {
        foot.loading -> LoadingRow()
        problem != null -> ProblemRow(problem, foot.onRetry)
        canLoadMore && reads.rests -> MoreMediaButton {
            reads.goOn()
            reads.asked(tiles, byReader = true)
            onMore()
        }
        !canLoadMore && foot.onContinue != null -> MoreMediaButton(foot.onContinue)
        tiles == 0 && !canLoadMore -> MediaEmpty()
        else -> Box(Modifier.padding(bottom = 48.dp))
    }
}

/**
 * A feed's media alone (XTA's group media page): the photos and videos of the
 * posts it has read, in its order, read on as the grid nears its end; a page
 * that brings no media reads the next. A tap opens the viewer over all of
 * them, which pages on into what [updates] (the feed's threads as they
 * grow) brings as it asks for more.
 */
@Composable
internal fun FeedMediaGrid(
    threads: List<XThread>,
    canLoadMore: Boolean,
    foot: MediaFoot,
    actions: PostActions,
    list: LazyListState,
    contentPadding: PaddingValues,
    onMore: () -> Unit,
    onGalleryMore: () -> Unit,
    updates: Flow<List<XThread>>? = null,
) {
    // Under the wall's screen the same feed is drawn as its cards.
    if (LocalMediaWall.current) {
        WallGrid(threads, canLoadMore, foot, actions, contentPadding, onMore, updates, onGalleryMore)
        return
    }
    val tiles = remember(threads) { MediaGridItems.of(threads) }
    val tileUpdates = remember(updates) { updates?.map(MediaGridItems::of) }
    val grid = rememberMediaGridRows(tiles, actions, tileUpdates, onGalleryMore)
    val nearEnd by remember(list) {
        derivedStateOf {
            val info = list.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
        }
    }
    val reads = rememberMediaReads(nearEnd, threads.size, tiles.size, canLoadMore, foot, list.isScrollInProgress, onMore)
    LazyColumn(state = list, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
        mediaGrid(grid)
        // Resting after pages without media, or paused by the feed itself: a way on, as the list's own pause has.
        item(key = "media-foot", contentType = "footer") { MediaFootRow(foot, canLoadMore, reads, tiles.size, onMore) }
    }
}

@Composable
internal fun MediaEmpty() {
    Text(
        stringResource(Res.string.groups_media_empty),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

/** "Show more" at the grid's foot. */
@Composable
internal fun MoreMediaButton(onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        TextButton(onClick = onClick) { Text(stringResource(Res.string.posts_show_more)) }
    }
}
