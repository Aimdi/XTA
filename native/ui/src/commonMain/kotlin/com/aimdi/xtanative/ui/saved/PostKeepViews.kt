package com.aimdi.xtanative.ui.saved

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.graphicsLayer
import com.aimdi.xtanative.store.saved.SavedContent
import com.aimdi.xtanative.ui.common.HeartBurstMotion
import com.aimdi.xtanative.ui.common.HitArea
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.store.saved.XtaTweetJson
import com.aimdi.xtanative.store.settings.PostsPrefs
import com.aimdi.xtanative.ui.common.HEART_BURST_MILLIS
import com.aimdi.xtanative.ui.common.HeartBurst
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.RingedFocus
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.common.keyboardFocusRing
import com.aimdi.xtanative.ui.common.onSecondaryClick
import com.aimdi.xtanative.ui.common.rememberSwitchedHaptics
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.saved_like
import com.aimdi.xtanative.ui.generated.resources.saved_save_here
import com.aimdi.xtanative.ui.generated.resources.saved_save_to_folder
import com.aimdi.xtanative.ui.generated.resources.saved_unlike
import com.aimdi.xtanative.ui.generated.resources.saved_unsave
import com.aimdi.xtanative.ui.plugins.CountButton
import com.aimdi.xtanative.ui.post.LikeCounts
import com.aimdi.xtanative.ui.post.sharedPostPrefs
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The bookmark: a tap saves the post on this device where plain taps file, or removes it; a long press opens the save sheet. */
@Composable
fun PostKeep.SaveButton(post: XPost, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) = DeviceSaveButton(post, modifier, tint)

/**
 * The heart, liked on this device only, drawn as a post's counts are, with
 * X's like [count] beside it when above 0, one more while liked here
 * ([LikeCounts]); null draws no number, as zen and calm mode want.
 */
@Composable
fun PostKeep.LikeButton(post: XPost, modifier: Modifier = Modifier, tint: Color = Color.Unspecified, count: Long? = null) =
    DeviceLikeButton(post, modifier, tint, count)

/** The save sheet for [post], as a long press on the bookmark opens it. */
@Composable
fun PostKeep.SaveSheet(post: XPost, onDismiss: () -> Unit) {
    val item = remember(post.shown.id) { Keepable.of(post) }
    SaveSheet(item, onDismiss)
}

/** The note on [post] in Saved, as its ⋯ sheet's "Add a note to this saved post" edits it: writing one saves the post first. */
@Composable
fun PostKeep.NoteSheet(post: XPost, onDismiss: () -> Unit) {
    val item = remember(post.shown.id) { Keepable.of(post) }
    SavedNoteEditor(item, onDismiss)
}

/** "Write a note" about [post] (XTA's quote menu): a note of Notes quoting it, which says so once kept. */
@Composable
fun PostKeep.NoteAbout(post: XPost, onDismiss: () -> Unit) {
    val shown = post.shown
    val quoted = remember(shown.id) { XtaTweetJson.encode(shown) }
    NoteEditorDialog(NoteTarget.Note(quotedId = shown.id, quoted = quoted), onDismiss, onSaved = { KeepNotices.show(KeepNotice.NoteSaved) })
}

/** What the media viewer's and the media menu's Download call: the media at an index of a post, saved where the setting says. */
@Composable
fun PostKeep.rememberDownload(): (post: XPost, index: Int) -> Unit {
    val keeper = LocalKeeper.current
    return remember(keeper) { { post, index -> download(keeper, post, index) } }
}

/** Whether [postId] is saved on this device, as that changes. */
@Composable
fun PostKeep.isSaved(postId: String): Boolean = savedHere(postId)

/** Whether [postId] is liked on this device, as that changes. */
@Composable
fun PostKeep.isLiked(postId: String): Boolean = likedHere(postId)

/**
 * The note on [item] in Saved, in the note editor (XTA's editPluginPostNote):
 * written, it saves the post first, where a plain tap on the bookmark files.
 */
