package com.aimdi.xtanative.ui.post

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.services.ai.TranslationStatus
import com.aimdi.xtanative.services.links.XLinks
import com.aimdi.xtanative.ui.StartSteps
import com.aimdi.xtanative.ui.article.ArticlePreviewCard
import com.aimdi.xtanative.ui.common.Avatar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.RingedFocus
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.UnringedFocus
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.common.agoText
import com.aimdi.xtanative.ui.common.fullTimeText
import com.aimdi.xtanative.ui.common.keyboardFocusRing
import com.aimdi.xtanative.ui.common.onSecondaryClick
import com.aimdi.xtanative.ui.common.pressKeepsPlace
import com.aimdi.xtanative.ui.common.rememberBehindIndication
import com.aimdi.xtanative.ui.common.rememberSwitchedHaptics
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.groups_open_profile
import com.aimdi.xtanative.ui.generated.resources.posts_community
import com.aimdi.xtanative.ui.generated.resources.posts_more
import com.aimdi.xtanative.ui.generated.resources.posts_no_text
import com.aimdi.xtanative.ui.generated.resources.posts_pinned
import com.aimdi.xtanative.ui.generated.resources.posts_quote_unavailable
import com.aimdi.xtanative.ui.generated.resources.posts_reply_not_found
import com.aimdi.xtanative.ui.generated.resources.posts_replying_to_handle
import com.aimdi.xtanative.ui.generated.resources.posts_reposted
import com.aimdi.xtanative.ui.generated.resources.posts_share
import com.aimdi.xtanative.ui.generated.resources.posts_subscribers_only_of_author
import com.aimdi.xtanative.ui.generated.resources.posts_thread
import com.aimdi.xtanative.ui.generated.resources.posts_unavailable
import com.aimdi.xtanative.ui.generated.resources.posts_view_quoted
import com.aimdi.xtanative.ui.generated.resources.saved_like
import com.aimdi.xtanative.ui.generated.resources.saved_save_here
import com.aimdi.xtanative.ui.generated.resources.saved_unlike
import com.aimdi.xtanative.ui.generated.resources.saved_unsave
import com.aimdi.xtanative.ui.home.keyedPost
import com.aimdi.xtanative.ui.media.LiveRooms
import com.aimdi.xtanative.ui.media.LocalLivePlayer
import com.aimdi.xtanative.ui.saved.KeepNotices
import com.aimdi.xtanative.ui.saved.LocalKeeper
import com.aimdi.xtanative.ui.saved.likedHere
import com.aimdi.xtanative.ui.saved.savedHere
import com.aimdi.xtanative.ui.settings.isDesktop
import com.aimdi.xtanative.ui.theme.LocalDesignStyle
import org.jetbrains.compose.resources.stringResource

/**
 * The price strip under a post that names tickers: XTA's stocks plugin draws
 * it (cashtag_quotes.dart). Without one there is no strip, never an error.
 */
val LocalCashtagStrip = staticCompositionLocalOf<(@Composable (symbols: List<String>) -> Unit)?> { null }

/**
 * Where a cashtag tapped in a post goes instead of X's search for it: an
 * installed plugin's screen for the symbol (Stocks' ticker), answering
 * whether one opened. Without one, or when none opens, the tap searches X.
 */
val LocalCashtagOpener = staticCompositionLocalOf<((symbol: String) -> Boolean)?> { null }

/**
 * What a long press on a cashtag in a post opens: the app's cashtag sheet
 * (rich_text.dart's), the cashtag leading where a tap does, with what the
 * running plugins add for it. Without one, a long press is a tap.
 */
val LocalCashtagSheet = staticCompositionLocalOf<((symbol: String) -> Unit)?> { null }

