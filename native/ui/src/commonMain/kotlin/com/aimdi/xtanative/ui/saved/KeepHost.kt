package com.aimdi.xtanative.ui.saved

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.aimdi.xtanative.ui.LocalSecondaryWindow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.Motion
import com.aimdi.xtanative.ui.downloads.LocalPlatformFiles
import com.aimdi.xtanative.ui.downloads.PlatformFilesHost
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.cancel
import com.aimdi.xtanative.ui.generated.resources.downloads_batch
import com.aimdi.xtanative.ui.generated.resources.downloads_cancelled
import com.aimdi.xtanative.ui.generated.resources.downloads_downloading
import com.aimdi.xtanative.ui.generated.resources.downloads_failed
import com.aimdi.xtanative.ui.generated.resources.downloads_open_failed
import com.aimdi.xtanative.ui.generated.resources.downloads_open_file
import com.aimdi.xtanative.ui.generated.resources.home_deck_added
import com.aimdi.xtanative.ui.generated.resources.plugin_installed_named
import com.aimdi.xtanative.ui.generated.resources.plugin_open
import com.aimdi.xtanative.ui.generated.resources.plugin_pin
import com.aimdi.xtanative.ui.generated.resources.settings_show_as_tab
import com.aimdi.xtanative.ui.generated.resources.downloads_retry_hint
import com.aimdi.xtanative.ui.generated.resources.downloads_saved_to
import com.aimdi.xtanative.ui.generated.resources.groups_changes_saved
import com.aimdi.xtanative.ui.generated.resources.groups_undo
import com.aimdi.xtanative.ui.generated.resources.groups_undo_failed
import com.aimdi.xtanative.ui.generated.resources.offline_article_detail
import com.aimdi.xtanative.ui.generated.resources.offline_failed
import com.aimdi.xtanative.ui.generated.resources.offline_media_count
import com.aimdi.xtanative.ui.generated.resources.offline_unavailable
import com.aimdi.xtanative.ui.generated.resources.saved_long_press_hint
import com.aimdi.xtanative.ui.generated.resources.saved_right_click_hint
import com.aimdi.xtanative.ui.generated.resources.saved_media_saved
import com.aimdi.xtanative.ui.generated.resources.saved_media_status
import com.aimdi.xtanative.ui.generated.resources.saved_no_media_file
import com.aimdi.xtanative.ui.generated.resources.saved_note_save_error
import com.aimdi.xtanative.ui.generated.resources.saved_note_saved
import com.aimdi.xtanative.ui.generated.resources.saved_notice_likes
import com.aimdi.xtanative.ui.generated.resources.saved_notice_notes
import com.aimdi.xtanative.ui.generated.resources.saved_notice_saves
import com.aimdi.xtanative.ui.generated.resources.saved_something_wrong
import com.aimdi.xtanative.ui.generated.resources.set_a_download_folder_to_auto_download
import com.aimdi.xtanative.ui.settings.isDesktop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * What saving, liking and downloading need once in the window: the line they
 * say at its foot, and the platform's save dialog for downloads that ask
 * where to go. The window's root composes it once, beside its screens.
 */
@Composable
fun KeepHost() {
    PlatformFilesHost()
    KeepNoticeHost()
}

/**
 * The notice showing now, at the foot of the window above the navigation bar,
 * as XTA's snack bars are: it rises and fades in, and fades as it goes (at
 * once while motion is reduced), still saying what it said while it fades.
 */