@Composable
internal fun SavedNoteEditor(item: Keepable, onDismiss: () -> Unit) {
    val keeper = LocalKeeper.current
    val library by keeper.saved.index.collectAsStateWithLifecycle()
    LaunchedEffect(keeper) { keeper.saved.index() }
    val loaded = library ?: return
    val note = remember(item.id) { loaded.post(item.id)?.note }
    val about = remember(item.id) { SavedContent.of(item.content) }
    NoteEditorDialog(NoteTarget.Text(note, NoteRules.savedNoteKey(item.id), about = about), onDismiss, saveText = { text -> Keeping.writeNote(keeper, item, text) })
}

/**
 * The note [post] has in Saved, as Saved's row shows it, where it is saved
 * with one: the opened post shows it under its counts, and a click edits it.
 */
@Composable
internal fun SavedNoteOnPost(post: XPost, modifier: Modifier = Modifier) {
    val keeper = LocalKeeper.current
    LaunchedEffect(keeper) { keeper.saved.index() }
    val library by keeper.saved.index.collectAsStateWithLifecycle()
    val note = NoteRules.shownSavedNote(library?.post(post.shown.id)?.note) ?: return
    var editing by remember(post.shown.id) { mutableStateOf(false) }
    SavedNoteBox(note, onEdit = { editing = true }, modifier)
    if (editing) SavedNoteEditor(remember(post.shown.id) { Keepable.of(post) }, onDismiss = { editing = false })
}

/**
 * Whether [postId] is saved here, as that changes: read from the frame's
 * [KeptNow], where a change redraws only the bookmarks it changes, else
 * followed here.
 */
@Composable
internal fun savedHere(postId: String): Boolean {
    val keeper = LocalKeeper.current
    val kept = keptNow(keeper)
    if (kept != null) {
        SideEffect(kept::wantSaved)
        return remember(kept, postId) { derivedStateOf { kept.isSaved(postId) } }.value
    }
    LaunchedEffect(keeper) { keeper.saved.index() }
    val library by keeper.saved.index.collectAsStateWithLifecycle()
    return library?.isSaved(postId) == true
}

/** Whether [postId] is liked here, as that changes: read as [savedHere] reads. */
@Composable
internal fun likedHere(postId: String): Boolean {
    val keeper = LocalKeeper.current
    val kept = keptNow(keeper)
    if (kept != null) {
        SideEffect(kept::wantLiked)
        return remember(kept, postId) { derivedStateOf { kept.isLiked(postId) } }.value
    }
    val liked by remember(keeper) { LikedIds.of(keeper).ids }.collectAsStateWithLifecycle()
    return postId in liked
}

@Composable
internal fun DeviceSaveButton(post: XPost, modifier: Modifier, tint: Color) {
    // The post is written out as it is kept only when the bookmark is pressed, not for every card scrolled past.
    KeepableSaveButton(post.shown.id, modifier, tint) { Keepable.of(post) }
}