/**
 * One timeline row, or a thread X groups, with the line under it. Its posts sit in a column of
 * their own: laid out by a parent that stacks its children, a Box, they
 * would otherwise all be drawn at the same place, on top of each other.
 *
 * [playing] is no longer read (each video now takes its own turn by how
 * much of it is seen); it stays so plugins built against this signature,
 * and plugins built now on older apps, keep linking.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun ThreadRows(thread: XThread, actions: PostActions, pinnedIds: Set<String> = emptySet(), playing: Boolean = false) {
    // The app-wide mute list folds a thread behind why, wherever it is drawn ([Mutes]).
    val mutes = muteList()
    val scope = postScope()
    val reason = remember(thread, mutes, scope.focalId, scope.profileScreenName) { Mutes.reason(mutes, thread, scope) }
    if (reason != null) MutedFold(thread.id, reason) { ThreadPosts(thread, actions, pinnedIds) } else ThreadPosts(thread, actions, pinnedIds)
}

/** [ThreadRows]' posts, the gaps X left in it and the line under them. */
@Composable
private fun ThreadPosts(thread: XThread, actions: PostActions, pinnedIds: Set<String>) {
    val threaded = thread.posts.size > 1
    // A post's menu saves the whole thread it is drawn in ([LocalShownThread]).
    CompositionLocalProvider(LocalShownThread provides thread.takeIf { threaded }) { Column(Modifier.fillMaxWidth()) {
        thread.posts.forEachIndexed { index, post ->
            PostCard(
                post,
                actions,
                pinned = post.id in pinnedIds,
                continues = index < thread.posts.lastIndex,
                firstOfThread = threaded && index == 0,
                midThread = index > 0,
            )
        }
        // A conversation keeps the place of the posts X withheld.
        thread.withheld.forEach { gap ->
            UnavailablePost(
                gap.reason ?: stringResource(if (gap.subscribersOnly) Res.string.posts_subscribers_only_of_author else Res.string.posts_unavailable),
                gap.screenName?.let { XLinks.waybackUrl(it, gap.id) },
                actions,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        Hairline()
    } }
}

/** The thread of more than one post a card is drawn in by [ThreadRows], which "Save as Markdown…" saves whole; null for a post alone. */
internal val LocalShownThread = staticCompositionLocalOf<XThread?> { null }

private val AvatarSize = PostGeometry.AVATAR_SIZE.dp

/** How far inside the avatar's 48 dp target its keyboard ring is drawn: just off the picture's rim. */
private val AvatarRingGap = 1.dp

private val RailStart = PostGeometry.AVATAR_START.dp

/** How far a post's media row runs past its column: the post's own margin, to the screen's edge. */
private val MediaBleed = 16.dp

/**
 * A post as a feed row (tweet.dart): who reposted it, pinned, the thread and
 * the community above; the author with translate and ⋯ at the end; then the
 * reply line, the text and what the post carries, and the counts.
 * [continues] and [midThread] join it to the posts of its thread by a line
 * through the avatars. A tap opens it; with "Double-tap to like" on, a
 * double-tap likes it on this device. A long press or a right-click opens its ⋯ menu; on
 * the desktop, Ctrl+click and a middle click open it in a new window. On
 * the desktop the keys act on it once the reading keys are on it ([keyedPost]).
 * A screen reader gets what the gestures and the buttons do as the card's
 * actions ([CardSpoken]), each calling what its button calls.
 */
@Composable
fun PostCard(
    post: XPost,
    actions: PostActions,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    continues: Boolean = false,
    firstOfThread: Boolean = false,
    midThread: Boolean = false,
) {
    StartSteps.reached("first post")
    val scope = postScope()
    val shown = post.shown
    val translation = rememberPostTranslation(shown, scope)
    val drawn = translation?.shown ?: shown
    val railColor = MaterialTheme.colorScheme.outlineVariant
    val picture = rememberPostPicture()
    var menu by rememberSaveable(shown.id) { mutableStateOf(false) }
    // Opened from the keyboard: at the post, not at the pointer.
    var menuAtPost by remember(shown.id) { mutableStateOf(false) }
    val keys = rememberPostKeys(post, actions, translation = translation) {
        menuAtPost = true
        menu = true
    }
    // Ctrl+click and a middle click open the post in a window of its own, on the desktop.
    val windows = LocalWindowOpens.current
    val inWindow = windows?.let { open -> { open.post(shown.id) } }
    val presses = remember { CardPresses() }
    // The author's picture the same way, to their profile.
    val authorPresses = remember { CardPresses() }
    val authorInWindow = windows?.let { open -> { open.profile(shown.author.screenName, shown.author.id) } }
    val openAuthor = {
        if (authorPresses.take() == PostPress.TAP_IN_WINDOW && authorInWindow != null) authorInWindow() else actions.openUser(shown.author.screenName, shown.author.id)
    }
    // In an opened post's threaded replies, a press on the rail collapses the branch.
    val collapse = LocalBranchCollapse.current
    val showsAuthor = PostView.showsAuthor(shown, scope.prefs, scope.profileScreenName)
    val openMenu = {
        menuAtPost = false
        menu = true
    }
    val asks = remember(shown.id) { FooterAsks() }
    val spoken = spokenActions(shown, actions, showsAuthor, openAuthor, onShare = { asks.share = true }, onMenu = openMenu)
    val moreLabel = stringResource(Res.string.posts_more)
    // Where the chosen density puts the avatar: a thread's rail meets it there.
    val avatarTop = LocalDesignStyle.current.postTopPadding
    Column(
        modifier
            .fillMaxWidth()
            .keyedPost(keys, shown.id)
            .onSecondaryClick {
                menuAtPost = false
                menu = true
            }
            .recordedIn(picture)
            .opensInWindow(inWindow, presses)
            .pressKeepsPlace()
            .opening(
                rememberDoubleTapLike(shown, scope.prefs, actions),
                menu = openMenu,
                menuLabel = moreLabel,
            ) {
                if (presses.take() == PostPress.TAP_IN_WINDOW && inWindow != null) inWindow() else actions.openPost(shown.id)
            }
            // Dragged with the mouse, the card hands out its address, and a Saved folder's chip takes the post ([dragsPost]).
            .dragsPost(post, PostView.url(post, scope.prefs))
            .collapsesBranch(collapse)
            .semantics { customActions = spoken }
            .drawBehind {
                val x = PostGeometry.railX(size.width.toDp().value, layoutDirection == LayoutDirection.Rtl).dp.toPx()
                val width = PostGeometry.RAIL_WIDTH.dp.toPx()
                val top = avatarTop.toPx()
                val below = top + AvatarSize.toPx()
                if (midThread) drawLine(railColor, Offset(x, 0f), Offset(x, top), width)
                when {
                    continues -> drawLine(railColor, Offset(x, below), Offset(x, size.height), width)
                    // A branch that can be collapsed shows the rail the reader presses, down to the post's foot.
                    collapse != null -> drawLine(railColor, Offset(x, below + 4.dp.toPx()), Offset(x, size.height - 12.dp.toPx()), width)
                }
            }
            .padding(
                start = RailStart,
                top = avatarTop,
                bottom = if (continues) 4.dp else LocalDesignStyle.current.postBottomPadding,
            ),
    ) {
        Column(Modifier.padding(end = PostGeometry.END_PADDING.dp)) { ContextLines(post, actions, pinned, firstOfThread) }
        Row {
            // The avatar in its 48 dp target, which opens the author as the avatar does.
            val inset = PostGeometry.AVATAR_TARGET_INSET.dp
            // The keyboard's focus as the accent's ring just off the picture's rim, not as a grey halo round it.
            val openProfile = stringResource(Res.string.groups_open_profile)
            RingedFocus {
                Box(
                    Modifier
                        .offset(-inset, -inset)
                        .size(PostGeometry.TOUCH_TARGET.dp)
                        .keyboardFocusRing(outset = -AvatarRingGap)
                        .opensInWindow(authorInWindow.takeIf { showsAuthor }, authorPresses)
                        // An unbounded ripple, not a clip: a clip would cut the follow badge on the avatar's rim.
                        .clickable(
                            interactionSource = null,
                            indication = ripple(bounded = false, radius = (PostGeometry.TOUCH_TARGET / 2).dp),
                            enabled = showsAuthor,
                            role = Role.Button,
                        ) { openAuthor() }
                        // Said once: the picture inside opens the same profile, and is left out for a screen reader.
                        .semantics { if (showsAuthor) contentDescription = openProfile else hideFromAccessibility() },
                    contentAlignment = Alignment.Center,
                ) { UnringedFocus { PostAvatar(shown, scope, actions, AvatarSize, inTarget = true, onOpen = openAuthor, spoken = false) } }
            }
            Spacer(Modifier.width((PostGeometry.COLUMN_START - PostGeometry.AVATAR_START - PostGeometry.TOUCH_TARGET).dp))
            val buttons = if (translation != null) 2 else 1
            Box(Modifier.weight(1f)) {
                Column(Modifier.padding(end = PostGeometry.END_PADDING.dp)) {
                    PostAuthor(shown, scope, actions, Modifier.padding(top = PostGeometry.TEXT_GAP.dp, end = PostGeometry.authorLineEnd(buttons).dp))
                    PostView.replyingTo(shown, quoted = false, midThread = midThread)?.let { ReplyingTo(it, shown.replyToPostId, actions) }
                    when {
                        PostView.textMissing(shown) -> StateTile(stringResource(Res.string.posts_no_text), null, Modifier.padding(top = 2.dp))
                        shown.article == null -> ExpandablePostText(drawn, actions, Modifier.padding(top = 2.dp))
                    }
                    TranslationFailure(translation)
                    PostAttachments(shown, scope, actions, gap = 10.dp)
                    CompositionLocalProvider(LocalFooterAsks provides asks) {
                        PostFooter(shown, actions, FooterCounts.of(shown, scope.prefs, showViews = true), picture = picture)
                    }
                }
                // Translate and ⋯ at the end of the author line, reaching over the text under it as X's ⋯ does.
                Row(Modifier.align(Alignment.TopEnd)) {
                    translation?.let { TranslateButton(it, scope) }
                    HeaderButton(PostIcons.MoreHoriz, moreLabel, onClick = openMenu)
                }
            }
            if (menu) {
                CompositionLocalProvider(LocalMenuAtPost provides menuAtPost) { PostMenu(post, actions, onDismiss = { menu = false }) }
            }
        }
    }
}

/**
 * A tap on a post opens it; [like], when the reader asked for it, likes it
 * at a double-tap (tweet.dart's _withDoubleTapToLike). Without it a tap does
 * not wait to see whether a second follows. A long press opens its ⋯ [menu],
 * as one on a plugin's card does, with the buzz of a long press. What is
 * pressed inside the card (a picture, a link or a tag, the avatar, a quote,
 * a count) takes the press itself, so its own long press stays its own.
 * On the desktop the menu is the right click's alone: a mouse held on a
 * card is about to drag it ([dragsPost]) or to select its text.
 * [menuLabel] names the long press for a screen reader.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.opening(like: (() -> Unit)?, menu: () -> Unit, menuLabel: String? = null, open: () -> Unit): Modifier {
    // Lit behind the post, so its pictures and videos keep their colours under the pointer.
    val wash = rememberBehindIndication()
    return combinedClickable(interactionSource = null, indication = wash, onDoubleClick = like, onLongClickLabel = menuLabel.takeUnless { isDesktop }, onLongClick = menu.takeUnless { isDesktop }, onClick = open)
}

/**
 * What a screen reader offers on [post]'s card, in [CardSpoken]'s order: the
 * double-tap's like and the long press's menu, which it cannot make, and the
 * author, the bookmark and Share, without walking to their buttons. Each is
 * named as its button is and calls what its button calls; nothing is sent to X.
 */
@Composable
private fun spokenActions(
    post: XPost,
    actions: PostActions,
    showsAuthor: Boolean,
    onAuthor: () -> Unit,
    onShare: () -> Unit,
    onMenu: () -> Unit,
): List<CustomAccessibilityAction> {
    val keeper = LocalKeeper.current
    val liked = likedHere(post.id)
    val saved = savedHere(post.id)
    val labels = mapOf(
        CardSpoken.AUTHOR to stringResource(Res.string.groups_open_profile),
        CardSpoken.LIKE to stringResource(if (liked) Res.string.saved_unlike else Res.string.saved_like),
        CardSpoken.SAVE to stringResource(if (saved) Res.string.saved_unsave else Res.string.saved_save_here),
        CardSpoken.SHARE to stringResource(Res.string.posts_share),
        CardSpoken.MENU to stringResource(Res.string.posts_more),
    )
    return remember(keeper, post, actions, showsAuthor, labels, onAuthor, onShare, onMenu) {
        CardSpoken.of(showsAuthor).map { action ->
            CustomAccessibilityAction(labels.getValue(action)) {
                when (action) {
                    CardSpoken.AUTHOR -> onAuthor()
                    CardSpoken.LIKE -> actions.keep.toggleLike(keeper, post)
                    CardSpoken.SAVE -> actions.keep.toggleSave(keeper, post)
                    CardSpoken.SHARE -> onShare()
                    CardSpoken.MENU -> onMenu()
                }
                true
            }
        }
    }
}

/**
 * What a double-tap on [post] does with "Double-tap to like" on: likes it
 * on this device, unless it is liked already, with a tick, as the heart is
 * not under the finger to show it; null while off.
 */
@Composable
internal fun rememberDoubleTapLike(post: XPost, prefs: PostPrefs, actions: PostActions): (() -> Unit)? {
    val keeper = LocalKeeper.current
    val haptics = rememberSwitchedHaptics()
    val like = remember(keeper, post, actions, haptics) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.keep.likeHere(keeper, post)
        }
    }
    return like.takeIf { prefs.doubleTapLike }
}