@Composable
private fun KeepNoticeHost() {
    val shown by KeepNotices.shown.collectAsState()
    val reduced = LocalReducedMotion.current
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = shown != null
    // A plain holder, not state: what the notice said, while it fades after it has gone.
    val last = remember { arrayOfNulls<ShownNotice>(1) }
    shown?.let { last[0] = it }
    val current = NoticeFade.drawn(shown, last[0], reduced, settled = visible.isIdle) ?: return
    val keeper = LocalKeeper.current
    val files = LocalPlatformFiles.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(current.serial) {
        delay(
            when {
                current.notice.working -> 60_000L
                current.notice is KeepNotice.ChangesSaved -> 8_000L
                // Two choices to read and pick from: as long as an undo.
                current.notice is KeepNotice.PluginInstalled -> 8_000L
                current.notice.long -> 6_000L
                else -> 4_000L
            },
        )
        KeepNotices.hide(current)
    }
    val density = LocalDensity.current
    val lift = WindowInsets.navigationBars.getBottom(density) + with(density) { 16.dp.roundToPx() }
    val open: (@Composable () -> Unit)? = (current.notice as? KeepNotice.SavedTo)?.let { saved ->
        {
            TextButton(onClick = {
                KeepNotices.hide(current)
                scope.launch { if (!files.open(saved.savedUri, saved.fileName)) KeepNotices.show(KeepNotice.OpenFailed) }
            }) { Text(stringResource(Res.string.downloads_open_file), color = MaterialTheme.colorScheme.inversePrimary) }
        }
    } ?: (current.notice as? KeepNotice.AddedToDeck)?.let { added ->
        {
            TextButton(onClick = {
                KeepNotices.hide(current)
                added.open()
            }) { Text(stringResource(Res.string.plugin_open), color = MaterialTheme.colorScheme.inversePrimary) }
        }
    } ?: (current.notice as? KeepNotice.PluginInstalled)?.let { installed ->
        {
            // A choice taken leaves the notice; the other stays in the store's menu.
            Row {
                listOfNotNull(
                    installed.showAsTab?.let { Res.string.settings_show_as_tab to it },
                    installed.pin?.let { Res.string.plugin_pin to it },
                ).forEach { (label, place) ->
                    TextButton(onClick = {
                        KeepNotices.hide(current)
                        place()
                    }) { Text(stringResource(label), color = MaterialTheme.colorScheme.inversePrimary) }
                }
            }
        }
    } ?: (current.notice as? KeepNotice.ChangesSaved)?.let {
        {
            TextButton(onClick = { KeepNotices.undo(current, keeper::keep) }) { Text(stringResource(Res.string.groups_undo), color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
    // In a post's own window the main window's Home claims nothing here.
    val main = LocalSecondaryWindow.current == null
    val position = remember(lift, main) { FootOfWindow(lift) { NoticeArea.bounds.takeIf { main } } }
    val notice = current.notice
    Popup(popupPositionProvider = position, properties = PopupProperties(focusable = false)) {
        AnimatedVisibility(
            visible,
            enter = if (reduced) EnterTransition.None else Motion.fadeEnter(false, Motion.STANDARD_MS) + slideInVertically(tween(Motion.STANDARD_MS)) { it / 2 },
            exit = Motion.fadeExit(reduced),
        ) {
            Snackbar(
                modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp),
                action = open ?: (notice as? KeepNotice.Progress)?.onCancel?.let(::cancelButton),
                actionOnNewLine = notice is KeepNotice.PluginInstalled,
            ) {
                if (notice is KeepNotice.Progress) ProgressLine(notice) else Text(noticeText(notice))
            }
        }
    }
}

/** Which notice the foot of the window draws as notices come and go. */
internal object NoticeFade {
    /**
     * The notice [shown] now; else, while it fades out ([settled] false) and
     * motion is not [reduced], the [last] one shown; else none, and the notice
     * has gone.
     */
    fun drawn(shown: ShownNotice?, last: ShownNotice?, reduced: Boolean, settled: Boolean): ShownNotice? = when {
        shown != null -> shown
        reduced || settled -> null
        else -> last
    }
}

private fun cancelButton(onCancel: () -> Unit): @Composable () -> Unit = {
    TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel), color = MaterialTheme.colorScheme.inversePrimary) }
}

/** A long piece of work: a small ring, filling as it goes once it can say how far, what it does, and its note under it (XTA's PixivWorkingRow). */
@Composable
private fun ProgressLine(notice: KeepNotice.Progress) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val ring = Modifier.size(16.dp)
        val color = MaterialTheme.colorScheme.inversePrimary
        val track = LocalContentColor.current.copy(alpha = 0.16f)
        val fraction = notice.fraction
        if (fraction == null) CircularProgressIndicator(ring, color = color, strokeWidth = 2.dp, trackColor = track)
        else CircularProgressIndicator(progress = { fraction }, modifier = ring, color = color, strokeWidth = 2.dp, trackColor = track)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(notice.text)
            notice.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/**
 * At the foot of the window, [lift] pixels above its edge, centred across
 * where it is composed (the screens beside the frame's navigation, the whole
 * window where there is none), so it stands under the column being read.
 */
private class FootOfWindow(private val lift: Int, private val claimed: () -> IntRect?) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val area = NoticePlace.area(claimed(), anchorBounds)
        return IntOffset(NoticePlace.x(area.left, area.width, windowSize.width, popupContentSize.width), (windowSize.height - popupContentSize.height - lift).coerceAtLeast(0))
    }
}

/**
 * The part of the page a screen asks the foot's notice to centre under, in
 * the window: Home's shown timeline where others are read beside it, so a
 * notice stands under the column read, not across the line between two.
 * Null for the whole page beside the navigation.
 */
internal object NoticeArea {
    private var owner: Any? = null

    var bounds by mutableStateOf<IntRect?>(null)
        private set

    fun claim(by: Any, area: IntRect) {
        owner = by
        if (bounds != area) bounds = area
    }