/** The bookmark of any network's kept post: a tap saves [item] where plain taps file or removes it, a long press opens the save sheet. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun KeepableSaveButton(item: Keepable, modifier: Modifier, tint: Color) = KeepableSaveButton(item.id, modifier, tint) { item }

/** [KeepableSaveButton] of the post [id], made [item] only once it is pressed; a tap ticks, while Haptic feedback is on. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun KeepableSaveButton(id: String, modifier: Modifier, tint: Color, item: () -> Keepable) {
    val keeper = LocalKeeper.current
    // Drawn as tapped at once, as the heart is, before the save is written.
    val switch = rememberOptimistic(id, savedHere(id))
    val saved = switch.shown
    var sheetFor by remember { mutableStateOf<Keepable?>(null) }
    val label = stringResource(if (saved) Res.string.saved_unsave else Res.string.saved_save_here)
    // A save lands with the heart's little pop, unless motion is reduced or calm or zen mode keeps actions quiet.
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current || quietActions()
    val hit = remember { HitArea() }
    val presses = remember { MutableInteractionSource() }
    val haptics = rememberSwitchedHaptics()
    val folders = stringResource(Res.string.saved_save_to_folder)
    // The keyboard's focus: the accent's ring round its round, as on an icon button, not an accent disc.
    RingedFocus {
        Box(
            modifier
                .keyboardFocusRing(0.dp)
                .then(hit.outer)
                // A right-click picks the folder, as a long press does.
                .onSecondaryClick { sheetFor = item() }
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onLongClickLabel = folders,
                    indication = null,
                    interactionSource = presses,
                    onClick = {
                        if (!saved && !still) scope.launch {
                            pop.snapTo(0f)
                            pop.animateTo(1f, tween(BOOKMARK_POP_MILLIS, easing = LinearEasing))
                        }
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        switch.tap()
                        Keeping.toggleSave(keeper, item())
                    },
                    onLongClick = { sheetFor = item() },
                )
                // Saved or not, as the filled bookmark shows it.
                .semantics { selected = saved }
                .then(hit.inner)
                .size(40.dp)
                .clip(CircleShape)
                // Lit in the accent under the pointer, as a saved bookmark is drawn, rather than in a neutral grey.
                .indication(presses, ripple(color = MaterialTheme.colorScheme.primary)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (saved) SavedIcons.Bookmark else SavedIcons.BookmarkBorder,
                contentDescription = label,
                tint = if (saved) MaterialTheme.colorScheme.primary else tint.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                modifier = Modifier.size(19.dp).graphicsLayer {
                    val scale = if (pop.value >= 1f) 1f else HeartBurstMotion.popScale(pop.value)
                    scaleX = scale
                    scaleY = scale
                },
            )
        }
    }
    sheetFor?.let { item -> SaveSheet(item) { sheetFor = null } }
}

/**
 * The device's like under an X post (XTA's LikeButton): liking plays X's
 * burst ([HeartBurst]) in the colour of a device like, unless motion is
 * reduced or calm or zen mode keeps actions quiet; X's count beside it, one
 * more while liked here ([LikeCounts]), rolls.
 */
@Composable
internal fun DeviceLikeButton(post: XPost, modifier: Modifier, tint: Color, count: Long?) {
    val keeper = LocalKeeper.current
    val switch = rememberOptimistic(post.shown.id, likedHere(post.shown.id))
    val liked = switch.shown
    val label = stringResource(if (liked) Res.string.saved_unlike else Res.string.saved_like)
    val rest = tint.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant }
    val active = MaterialTheme.colorScheme.primary
    val burst = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current || quietActions()
    Box(modifier) {
        CountButton(
            glyph = {
                HeartBurst(
                    burst.value,
                    active,
                    17.dp,
                    filledAtRest = liked,
                    outline = { Icon(XIcons.Like, contentDescription = null, tint = rest, modifier = Modifier.size(17.dp)) },
                    filled = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = active, modifier = Modifier.size(17.dp)) },
                )
            },
            n = count?.let { LikeCounts.shown(it, liked, post.shown.likedOnX) } ?: 0,
            label = label,
            tint = if (liked) active else rest,
            onLongClick = null,
            on = liked,
            onClick = {
                scope.launch {
                    burst.snapTo(0f)
                    if (!liked && !still) burst.animateTo(1f, tween(HEART_BURST_MILLIS, easing = LinearEasing))
                }
                switch.tap()
                Keeping.toggleLike(keeper, Keepable.of(post))
            },
            hue = active,
        )
    }
}

/** How long a save's pop takes: the second half of the heart's, where it lands. */
private const val BOOKMARK_POP_MILLIS = HEART_BURST_MILLIS * 55 / 100

/** Calm or zen mode is on, which keep actions quiet (XTA's quietActions). */
@Composable
private fun quietActions(): Boolean {
    val store = LocalKeeper.current.settings
    // The post settings already read for every card say it, where they are this store's.
    sharedPostPrefs(store)?.let { return it.hideCounts }
    val settings by store.state.collectAsStateWithLifecycle()
    return settings?.let { it[PostsPrefs.calmMode] || it[PostsPrefs.zenMode] } ?: false
}