/** The community whose own page the cards are on, if they are: they leave out its line ([PostView.inCommunityPage]). */
internal val LocalCommunityPage = staticCompositionLocalOf<String?> { null }

@Composable
private fun ContextLines(post: XPost, actions: PostActions, pinned: Boolean, firstOfThread: Boolean) {
    PostView.inCommunityPage(PostView.contextLines(post, pinned, firstOfThread, quoted = false), LocalCommunityPage.current).forEach { line ->
        when (line) {
            is ContextLine.Reposted -> ContextRow(XIcons.Repost, stringResource(Res.string.posts_reposted, line.by.name, agoText(post.createdAt))) {
                actions.openUser(line.by.screenName, line.by.id)
            }
            ContextLine.Pinned -> ContextRow(XIcons.Pin, stringResource(Res.string.posts_pinned))
            ContextLine.Thread -> ContextRow(PostIcons.Forum, stringResource(Res.string.posts_thread))
            is ContextLine.Community -> ContextRow(PostIcons.People, stringResource(Res.string.posts_community)) { actions.openLink(line.url) }
        }
    }
}

/**
 * The author's picture, opening the profile, with the author's card where the pointer rests on it; a plain face in non-confirmation-bias mode; XTA's follow badge on it.
 * [inTarget] where a 48 dp target round it opens the author too: that target is Tab's stop, not the picture again.
 * [onOpen], where given, opens the author in place of a plain tap: the target round it, which opens them in a window of its own on a Ctrl+click.
 * [spoken] false where that target says the profile to a screen reader already.
 */
