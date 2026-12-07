package com.aimdi.xtanative.ui.plugins

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimdi.xtanative.core.x.model.XCard
import com.aimdi.xtanative.data.plugins.keepable
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.HitArea
import com.aimdi.xtanative.ui.common.RingedFocus
import com.aimdi.xtanative.ui.common.RollingCount
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.common.agoText
import com.aimdi.xtanative.ui.common.countText
import com.aimdi.xtanative.ui.common.framedClickable
import com.aimdi.xtanative.ui.common.fullTimeText
import com.aimdi.xtanative.ui.common.keyboardFocusRing
import com.aimdi.xtanative.ui.common.onSecondaryClick
import com.aimdi.xtanative.ui.common.onSecondaryClickIf
import com.aimdi.xtanative.ui.common.pointerOnlyFocus
import com.aimdi.xtanative.ui.common.rememberBehindIndication
import com.aimdi.xtanative.ui.feed.brandMarkColor
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.groups_open_profile
import com.aimdi.xtanative.ui.generated.resources.pinned
import com.aimdi.xtanative.ui.generated.resources.plugin_more_options
import com.aimdi.xtanative.ui.generated.resources.plugin_post_hide
import com.aimdi.xtanative.ui.generated.resources.plugin_post_show
import com.aimdi.xtanative.ui.generated.resources.plugin_stat_replies
import com.aimdi.xtanative.ui.generated.resources.posts_replying_to_handle
import com.aimdi.xtanative.ui.generated.resources.reposted_by
import com.aimdi.xtanative.ui.generated.resources.saved_save_here
import com.aimdi.xtanative.ui.generated.resources.saved_unsave
import com.aimdi.xtanative.ui.generated.resources.stat_likes
import com.aimdi.xtanative.ui.generated.resources.stat_quotes
import com.aimdi.xtanative.ui.generated.resources.stat_reposts
import com.aimdi.xtanative.ui.links.LinkFrom
import com.aimdi.xtanative.ui.post.AuthorLine
import com.aimdi.xtanative.ui.post.CardView
import com.aimdi.xtanative.ui.post.linkStyles
import com.aimdi.xtanative.ui.saved.KeepableSaveButton
import com.aimdi.xtanative.ui.saved.Keeping
import com.aimdi.xtanative.ui.saved.LocalKeeper
import com.aimdi.xtanative.ui.saved.savedHere
import com.aimdi.xtanative.ui.theme.edgeColor
import org.jetbrains.compose.resources.stringResource

/**
 * The network whose posts are drawn below it, by its plugin's id: the app
 * says it around a plugin's screens and rows, so that a link card opened from
 * a post keeps that post in the bar under XTA's browser (link_post_context.dart).
 * None where nobody said: the page then opens on its own.
 */
val LocalPostNetwork = staticCompositionLocalOf<String?> { null }

/**
 * Text with its links, mentions and tags in the theme's blue, as the app
 * draws X's: a link opens through the app's link handling, a mention calls
 * [onMention] with whom it names, a tag [onTag] with its query.
 */