    /** [by] gone: the area it claimed with it, not one claimed since by another. */
    fun release(by: Any) {
        if (owner !== by) return
        owner = null
        bounds = null
    }
}

/** This element as the [NoticeArea] while it is shown: the foot's notices centre under it. */
@Composable
internal fun Modifier.noticeArea(): Modifier {
    val holder = remember { Any() }
    DisposableEffect(holder) { onDispose { NoticeArea.release(holder) } }
    return onGloballyPositioned { NoticeArea.claim(holder, it.boundsInWindow().roundToIntRect()) }
}

/** Where along the window the foot's notice stands. */
internal object NoticePlace {
    /**
     * The notice's left edge, [width] wide, centred across the area at [areaLeft]
     * [areaWidth] wide, kept inside a window [windowWidth] wide (from its left
     * edge where it is wider than the window). An area with no width yet (not
     * laid out) is the whole window.
     */
    /** Where the notice centres: the part of the page a screen claimed ([NoticeArea]) while it is laid out, else the whole page ([page]). */
    fun area(claimed: IntRect?, page: IntRect): IntRect = claimed?.takeIf { it.width > 0 } ?: page

    fun x(areaLeft: Int, areaWidth: Int, windowWidth: Int, width: Int): Int {
        val (left, across) = if (areaWidth > 0) areaLeft to areaWidth else 0 to windowWidth
        return (left + (across - width) / 2).coerceAtMost(windowWidth - width).coerceAtLeast(0)
    }
}

/** What [notice] says, in the reader's language. */
@Composable
fun noticeText(notice: KeepNotice): String = when (notice) {
    KeepNotice.Downloading -> stringResource(Res.string.downloads_downloading)
    KeepNotice.MediaSaved -> stringResource(Res.string.saved_media_saved)
    is KeepNotice.SavedTo -> stringResource(Res.string.downloads_saved_to, notice.folder)
    KeepNotice.RetryHint -> stringResource(Res.string.downloads_retry_hint)
    KeepNotice.DownloadFailed -> stringResource(Res.string.downloads_failed)
    is KeepNotice.MediaRefused -> stringResource(Res.string.saved_media_status, notice.status)
    KeepNotice.NoMediaFile -> stringResource(Res.string.saved_no_media_file)
    KeepNotice.NeedsDownloadFolder -> stringResource(Res.string.set_a_download_folder_to_auto_download)
    is KeepNotice.Batch -> stringResource(Res.string.downloads_batch, notice.saved, notice.total)
    // The desktop's right-click picks the folder (the save button's onSecondaryClick), as a long press does on a phone.
    KeepNotice.FolderHint -> stringResource(if (isDesktop) Res.string.saved_right_click_hint else Res.string.saved_long_press_hint)
    KeepNotice.LikesStayHere -> stringResource(Res.string.saved_notice_likes)
    is KeepNotice.OnDevice -> "🔒 " + onDeviceText(notice.notice)
    KeepNotice.OpenFailed -> stringResource(Res.string.downloads_open_failed)
    KeepNotice.OfflineFailed -> stringResource(Res.string.offline_failed)
    KeepNotice.OfflineUnavailable -> stringResource(Res.string.offline_unavailable)
    is KeepNotice.OfflineKept ->
        if (notice.article) stringResource(Res.string.offline_article_detail, notice.saved, notice.total)
        else stringResource(Res.string.offline_media_count, notice.saved, notice.total)
    KeepNotice.NoteSaveFailed -> stringResource(Res.string.saved_note_save_error)
    KeepNotice.NoteSaved -> stringResource(Res.string.saved_note_saved)
    KeepNotice.SomethingWentWrong -> stringResource(Res.string.saved_something_wrong)
    is KeepNotice.Said -> notice.text
    is KeepNotice.ChangesSaved -> stringResource(Res.string.groups_changes_saved)
    KeepNotice.UndoFailed -> stringResource(Res.string.groups_undo_failed)
    is KeepNotice.Progress -> notice.text
    KeepNotice.Cancelled -> stringResource(Res.string.downloads_cancelled)
    is KeepNotice.AddedToDeck -> stringResource(Res.string.home_deck_added)
    is KeepNotice.PluginInstalled -> stringResource(Res.string.plugin_installed_named, notice.name)
}

/** The line behind the lock: what the open tab keeps stays on this device. */
@Composable
fun onDeviceText(notice: SavedNotice): String = when (notice) {
    SavedNotice.SAVES -> stringResource(Res.string.saved_notice_saves)
    SavedNotice.LIKES -> stringResource(Res.string.saved_notice_likes)
    SavedNotice.NOTES -> stringResource(Res.string.saved_notice_notes)
}