@Composable
internal fun PostAvatar(post: XPost, scope: PostScope, actions: PostActions, size: Dp, inTarget: Boolean = false, onOpen: (() -> Unit)? = null, spoken: Boolean = true) {
    if (!PostView.showsAuthor(post, scope.prefs, scope.profileScreenName)) {
        Icon(Icons.Filled.AccountCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(size))
        return
    }
    val open = onOpen ?: { actions.openUser(post.author.screenName, post.author.id) }
    // Where the target around the picture says it already ([spoken] false), the picture is not said again.
    val heard = if (spoken) Modifier else Modifier.semantics { hideFromAccessibility() }
    val picture = (if (inTarget) Modifier.focusProperties { canFocus = false } else Modifier).then(heard)
    AuthorHoverCard(post.author, post.author.largeAvatarUrl, open) {
        if (scope.prefs.followBadge) {
            FollowBadge(post.author, size) { Avatar(post.author.largeAvatarUrl, size, picture, onClick = open) }
        } else {
            Avatar(post.author.largeAvatarUrl, size, picture, onClick = open)
        }
    }
}

/**
 * "Name ✓ @handle · 3h", the name showing the author's card where the pointer
 * rests on it, with the picture at [avatarUrl] that the post shows beside it;
 * or the time alone when the author is not shown.
 */