@Composable
fun LinkedText(
    runs: List<TextRun>,
    onMention: (String) -> Unit,
    onTag: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    maxLines: Int = Int.MAX_VALUE,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val text = remember(runs, linkColor, onMention, onTag) { annotated(runs, linkColor, onMention, onTag) }
    if (text.isEmpty()) return
    TipText(text, modifier = modifier, style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

private fun annotated(runs: List<TextRun>, linkColor: Color, onMention: (String) -> Unit, onTag: (String) -> Unit): AnnotatedString =
    buildAnnotatedString {
        val styles = linkStyles(linkColor)
        for (run in runs) {
            when (run) {
                is TextRun.Plain -> append(run.text)
                is TextRun.Link -> withLink(LinkAnnotation.Url(run.url, styles)) { append(run.text) }
                is TextRun.Mention -> withLink(LinkAnnotation.Clickable("@" + run.who, styles) { onMention(run.who) }) { append(run.text) }
                is TextRun.Tag -> withLink(LinkAnnotation.Clickable(run.query, styles) { onTag(run.query) }) { append(run.text) }
            }
        }
    }

/**
 * What a network adds to the shared row beyond its [NetworkPost], each
 * optional: [repostLine] over the row in the network's own words ("Alice
 * boosted"), in place of "Reposted by", opening [onRepostLine]; [timeNote]
 * after the post's time ("Edited"); [above] over its text (a content warning
 * that holds the rest back); [below] under its media, card and quote (a
 * poll's results), held back with them by a warning that covers the post's
 * text ([NetworkPost.coversText]); [footer] in place of the counts (the network's own
 * buttons); [trailing] at the end of the author line (a follow button, see
 * [NetworkHeaderButton]); what a long press on the row does; [cover], the
 * network's own drawing of the post's warning, and of its quoted post's, in
 * place of the shared line (XTA's Show and Hide covers, which draw nothing
 * they hold back); [quoteMediaFirst], for a network whose quoted post
 * shows its media over its text; and [quoteFirst], for one whose card puts
 * the quoted post over the media and [below] over the link card (Mastodon's).
 * [onRepostLine] alone makes the shared "… reposted" line lead there.
 */
class NetworkPostExtras(
    val trailing: (@Composable () -> Unit)? = null,
    val repostLine: String? = null,
    val onRepostLine: (() -> Unit)? = null,
    val timeNote: String? = null,
    val above: (@Composable () -> Unit)? = null,
    val below: (@Composable () -> Unit)? = null,
    val footer: (@Composable () -> Unit)? = null,
    val onLongPress: (() -> Unit)? = null,
    val cover: (@Composable (PostCover) -> Unit)? = null,
    val quoteMediaFirst: Boolean = false,
    val quoteFirst: Boolean = false,
) {
    /** As the plugins of API 9 make one, before [cover], [quoteMediaFirst] and [quoteFirst]. */
    @Deprecated("The constructor of plugin API 9", level = DeprecationLevel.HIDDEN)
    constructor(
        trailing: (@Composable () -> Unit)? = null,
        repostLine: String? = null,
        onRepostLine: (() -> Unit)? = null,
        timeNote: String? = null,
        above: (@Composable () -> Unit)? = null,
        below: (@Composable () -> Unit)? = null,
        footer: (@Composable () -> Unit)? = null,
        onLongPress: (() -> Unit)? = null,
    ) : this(trailing, repostLine, onRepostLine, timeNote, above, below, footer, onLongPress, null, false, false)

    companion object {
        val None = NetworkPostExtras()
    }
}

/**
 * A post as a list row, as the app draws X's: who reposted or pinned it, the
 * author, whom it answers, its title and text, media, link card and quoted
 * post, and its counts, ending with the bookmark of a post the archive keeps
 * ([NetworkPostActions.archive]); a long press, or a right-click, opens
 * its menu ([NetworkPostActions.more]). [continues] draws it as part of a thread going
 * on below; [indent] moves a reply under the one it answers; with [playing],
 * its first video plays in place. What a network adds to the row (its own
 * glyph on the author line, its own row in place of the counts, a long
 * press) comes in [NetworkPostExtras].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkPostCard(
    post: NetworkPost,
    actions: NetworkPostActions,
    modifier: Modifier = Modifier,
    continues: Boolean = false,
    indent: Int = 0,
    playing: Boolean = false,
) = NetworkPostCard(post, actions, NetworkPostExtras.None, modifier, continues, indent, playing)

/**
 * [NetworkPostCard] with what the network adds to it ([extras]); [mark] in
 * [markColor] on the avatar says which network it comes from, as a timeline
 * mixing networks shows it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkPostCard(
    post: NetworkPost,
    actions: NetworkPostActions,
    extras: NetworkPostExtras,
    modifier: Modifier = Modifier,
    continues: Boolean = false,
    indent: Int = 0,
    playing: Boolean = false,
    mark: ImageVector? = null,
    markColor: Color = Color.Unspecified,
) = NetworkPostCard(post, actions, extras, modifier, continues, indent, playing, mark, markColor, markLabel = null)

/**
 * [NetworkPostCard] whose [mark] a screen reader hears as [markLabel], the
 * network's name, as XTA's provenance badge is heard.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkPostCard(
    post: NetworkPost,
    actions: NetworkPostActions,
    extras: NetworkPostExtras,
    modifier: Modifier = Modifier,
    continues: Boolean = false,
    indent: Int = 0,
    playing: Boolean = false,
    mark: ImageVector? = null,
    markColor: Color = Color.Unspecified,
    markLabel: String?,
) {
    var revealed by rememberSaveable(post.id, post.revision) { mutableStateOf(false) }
    val more = actions.more
    val press = extras.onLongPress ?: more?.let { open -> { open(post) } }
    // Lit behind the post, as XTA's own posts are (PostCard's opening): its pictures keep their colours under the pointer.
    val wash = rememberBehindIndication()
    // The bookmark the shared counts end with; a network's own footer draws its own.
    val archive = if (extras.footer == null) rememberArchive(post, actions) else null
    val menuLabel = stringResource(Res.string.plugin_more_options)
    val spoken = spokenActions(post, actions, archive, press, menuLabel)
    Column(
        modifier
            .fillMaxWidth()
            .then(press?.let { Modifier.onSecondaryClick(it) } ?: Modifier)
            .combinedClickable(interactionSource = null, indication = wash, onClick = { actions.open(post) }, onLongClickLabel = menuLabel.takeIf { press != null }, onLongClick = press)
            .semantics { customActions = spoken }
            .padding(start = 16.dp + IndentStep * indent.coerceIn(0, MAX_INDENT), end = 16.dp, top = 12.dp, bottom = if (continues) 4.dp else 12.dp),
    ) {
        val repostedBy = post.repostedBy
        val repostLine = extras.repostLine
        when {
            post.pinned -> ContextLine(XIcons.Pin, stringResource(Res.string.pinned))
            repostLine != null -> ContextLine(XIcons.Repost, repostLine, extras.onRepostLine)
            repostedBy != null -> ContextLine(XIcons.Repost, stringResource(Res.string.reposted_by, repostedBy), extras.onRepostLine)
        }
        Row {
            MarkedAvatar(post.avatarUrl, mark, markColor, onClick = { actions.openAuthor(post) }, label = markLabel)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    TimedAuthorLine(post, extras.timeNote, Modifier.weight(1f))
                    extras.trailing?.invoke()
                }
                post.replyingTo?.let { handle -> ReplyLine(handle) { actions.openMention(handle) } }
                post.title?.let { PostTitle(it, Modifier.padding(top = 2.dp)) }
                extras.above?.invoke()
                CoverLine(post, revealed, extras.cover) { revealed = !revealed }
                if (!post.textCovered(revealed)) LinkedText(post.text, actions.openMention, actions.openTag, Modifier.padding(top = 2.dp))
                Attachments(post, actions, revealed, onToggle = { revealed = !revealed }, gap = 10.dp, playing = playing, opensPost = true, extras = extras)
                if (!post.textCovered(revealed) && !extras.quoteFirst) extras.below?.invoke()
                val footer = extras.footer
                if (footer != null) footer() else CountsLine(post, archive)
            }
        }
    }
}

/**
 * [post]'s author line, its time ("5m") with the network's [timeNote] after
 * it. The time moves on at each whole minute ([agoText]): read here, a tick
 * redraws this line alone, not the card around it, its text, media and counts.
 */
@Composable
private fun TimedAuthorLine(post: NetworkPost, timeNote: String?, modifier: Modifier) {
    AuthorLine(post.authorName, post.authorHandle, PostLines.time(agoText(post.createdAt), timeNote), verified = false, modifier = modifier)
}

/**
 * What a screen reader offers on a network's card beside opening it, each
 * named as its control is and calling what that control calls: the author's
 * profile (the avatar), the bookmark of a post the [archive] keeps, and the
 * menu a long press opens ([press]). Nothing is sent to the network.
 */
@Composable
private fun spokenActions(
    post: NetworkPost,
    actions: NetworkPostActions,
    archive: PluginPostArchive?,
    press: (() -> Unit)?,
    menuLabel: String,
): List<CustomAccessibilityAction> {
    val keeper = LocalKeeper.current
    val item = remember(archive) { archive?.keepable() }
    val saved = item != null && savedHere(item.id)
    val profile = stringResource(Res.string.groups_open_profile)
    val save = stringResource(if (saved) Res.string.saved_unsave else Res.string.saved_save_here)
    return remember(keeper, post, actions, item, press, profile, save, menuLabel) {
        listOfNotNull(
            CustomAccessibilityAction(profile) {
                actions.openAuthor(post)
                true
            },
            item?.let { kept ->
                CustomAccessibilityAction(save) {
                    Keeping.toggleSave(keeper, kept)
                    true
                }
            },
            press?.let { open ->
                CustomAccessibilityAction(menuLabel) {
                    open()
                    true
                }
            },
        )
    }
}

/** Whether [this] keeps its text back behind its warning while it is not [revealed]. */
private fun NetworkPost.textCovered(revealed: Boolean): Boolean = coversText && warning != null && !revealed

/**
 * The avatar, [size] across, with the network's [mark] at its foot when the
 * row is among other networks'; its picture asked for with the headers its
 * server wants, as the shared tiles ask for theirs.
 */
@Composable
internal fun MarkedAvatar(url: String?, mark: ImageVector?, color: Color, size: Dp = 40.dp, onClick: (() -> Unit)? = null, label: String? = null) {
    Box {
        Avatar(url, size, onClick = onClick)
        if (mark != null) {
            Icon(
                mark,
                contentDescription = label,
                tint = if (color.isSpecified) brandMarkColor(color) else MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background)
                    .padding(2.dp),
            )
        }
    }
}

@Composable
private fun PostTitle(title: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge) {
    Text(title, style = style, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = modifier)
}

/** How the archive keeps [post], as its plugin says; null when it does not. */
@Composable
private fun rememberArchive(post: NetworkPost, actions: NetworkPostActions): PluginPostArchive? =
    remember(post, actions) { runCatching { actions.archive?.invoke(post) }.getOrNull() }

/** The opened post, larger, with its full time and its counts spelled out, as the app's opened X post; the line under it closes it off. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkFocalPost(post: NetworkPost, actions: NetworkPostActions, modifier: Modifier = Modifier) {
    var revealed by rememberSaveable(post.id, post.revision) { mutableStateOf(false) }
    val archive = rememberArchive(post, actions)
    val more = actions.more
    val pressable = if (more == null) modifier else modifier.onSecondaryClick { more(post) }.combinedClickable(onClick = {}, onLongClick = { more(post) })
    Column(pressable.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.avatarUrl, 44.dp) { actions.openAuthor(post) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).clickable { actions.openAuthor(post) }) {
                TipText(post.authorName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@" + post.authorHandle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        post.replyingTo?.let { handle -> ReplyLine(handle) { actions.openMention(handle) } }
        post.title?.let { PostTitle(it, Modifier.padding(top = 12.dp), MaterialTheme.typography.titleLarge) }
        CoverLine(post, revealed) { revealed = !revealed }
        if (!post.textCovered(revealed)) {
            // Selectable, as the app's opened X post is.
            SelectionContainer(Modifier.padding(top = 12.dp).pointerOnlyFocus()) {
                LinkedText(post.text, actions.openMention, actions.openTag, style = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, textDirection = TextDirection.Content))
            }
        }
        // The opened post is the screen under the browser: going back to it is closing the browser.
        Attachments(post, actions, revealed, onToggle = { revealed = !revealed }, gap = 12.dp, playing = false, opensPost = false)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                fullTimeText(post.createdAt),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (archive != null) NetworkBookmark(archive)
        }
        FocalCounts(post)
    }
    Hairline()
}

/**
 * A quoted post, framed, opening on its own, as XTA's cards draw one
 * (bluesky_post_card.dart's _QuotedPost, mastodon_post_card.dart's
 * _QuoteEmbed): its author's name over the handle, then its text, media and
 * link card; behind a warning, Show opens it in place and Hide covers it again.
 */
@Composable
fun QuotedNetworkPost(post: NetworkPost, actions: NetworkPostActions, modifier: Modifier = Modifier) =
    QuotedNetworkPost(post, actions, modifier, NetworkPostExtras.None)

/** [QuotedNetworkPost] as the network of the post quoting it draws its covers and orders it ([extras]). */
@Composable
private fun QuotedNetworkPost(post: NetworkPost, actions: NetworkPostActions, modifier: Modifier, extras: NetworkPostExtras) {
    var revealed by rememberSaveable(post.id, post.revision) { mutableStateOf(false) }
    val shape = RoundedCornerShape(QUOTE_RADIUS.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .framedClickable(QUOTE_RADIUS) { actions.open(post) }
            .border(Dp.Hairline, edgeColor(), shape)
            .padding(12.dp),
    ) {
        TipText(post.authorName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TipText("@" + post.authorHandle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        post.title?.let { PostTitle(it, Modifier.padding(top = 4.dp)) }
        CoverLine(post, revealed, extras.cover) { revealed = !revealed }
        if (!post.textCovered(revealed)) {
            val text = @Composable { LinkedText(post.text, actions.openMention, actions.openTag, Modifier.padding(top = 6.dp), maxLines = QUOTE_LINES) }
            if (!extras.quoteMediaFirst) text()
            WarnedMedia(post, actions, revealed, { revealed = !revealed }, 8.dp, playing = false, cover = extras.cover)
            if (extras.quoteMediaFirst) text()
            PostLinkCard(post, actions, Modifier.padding(top = 8.dp), opensPost = true)
        }
    }
}

/**
 * [post]'s media, [gap] below what is above, behind the warning that covers
 * it alone: the shared line over blurred tiles, or the network's own [cover]
 * with nothing under it until the reader opens it.
 */
@Composable
private fun WarnedMedia(post: NetworkPost, actions: NetworkPostActions, revealed: Boolean, onToggle: () -> Unit, gap: Dp, playing: Boolean, cover: (@Composable (PostCover) -> Unit)?) {
    val warning = post.mediaWarning()
    if (warning != null) Warning(warning, coversText = false, revealed, onToggle, cover)
    if (post.media.isEmpty() || !PostCovers.drawsMedia(warning != null, revealed, cover != null)) return
    val hidden = warning != null && !revealed
    MediaTiles(
        post.media,
        { index -> if (hidden) onToggle() else actions.openMedia(post, index) },
        Modifier.padding(top = gap),
        playing = playing,
        hidden = hidden,
    )
}

/** A warning as the network draws it ([cover]), else the shared line. */
@Composable
private fun Warning(warning: String, coversText: Boolean, revealed: Boolean, onToggle: () -> Unit, cover: (@Composable (PostCover) -> Unit)?) {
    if (cover == null) WarningLine(warning, revealed, onToggle) else cover(PostCover(warning, coversText, revealed, onToggle))
}

/**
 * The media (behind its warning until revealed), the link card and the quoted
 * post, [gap] below what is above; a warning that [NetworkPost.coversText]
 * keeps all of them back until revealed, its line drawn over the text
 * ([CoverLine]). With [opensPost], the bar under a page its link card opened
 * leads back to the post.
 */
@Composable
private fun Attachments(
    post: NetworkPost,
    actions: NetworkPostActions,
    revealed: Boolean,
    onToggle: () -> Unit,
    gap: Dp,
    playing: Boolean,
    opensPost: Boolean,
    extras: NetworkPostExtras = NetworkPostExtras.None,
) {
    if (post.textCovered(revealed)) return
    val quote = @Composable { post.quoted?.let { QuotedNetworkPost(it, actions, Modifier.padding(top = gap), extras) } }
    if (extras.quoteFirst) quote()
    WarnedMedia(post, actions, revealed, onToggle, gap, playing, extras.cover)
    if (extras.quoteFirst) extras.below?.invoke()
    PostLinkCard(post, actions, Modifier.padding(top = gap), opensPost)
    if (!extras.quoteFirst) quote()
}

/** The warning that keeps all of [post] back, over its text, with Show, or Hide once [revealed]; nothing for a post it does not cover. */
@Composable
private fun CoverLine(post: NetworkPost, revealed: Boolean, cover: (@Composable (PostCover) -> Unit)? = null, onToggle: () -> Unit) {
    val warning = post.warning?.takeIf { post.coversText } ?: return
    Warning(warning, coversText = true, revealed, onToggle, cover)
}

/**
 * [post]'s link card: its page opens in XTA's browser with the post in the
 * bar under it ([NetworkPost.linkContext]) where the app said whose post it
 * is ([LocalPostNetwork]); [opensPost] lets that bar lead back to the post.
 */
@Composable
private fun PostLinkCard(post: NetworkPost, actions: NetworkPostActions, modifier: Modifier, opensPost: Boolean) {
    val card = post.card ?: return
    val network = LocalPostNetwork.current
    val from = remember(post, actions, network, opensPost) {
        network?.let { LinkFrom(post.linkContext(it), if (opensPost) ({ actions.open(post) }) else null) }
    }
    CardView(card.asXCard(), from, modifier)
}

/** Why what is under it is hidden, and Show; Hide once it is [revealed], as XTA's warnings stay a toggle. */
@Composable
private fun WarningLine(warning: String, revealed: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onToggle) { Text(stringResource(if (revealed) Res.string.plugin_post_hide else Res.string.plugin_post_show)) }
    }
}

/** "Reposted by …" or "Pinned" above a row; with [onClick], a tap on it goes there. */
@Composable
private fun ContextLine(icon: ImageVector, text: String, onClick: (() -> Unit)? = null) {
    val tappable = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Row(tappable.padding(start = 24.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(12.dp))
        TipText(
            text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "Replying to @handle" in the reader's language's own order, the handle coloured and the line leading to its profile. */
@Composable
private fun ReplyLine(handle: String, onClick: () -> Unit) {
    val at = "@$handle"
    val line = stringResource(Res.string.posts_replying_to_handle, at)
    val accent = MaterialTheme.colorScheme.primary
    val text = remember(line, at, accent) {
        buildAnnotatedString {
            append(line)
            line.indexOf(at).takeIf { it >= 0 }?.let { start -> addStyle(SpanStyle(color = accent), start, start + at.length) }
        }
    }
    TipText(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp).clickable(role = Role.Button, onClick = onClick),
    )
}

/**
 * Replies, reposts and quotes, likes, and views where the network counts
 * them: numbers to read, nothing is sent. The bookmark of a post the archive
 * keeps ends them.
 */
@Composable
private fun CountsLine(post: NetworkPost, archive: PluginPostArchive?) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, end = if (archive == null) 24.dp else 0.dp).heightIn(min = if (archive == null) 20.dp else 40.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Count(XIcons.Reply, post.replies)
        Count(XIcons.Repost, post.reposts + post.quotes)
        Count(XIcons.Like, post.likes)
        post.views?.let { Count(XIcons.Views, it) }
        if (archive != null) NetworkBookmark(archive)
    }
}

/**
 * A post's bookmark, as the app's footers draw it: a tap saves [archive] on
 * this device where plain taps file, or takes it out; a long press opens the
 * save sheet with its folders. For a network that draws its own footer
 * ([NetworkPostExtras.footer]), as XTA's PluginPostBookmark.
 */
@Composable
fun NetworkBookmark(archive: PluginPostArchive, modifier: Modifier = Modifier) {
    val item = remember(archive) { archive.keepable() }
    KeepableSaveButton(item, modifier, Color.Unspecified)
}

@Composable
private fun Count(icon: ImageVector, n: Long) = NetworkCount(icon, n)

/**
 * A glyph and its count under a post, as the app's X footer draws one:
 * [onClick] (and [onLongClick]) make it a button that [label] names, [tint]
 * colours it (the theme's primary for what the reader marked).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NetworkCount(
    icon: ImageVector,
    n: Long,
    label: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) = CountButton({ Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp)) }, n, label, tint, onLongClick, onClick = onClick)

/**
 * [NetworkCount] with a [glyph] of its own, as the device's like draws its
 * heart burst; its number rolls as it changes ([RollingCount]). [hue], where
 * given, colours its ripple, so the pointer resting on it lights it faintly
 * in what it does (X's footer: the like's colour, the repost's green), not
 * in a neutral grey. The keyboard's focus is the accent's ring round it
 * alone ([keyboardFocusRing]), as on an icon button, not a disc in [hue].
 * [on] is the state of one the reader switches (the heart, liked or not),
 * said by a screen reader; null for one that only counts.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CountButton(
    glyph: @Composable () -> Unit,
    n: Long,
    label: String?,
    tint: Color,
    onLongClick: (() -> Unit)?,
    onClick: (() -> Unit)?,
    hue: Color = Color.Unspecified,
    on: Boolean? = null,
) {
    val clickable = if (onClick != null) {
        // The press reaches a little past the glyph and its number (HitArea), while its ripple stays on them,
        // and the ring is drawn round them too: it stands before the hit area, at their own size.
        val hit = remember { HitArea() }
        val presses = remember { MutableInteractionSource() }
        Modifier
            .keyboardFocusRing(0.dp)
            .then(hit.outer)
            .onSecondaryClickIf(onLongClick)
            .combinedClickable(presses, indication = null, role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .then(hit.inner)
            .clip(CircleShape)
            .indication(presses, ripple(color = hue))
            .padding(4.dp)
    } else {
        Modifier
    }
    RingedFocus {
        Row(
            clickable.let {
                if (label == null && on == null) {
                    it
                } else {
                    it.semantics {
                        if (label != null) contentDescription = label
                        if (on != null) selected = on
                    }
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            glyph()
            if (n > 0) {
                RollingCount(countText(n), n, MaterialTheme.typography.labelMedium, tint, Modifier.padding(start = 4.dp))
            }
        }
    }
}

/** A glyph at the end of a post's author line, where an X post has ⋯: a plugin's own follow or menu; [tint] marks one that is on. */
@Composable
fun NetworkHeaderButton(icon: ImageVector, label: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) {
    Box(
        Modifier
            .offset(y = (-4).dp)
            .size(32.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

/** Replies, reposts, quotes and likes spelled out under an opened post. */
@Composable
private fun FocalCounts(post: NetworkPost) {
    val stats = listOf(
        post.replies to Res.string.plugin_stat_replies,
        post.reposts to Res.string.stat_reposts,
        post.quotes to Res.string.stat_quotes,
        post.likes to Res.string.stat_likes,
    ).filter { it.first > 0 }
    if (stats.isEmpty()) return
    Hairline(Modifier.padding(top = 12.dp))
    val strong = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        stats.forEach { (n, label) ->
            val number = countText(n)
            val word = stringResource(label)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strong)) { append(number) }
                    append(" ")
                    append(word)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A network's link card drawn as X's, by the rule every network's preview follows (PostView.drawsLargeCard). */
private fun LinkCard.asXCard(): XCard.Link = XCard.Link(
    url = url,
    title = title?.takeIf { it.isNotBlank() } ?: domain ?: url,
    description = description?.takeIf { it.isNotBlank() },
    domain = domain,
    imageUrl = imageUrl,
    imageWidth = null,
    imageHeight = null,
    large = imageUrl != null,
    kind = "link",
)

private val IndentStep = 20.dp
private const val MAX_INDENT = 4

/** XTA's quotes show six lines of their text. */
private const val QUOTE_LINES = 6

/** A quoted post's corners, in dp. */
private const val QUOTE_RADIUS = 16f
