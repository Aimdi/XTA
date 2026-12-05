package com.aimdi.xtanative.plugins.hackernews

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.hackernews.HnComment
import com.aimdi.xtanative.networks.hackernews.HnStory
import com.aimdi.xtanative.networks.hackernews.HnTextLink
import com.aimdi.xtanative.networks.hackernews.HnThreadReader
import com.aimdi.xtanative.ui.common.FeedSkeleton
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.agoText
import com.aimdi.xtanative.ui.plugins.LinkedText
import com.aimdi.xtanative.ui.plugins.NetworkProblemView
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginReadingWidth
import com.aimdi.xtanative.ui.plugins.PluginScaffold
import com.aimdi.xtanative.ui.plugins.TextRun
import com.aimdi.xtanative.ui.plugins.pluginPlural
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.problemOf
import com.aimdi.xtanative.ui.plugins.rememberKept
import com.aimdi.xtanative.ui.post.PostIcons

/**
 * A story and its comments (hn_story_screen.dart): the story's title, site,
 * points, author and age, its text, then each comment in a bubble tinted by
 * its depth; a tap on one folds its replies away, or back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HnStoryScreen(app: HnApp, id: Long) {
    val reader = rememberKept("hn-story:$id") { scope -> HnThreadReader(app.client, id, app.seen(id), scope).also { it.refresh() } }
    val state by reader.state.collectAsState()
    var collapsed by rememberSaveable(stateSaver = listSaver(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(emptySet<Long>()) }
    val thread = state.value
    val url = thread?.story?.url
    PluginScaffold(
        title = pluginString(Strings.comments),
        onBack = app.host::back,
        column = PluginReadingWidth,
        actions = {
            if (url != null) IconTip(pluginString(Strings.open_article)) { IconButton(onClick = { app.host.openLink(url) }) { Icon(PostIcons.OpenInNew, pluginString(Strings.open_article)) } }
            // The story's sheet, as a long press on its row opens it: Saved, its note, its page shared or opened.
            thread?.story?.let { story -> IconTip(pluginString(Strings.more_options)) { IconButton(onClick = { app.openMenu(story) }) { Icon(Icons.Filled.MoreVert, pluginString(Strings.more_options)) } } }
        },
    ) { padding ->
        val rows = remember(thread, collapsed) { HnComment.visible(thread?.comments.orEmpty(), collapsed) }
        PullToRefreshBox(isRefreshing = state.loading && state.loaded, onRefresh = reader::refresh, modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            val scroll = rememberLazyListState()
            PluginReadingColumn(PaddingValues(bottom = padding.calculateBottomPadding() + 48.dp), scroll) { column -> LazyColumn(modifier = Modifier.fillMaxSize(), state = scroll, contentPadding = column) {
                thread?.let { item(key = "lead") { Lead(app, it.story) } }
                val error = state.error
                when {
                    state.loading && rows.isEmpty() -> item(key = "loading") { FeedSkeleton() }
                    error != null -> item(key = "problem") { NetworkProblemView(problemOf(error), app.network, reader::refresh) }
                }
                items(rows, key = { (comment, _) -> comment.id }) { (comment, depth) ->
                    val folded = comment.id in collapsed
                    CommentBubble(comment, depth, folded) { collapsed = if (folded) collapsed - comment.id else collapsed + comment.id }
                }
            } }
        }
    }
}

/** The story over its comments: title, site, points, author (to their page) and age, then its text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Lead(app: HnApp, story: HnStory) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
            Text(story.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            story.host?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(pluginPlural(Strings.points, story.score, story.score))
                story.author?.let { author -> Text(pluginString(Strings.by, author), color = HnBrand, modifier = Modifier.minimumInteractiveComponentSize().clickable(role = Role.Button) { app.openUser(author) }) }
                agoText(story.createdAt).takeIf { it.isNotEmpty() }?.let { Text(it) }
            }
        }
        Hairline()
        if (story.text.isNotEmpty()) HnText(story.text, story.links, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp))
    }
}

/**
 * One comment, flat on the page: a line of its depth's hue down its left
 * edge, indented a step a level up to eight, the
 * author set apart from when it was written and, folded, how many replies
 * it holds; deleted ones keep a grey line.
 */
@Composable
private fun CommentBubble(comment: HnComment, depth: Int, folded: Boolean, onToggle: () -> Unit) {
    val ground = MaterialTheme.colorScheme.background
    val dark = ground.luminance() < 0.5f
    val hue = Hues[depth % Hues.size]
    val line = if (comment.deleted) MaterialTheme.colorScheme.outlineVariant else hue.copy(alpha = if (dark) 0.6f else 0.5f).compositeOver(ground)
    Column(
        Modifier
            .padding(start = 12.dp + 12.dp * depth.coerceIn(0, 8), end = 12.dp, top = 3.dp, bottom = 3.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onToggle)
            .drawBehind { drawRect(line, size = Size(2.dp.toPx(), size.height)) }
            .semantics { if (folded) expand { onToggle(); true } else collapse { onToggle(); true } }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(header(comment, folded), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!folded && !comment.deleted && comment.text.isNotEmpty()) {
            HnText(comment.text, comment.links, Modifier.padding(top = 4.dp))
        }
    }
}

/** "author · when · N comments": the name set apart, so a thread can be followed by who is speaking. */
@Composable
private fun header(comment: HnComment, folded: Boolean) = buildAnnotatedString {
    val author = comment.author.takeUnless { comment.deleted }
    if (author == null) append(pluginString(Strings.deleted)) else withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) { append(author) }
    agoText(comment.createdAt).takeIf { it.isNotEmpty() }?.let { append(" · $it") }
    if (folded && comment.children.isNotEmpty()) append(" · " + pluginPlural(Strings.comment_count, comment.children.size, comment.children.size))
}

/** One hue per reply level, cycling: X's own accent family, as XTA's comment bubbles take it. */
private val Hues = listOf(Color(0xFF1D9BF0), Color(0xFF7856FF), Color(0xFF00BA7C), Color(0xFFFFAD1F), Color(0xFFF91880), Color(0xFFFF7A00))

/** Hacker News text with its links tappable where they stand, opening as the app opens links (a Hacker News one on this plugin's screens). */
@Composable
internal fun HnText(text: String, links: List<HnTextLink>, modifier: Modifier = Modifier) {
    val runs = remember(text, links) { HnRuns.of(text, links) }
    LinkedText(runs, onMention = {}, onTag = {}, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

internal object HnRuns {
    /** [text] as runs, each of its [links] a link where it stands; one overlapping another before it stays plain. */
    fun of(text: String, links: List<HnTextLink>): List<TextRun> {
        val kept = links.filter { it.start >= 0 && it.end <= text.length && it.end > it.start }.sortedBy { it.start }
            .fold(emptyList<HnTextLink>()) { taken, link -> if (taken.isNotEmpty() && link.start < taken.last().end) taken else taken + link }
        val (at, runs) = kept.fold(0 to emptyList<TextRun>()) { (at, runs), link ->
            link.end to runs + plain(text.substring(at, link.start)) + TextRun.Link(text.substring(link.start, link.end), link.url)
        }
        return runs + plain(text.substring(at))
    }

    private fun plain(text: String): List<TextRun> = if (text.isEmpty()) emptyList() else listOf(TextRun.Plain(text))
}