@Composable
internal fun PostAuthor(post: XPost, scope: PostScope, actions: PostActions, modifier: Modifier = Modifier, avatarUrl: String? = post.author.largeAvatarUrl) {
    val full = fullTimeText(post.createdAt)
    val time = if (scope.prefs.absoluteTimestamps) full else agoText(post.createdAt)
    // Dragging the time drags the post's address out, as the time on X's site links the post.
    // Kept by post: this line is drawn again at each minute its "5m" moves on, and the address does not move.
    val link = remember(post, scope.prefs) { PostView.url(post, scope.prefs) }
    if (PostView.showsAuthor(post, scope.prefs, scope.profileScreenName)) {
        // The full date and time where the pointer rests on a short one, as on X's site (a tooltip on the desktop; nothing on Android).
        val card = AuthorLineCard(post.author, avatarUrl) { actions.openUser(post.author.screenName, post.author.id) }
        AuthorLine(post.author.name, post.author.screenName, time, post.author.verified, modifier, timeTip = full, card = card, timeLink = link)
    } else {
        Text(time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.dragsLink(link))
    }
}

/**
 * "Replying to @maya", the handle in the accent colour wherever the language
 * puts it (Korean and Turkish put it first): the post it answers opens on a
 * tap, or, when X did not say which it is, a notice says it could not be found.
 */
@Composable
internal fun ReplyingTo(screenName: String, replyToId: String?, actions: PostActions) {
    val missing = stringResource(Res.string.posts_reply_not_found)
    val handle = "@$screenName"
    val line = stringResource(Res.string.posts_replying_to_handle, handle)
    val accent = MaterialTheme.colorScheme.primary
    val text = remember(line, handle, accent) {
        buildAnnotatedString {
            append(line)
            line.indexOf(handle).takeIf { it >= 0 }?.let { at -> addStyle(SpanStyle(color = accent), at, at + handle.length) }
        }
    }
    TipText(
        text,
        modifier = Modifier.padding(top = 2.dp).clickable(role = Role.Button) { if (replyToId != null) actions.openPost(replyToId) else KeepNotices.say(missing) },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * What a post carries under its text, in XTA's order: the paid-subscriber
 * line, an article link, the media (behind the sensitive gate when X marks
 * it), the quote, the card, a Grok share, the community note, the article,
 * a broadcast or Space and the price strip. The media's row starts at
 * [startMedia], the picture a grid's viewer opened the post at, and runs off
 * the screen's edge except inside a quote.
 */
@Composable
internal fun PostAttachments(shown: XPost, scope: PostScope, actions: PostActions, gap: Dp, quoted: Boolean = false, startMedia: Int = 0) {
    if (shown.subscriberPreview) SubscriberPreviewLine(shown.author.screenName)
    PostView.articleLink(shown)?.let { ArticleLinkCard({ actions.openArticle(shown.id) }, Modifier.padding(top = gap)) }
    if (shown.media.isNotEmpty()) {
        val media = @Composable {
            MediaGrid(
                shown.media,
                { index -> actions.openMedia(shown.id, index) },
                Modifier.padding(top = gap),
                post = shown,
                username = shown.author.screenName,
                postId = shown.id,
                start = startMedia,
                bleed = if (quoted) 0.dp else MediaBleed,
                // The post opened shows its picture whole; in a feed a tall one is cut to 4:5.
                tallCapped = scope.focalId != shown.id,
            )
        }
        if (shown.sensitive) SensitiveGate(scope.sensitive, modifier = Modifier.padding(top = gap)) { media() } else media()
    }
    when (val quote = PostView.quote(shown, quoted)) {
        is QuoteBlock.Shown -> QuotedPost(quote.post, actions, Modifier.padding(top = gap))
        is QuoteBlock.Withheld -> UnavailablePost(
            quote.message ?: stringResource(if (quote.subscribersOnly) Res.string.posts_subscribers_only_of_author else Res.string.posts_unavailable),
            quote.archiveUrl,
            actions,
            Modifier.padding(top = gap),
        )
        is QuoteBlock.Unsent -> StateTile(stringResource(Res.string.posts_view_quoted), { actions.openPost(quote.id) }, Modifier.padding(top = gap))
        QuoteBlock.Missing -> StateTile(stringResource(Res.string.posts_quote_unavailable), null, Modifier.padding(top = gap))
        null -> Unit
    }
    shown.card?.let { CardView(it, shown, actions, Modifier.padding(top = gap)) }
    shown.grokShare?.let { GrokShareCard(it, shown, actions, Modifier.padding(top = gap)) }
    shown.note?.let { CommunityNoteBlock(it, actions, Modifier.padding(top = gap)) }
    // The opened post lays its article out in full; anywhere else it is a card leading there.
    if (shown.article != null && scope.focalId != shown.id) ArticlePreviewCard(shown, { actions.openPost(shown.id) }, Modifier.padding(top = gap))
    if (PostView.showsLive(shown)) LiveOpener(shown, actions, Modifier.padding(top = gap))
    val symbols = PostView.cashtags(shown, quoted)
    if (symbols.isNotEmpty()) LocalCashtagStrip.current?.invoke(symbols)
}

/** A broadcast or Space: the live player, or its page in a browser when X cannot be asked for its stream or no player is at hand. */
@Composable
private fun LiveOpener(post: XPost, actions: PostActions, modifier: Modifier) {
    val live = post.live ?: return
    val player = LocalLivePlayer.current
    LiveBlock(
        live,
        onOpen = { LiveRooms.open(live, player = player ?: { room -> room.watchUrl?.let(actions.openInBrowser) ?: Unit }, browser = actions.openInBrowser) },
        modifier = modifier,
    )
}

/** Why the translation failed, under the text: the translate button turns red as well. */
@Composable
internal fun TranslationFailure(translation: PostTranslation?) {
    if (translation?.status != TranslationStatus.FAILED) return
    Text(
        translationProblemText(translation.problem ?: TranslationProblem.OTHER),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** The post a post quotes, framed and smaller, opening on its own: no counts, translate, menu, nor a quote of its own. */
@Composable
fun QuotedPost(post: XPost, actions: PostActions, modifier: Modifier = Modifier) {
    val scope = postScope()
    Embed(modifier, onClick = { actions.openPost(post.id) }) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (PostView.showsAuthor(post, scope.prefs, scope.profileScreenName)) {
                    Avatar(post.author.avatarUrl, 20.dp)
                    Spacer(Modifier.width(6.dp))
                }
                PostAuthor(post, scope, actions, Modifier.weight(1f), avatarUrl = post.author.avatarUrl)
            }
            if (post.article == null) ExpandablePostText(post, actions, Modifier.padding(top = 4.dp), findKey = quoteFindKey(post.id))
            PostAttachments(post, scope, actions, gap = 8.dp, quoted = true)
        }
    }
}
