package com.aimdi.xtanative.ui.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.RingedFocus
import com.aimdi.xtanative.ui.common.keyboardFocusRing
import com.aimdi.xtanative.ui.common.menuToggle
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.close
import com.aimdi.xtanative.ui.generated.resources.reader_download
import com.aimdi.xtanative.ui.generated.resources.reader_media_pause
import com.aimdi.xtanative.ui.generated.resources.reader_media_play
import com.aimdi.xtanative.ui.generated.resources.reader_more_options
import com.aimdi.xtanative.ui.generated.resources.reader_video
import com.aimdi.xtanative.ui.generated.resources.reader_video_failed
import com.aimdi.xtanative.ui.generated.resources.reader_video_fill
import com.aimdi.xtanative.ui.generated.resources.reader_video_fit
import com.aimdi.xtanative.ui.generated.resources.reader_video_mute
import com.aimdi.xtanative.ui.generated.resources.reader_video_quality
import com.aimdi.xtanative.ui.generated.resources.reader_video_restart
import com.aimdi.xtanative.ui.generated.resources.reader_video_seconds
import com.aimdi.xtanative.ui.generated.resources.reader_video_speed
import com.aimdi.xtanative.ui.generated.resources.reader_video_speed_value
import com.aimdi.xtanative.ui.generated.resources.reader_video_subtitles
import com.aimdi.xtanative.ui.generated.resources.video_fullscreen
import com.aimdi.xtanative.ui.generated.resources.video_fullscreen_exit
import com.aimdi.xtanative.ui.generated.resources.video_picture_in_picture
import com.aimdi.xtanative.ui.generated.resources.video_rotate
import com.aimdi.xtanative.ui.post.LocalMenuRowMetrics
import com.aimdi.xtanative.ui.post.MenuRowMetrics
import com.aimdi.xtanative.ui.theme.keyboardFocusShown
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import com.aimdi.xtanative.ui.common.holdingText

private enum class VideoSheet { MORE, SPEED, QUALITY }

/**
 * What the controls offer beyond playing (XtaControls' options). Full screen
 * ([fullscreen]) has the mute button in its bar and fit or fill
 * ([onToggleFill]) in its menu; in place, the corner badge mutes
 * ([MuteCorner]) and the seek bar stops short of it. [onFullscreen] goes full
 * screen in place and leaves it full screen; [onPictureInPicture] shrinks
 * the app into a floating window where the platform has one; [onTurn]
 * turns full screen sideways and back, on a phone; [onClose] leaves full
 * screen from a close button in the top-start corner, where a desktop's
 * viewers keep theirs. A [live] stream is not
 * sped up by a held press.
 */
internal class VideoChrome(
    val fullscreen: Boolean = false,
    val onFullscreen: (() -> Unit)? = null,
    val onPictureInPicture: (() -> Unit)? = null,
    val fill: Boolean = false,
    val onToggleFill: (() -> Unit)? = null,
    val onDownload: (() -> Unit)? = null,
    val onTurn: (() -> Unit)? = null,
    val onClose: (() -> Unit)? = null,
    val keys: ControlsKeys? = null,
    /** The mute button in the bar in place too, as full screen has it, rather than in the corner: the desktop viewer's. */
    val muteInBar: Boolean = false,
    val live: Boolean = false,
) {
    /** Whether the bar holds the mute button, and the seek bar runs its full width. */
    val barMute: Boolean get() = fullscreen || muteInBar
}

/**
 * Full screen's keys and its controls between them: [show] brings the
 * controls up for Tab, which can only reach them shown; [shown] says
 * whether they are; and [holder], the full screen's own focus, gets the
 * keys back when the controls hide with the focus on one of them, so Esc
 * and the video's keys never go dead.
 */
@Stable
internal class ControlsKeys(val holder: FocusRequester) {
    /** Goes up each time the controls are asked to show. */
    var asked by mutableIntStateOf(0)
        private set

    /** Whether the controls are shown now, set by them. */
    var shown = false
        internal set

    fun show() {
        asked++
    }
}

/**
 * XTA's video controls (_video_controls.dart): a tap shows or hides them, and
 * they hide by themselves a few seconds after the last touch. The play button
 * is in the middle; at the bottom, over the seek bar, the time, then (full
 * screen) mute and picture-in-picture, the menu (speed, quality, subtitles,
 * fit or fill when full screen, download) and the full-screen button. A double
 * tap on either half skips ten seconds that way, and a finger held on a
 * playing video plays it at twice the speed until it is lifted
 * ([VideoRules.holdSpeed]). They take no insets: their caller keeps them
 * clear of the system bars.
 */
@Composable
internal fun VideoControls(playback: VideoPlayback, chrome: VideoChrome, modifier: Modifier = Modifier) {
    val state by playback.state.collectAsStateWithLifecycle()
    var visible by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    var skipped by remember { mutableIntStateOf(0) }
    var sheet by remember { mutableStateOf<VideoSheet?>(null) }
    val touch: () -> Unit = { touches++ }
    // A control the keyboard moved to keeps them up: hidden, it would take the focus with it.
    var keyFocusInside by remember { mutableStateOf(false) }
    val keyboard = keyboardFocusShown()
    LaunchedEffect(visible, touches, sheet, keyFocusInside && keyboard) {
        if (VideoRules.controlsHide(visible, sheet != null, keyFocusInside && keyboard)) {
            delay(VideoRules.CONTROLS_SHOWN_MS)
            visible = false
        }
    }
    chrome.keys?.let { keys ->
        SideEffect { keys.shown = visible }
        LaunchedEffect(keys.asked) {
            if (keys.asked > 0) {
                visible = true
                touch()
            }
        }
        // Hiding with the focus on one of them: the keys to full screen's own focus, while the control is still there to leave.
        LaunchedEffect(visible) { if (!visible && keyFocusInside) runCatching { keys.holder.requestFocus() } }
    }
    LaunchedEffect(skipped) {
        if (skipped != 0) {
            delay(600)
            skipped = 0
        }
    }
    // A change of speed (< and > on the desktop, or the menu) is said for a moment, as the web's players do.
    var speedSeen by remember { mutableStateOf(state.speed) }
    var speedShown by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(state.speed) {
        if (kotlin.math.abs(state.speed - speedSeen) < 0.001) return@LaunchedEffect
        speedSeen = state.speed
        speedShown = state.speed
        delay(SPEED_SHOWN_MS)
        speedShown = null
    }
    // The speed to go back to once the finger held on the video is lifted; null while none is.
    var heldFrom by remember(playback) { mutableStateOf<Double?>(null) }
    val release = {
        heldFrom?.let(playback::setSpeed)
        heldFrom = null
    }
    DisposableEffect(playback) { onDispose(release) }
    val live by rememberUpdatedState(chrome.live)
    // Whether the press now down is a finger's, not a mouse's.
    val pressedByTouch = remember { booleanArrayOf(false) }
    Box(
        modifier
            .fillMaxSize()
            // A mouse moving over the video shows the controls and keeps them up while it moves, as a desktop's players do.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) pressedByTouch[0] = event.changes.none { it.type == PointerType.Mouse }
                        if (event.type == PointerEventType.Move && event.changes.any { it.type == PointerType.Mouse }) {
                            visible = true
                            touch()
                        }
                    }
                }
            }
            .pointerInput(playback) {
                detectTapGestures(
                    onTap = { visible = !visible },
                    // Lifted, or taken by a swipe: the held speed ends with the press.
                    onPress = {
                        tryAwaitRelease()
                        release()
                    },
                    onLongPress = {
                        val now = playback.state.value
                        val fast = VideoRules.holdSpeed(pressedByTouch[0], now.playing, live, now.durationMs, now.speed)
                        if (fast == null) {
                            // No speed to hold: the press stays the tap it was before a held one meant anything.
                            visible = !visible
                        } else {
                            heldFrom = now.speed
                            playback.setSpeed(fast)
                        }
                    },
                    onDoubleTap = { at ->
                        val back = at.x < size.width / 2f
                        val now = playback.state.value
                        val delta = (if (back) -VideoRules.SEEK_SECONDS else VideoRules.SEEK_SECONDS) * 1000L
                        playback.seekTo(VideoRules.seekTarget(now.positionMs, delta, now.durationMs))
                        skipped = if (back) -VideoRules.SEEK_SECONDS else VideoRules.SEEK_SECONDS
                    },
                )
            },
    ) {
        AnimatedVisibility(visible, enter = fadeIn(tween(MOTION_STANDARD_MS)), exit = fadeOut(tween(MOTION_STANDARD_MS))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).onFocusChanged { keyFocusInside = it.hasFocus }) {
                PlayPauseButton(state, Modifier.align(Alignment.Center)) {
                    touch()
                    playback.playOrPause()
                }
                BottomBar(state, playback, chrome, touch, onMenu = { sheet = VideoSheet.MORE }, modifier = Modifier.align(Alignment.BottomCenter)) {
                    VideoMenu(sheet, state, playback, chrome) { sheet = it }
                }
                chrome.onClose?.let { close ->
                    Box(Modifier.align(Alignment.TopStart).padding(4.dp)) { ControlButton(Icons.Filled.Close, stringResource(Res.string.close), close) }
                }
            }
        }
        if (skipped != 0) SkipBadge(skipped, Modifier.align(if (skipped < 0) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight))
        (state.speed.takeIf { heldFrom != null } ?: speedShown)?.let { SpeedBadge(it, Modifier.align(Alignment.TopCenter)) }
        if (state.qualityFailed) QualityFailed(playback, Modifier.align(Alignment.TopCenter))
        if (state.failed) FailedOverlay(playback)
    }
}

/** The viewer's controls as they were before full screen came: the mute button in the bar and fit or fill in the menu, clear of the navigation bar. */
@Composable
internal fun VideoControls(playback: VideoPlayback, fill: Boolean, onToggleFill: () -> Unit, onDownload: (() -> Unit)?, modifier: Modifier = Modifier) =
    VideoControls(playback, VideoChrome(fullscreen = true, fill = fill, onToggleFill = onToggleFill, onDownload = onDownload), modifier.navigationBarsPadding())

/** The time, then the buttons, over the seek bar, the ⋮ [menu] at its button; in place, the bar stops short of the mute corner. */
@Composable
private fun BottomBar(state: VideoState, playback: VideoPlayback, chrome: VideoChrome, touch: () -> Unit, onMenu: () -> Unit, modifier: Modifier, menu: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            PositionText(state)
            Spacer(Modifier.weight(1f))
            if (chrome.barMute) {
                MuteButton(state.muted) {
                    touch()
                    toggleMute(playback, state.muted)
                }
            }
            chrome.onTurn?.let { turn ->
                ControlButton(ReaderIcons.ScreenRotation, stringResource(Res.string.video_rotate)) {
                    touch()
                    turn()
                }
            }
            chrome.onPictureInPicture?.let { enter -> ControlButton(ReaderIcons.PictureInPicture, stringResource(Res.string.video_picture_in_picture), enter) }
            // The menu stands at its button where it is a pointer's menu (the desktop).
            Box {
                ControlButton(Icons.Filled.MoreVert, stringResource(Res.string.reader_more_options), onMenu)
                menu()
            }
            chrome.onFullscreen?.let { toggle ->
                if (chrome.fullscreen) {
                    ControlButton(ReaderIcons.FullscreenExit, stringResource(Res.string.video_fullscreen_exit), toggle)
                } else {
                    ControlButton(ReaderIcons.Fullscreen, stringResource(Res.string.video_fullscreen), toggle)
                }
            }
        }
        val end = if (chrome.barMute) 16.dp else MuteCornerReserve
        SeekBar(state, Modifier.offset(y = (-8).dp).padding(start = 14.dp, end = end, bottom = 6.dp), onTouch = touch) { playback.seekTo(it) }
    }
}

/** Mute is the app's, not one video's: the next one starts as this one was left (VideoContextState). */
internal fun toggleMute(playback: VideoPlayback, muted: Boolean) {
    VideoMute.set(!muted)
    playback.setMuted(!muted)
}

@Composable
private fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconTip(label) { IconButton(onClick = onClick) { Icon(icon, contentDescription = label, tint = Color.White) } }
}

/** Full screen's sound button, said as on or off, with its name under the pointer and a ring for the keyboard as the bar's other buttons have. */
@Composable
private fun MuteButton(muted: Boolean, onToggle: () -> Unit) {
    val label = stringResource(Res.string.reader_video_mute)
    IconTip(label) {
        IconToggleButton(checked = muted, onCheckedChange = { onToggle() }, modifier = Modifier.semantics { contentDescription = label }) {
            Crossfade(targetState = muted, animationSpec = tween(MOTION_FAST_MS)) { quiet ->
                Icon(if (quiet) ReaderIcons.VolumeOff else ReaderIcons.VolumeUp, contentDescription = null, tint = Color.White)
            }
        }
    }
}

private val MuteDisc = 30.dp
private val MuteInset = 12.dp
private val TouchTarget = 48.dp

/** kVideoMuteCornerReserve: where the seek bar stops in place, clear of the mute corner's touch target. */
private val MuteCornerReserve = MuteInset + MuteDisc + MuteInset + 2.dp

/**
 * The always-shown sound switch at the bottom end of a video in place
 * (video_mute_badge.dart): a small dark disc with the speaker, its edge [inset]
 * in from the corner (12 dp), [disc] across (30 dp), inside a full touch target.
 */
@Composable
internal fun MuteCorner(muted: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, disc: Dp = MuteDisc, inset: Dp = MuteInset) {
    val label = stringResource(Res.string.reader_video_mute)
    // The round ring alone marks the keyboard's focus, no white disc under it.
    RingedFocus {
        Box(
            modifier
                .padding(inset - (TouchTarget - disc) / 2)
                .size(TouchTarget)
                .keyboardFocusRing()
                .clip(CircleShape)
                // The round ring above is the keyboard's one; the row's lighting would ring it a second time.
                .toggleable(value = muted, interactionSource = null, indication = ripple(color = Color.White), role = Role.Switch, onValueChange = { onToggle() })
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(disc)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.4f))
                    .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f), 0.5f to Color.Transparent))
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(targetState = muted, animationSpec = tween(MOTION_FAST_MS)) { quiet ->
                    Icon(if (quiet) ReaderIcons.VolumeOff else ReaderIcons.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** The round button in the middle: play or pause, and start over once the video has ended. */
@Composable
private fun PlayPauseButton(state: VideoState, modifier: Modifier, onClick: () -> Unit) {
    // Named by what a press does now, not "Video" as the seek bar beside it.
    val label = stringResource(
        when {
            state.completed -> Res.string.reader_video_restart
            state.playing -> Res.string.reader_media_pause
            else -> Res.string.reader_media_play
        },
    )
    // The round ring alone marks the keyboard's focus, no white disc under it.
    RingedFocus {
        Box(
            modifier
                .size(64.dp)
                // Its own ring: on black, an icon button's focus shade is not seen.
                .keyboardFocusRing()
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.54f))
                .clickable(interactionSource = null, indication = ripple(color = Color.White), onClick = onClick)
                .clearAndSetSemantics {
                    contentDescription = label
                    role = Role.Button
                    onClick {
                        onClick()
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val shown = when {
                state.completed -> ReaderIcons.Replay
                state.playing -> ReaderIcons.Pause
                else -> Icons.Filled.PlayArrow
            }
            Crossfade(targetState = shown, animationSpec = tween(MOTION_STANDARD_MS)) { icon ->
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
    }
}

/**
 * "0:12 / 1:30": where the video is, in bold, over how long it is. Read left
 * to right in every language, as the seek bar below it runs: in a
 * right-to-left one the bidirectional order would otherwise put the length first.
 */
@Composable
private fun PositionText(state: VideoState) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append(VideoRules.timeText(state.positionMs) + " ") }
            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.75f))) { append("/ " + VideoRules.timeText(state.durationMs)) }
        },
        fontSize = 14.sp,
        style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
    )
}

/**
 * Rounded bars, as media_kit's square ones are not: what has played in the
 * accent, what has loaded behind it. A tap or a drag moves the place, which
 * is sought once the finger lifts.
 */
@Composable
private fun SeekBar(state: VideoState, modifier: Modifier, onTouch: () -> Unit, onSeek: (Long) -> Unit) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    var barWidth by remember { mutableIntStateOf(0) }
    var timeWidth by remember { mutableIntStateOf(0) }
    val accent = MaterialTheme.colorScheme.primary
    val label = stringResource(Res.string.reader_video)
    val played = dragged ?: VideoRules.fraction(state.positionMs, state.durationMs)
    val buffered = VideoRules.fraction(state.bufferedMs, state.durationMs)
    val position = VideoRules.timeText(state.positionMs) + " / " + VideoRules.timeText(state.durationMs)
    val rise = SEEK_TIME_RISE.holdingText(SEEK_TIME_LINE, 2.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { barWidth = it.width }
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = position
                progressBarRangeInfo = ProgressBarRangeInfo(played, 0f..1f)
                setProgress { target ->
                    onSeek((target.coerceIn(0f, 1f) * state.durationMs).toLong())
                    true
                }
            }
            .pointerInput(state.durationMs) {
                detectTapGestures(
                    onPress = { at ->
                        onTouch()
                        dragged = (at.x / size.width).coerceIn(0f, 1f)
                        if (tryAwaitRelease()) dragged?.let { onSeek((it * state.durationMs).toLong()) }
                        dragged = null
                    },
                )
            }
            .pointerInput(state.durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { at -> dragged = (at.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        dragged?.let { onSeek((it * state.durationMs).toLong()) }
                        dragged = null
                    },
                    onDragCancel = { dragged = null },
                ) { change, _ ->
                    onTouch()
                    dragged = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            },
    ) {
        val track = Color.White.copy(alpha = 0.3f)
        val loaded = Color.White.copy(alpha = 0.5f)
        Canvas(Modifier.fillMaxSize()) {
            val height = 10.dp.toPx()
            val top = (size.height - height) / 2f
            val radius = CornerRadius(height / 2f)
            drawRoundRect(track, Offset(0f, top), Size(size.width, height), radius)
            drawRoundRect(loaded, Offset(0f, top), Size(size.width * buffered, height), radius)
            drawRoundRect(accent, Offset(0f, top), Size(size.width * played, height), radius)
            drawCircle(accent, radius = 6.dp.toPx(), center = Offset(size.width * played, size.height / 2f))
        }
        // While the finger moves along the bar, the time it would seek to rides above it.
        dragged?.takeIf { state.durationMs > 0 }?.let { at ->
            Text(
                VideoRules.timeText((at * state.durationMs).toLong()),
                color = Color.White,
                fontSize = 12.sp,
                maxLines = 1,
                // From the bar's left edge, as the bar is drawn and touched, in a right-to-left language too.
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset(SeekTime.left(at, barWidth, timeWidth), -rise.roundToPx()) }
                    .onSizeChanged { timeWidth = it.width }
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** How far above the bar's top the time being sought stands, clear of the finger. */
private val SEEK_TIME_RISE = 22.dp

/** The time's line at the normal text size: it rises further once a large text size makes it taller, so it stays off the bar. */
private val SEEK_TIME_LINE = 20.dp

/** Where the time being sought stands along the seek bar. */
internal object SeekTime {
    /** The label's left edge: centred on the place [fraction] of [barWidth], kept whole within the bar. */
    fun left(fraction: Float, barWidth: Int, labelWidth: Int): Int =
        ((fraction * barWidth).toInt() - labelWidth / 2).coerceIn(0, (barWidth - labelWidth).coerceAtLeast(0))
}

/** "10 s" in a round badge at the side a double tap skipped to. */
@Composable
private fun SkipBadge(seconds: Int, modifier: Modifier) {
    Column(
        modifier.padding(horizontal = 24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.54f)).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(if (seconds < 0) ReaderIcons.FastRewind else ReaderIcons.FastForward, contentDescription = null, tint = Color.White)
        Text(stringResource(Res.string.reader_video_seconds, kotlin.math.abs(seconds)), color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

/** How long a new speed is said over the video ([SpeedBadge]). */
private const val SPEED_SHOWN_MS = 1_000L

/** The speed the video now plays at, "1.5x", for a moment after it changed. */
@Composable
private fun SpeedBadge(speed: Double, modifier: Modifier) {
    Text(
        stringResource(Res.string.reader_video_speed_value, VideoRules.speedText(speed)),
        color = Color.White,
        modifier = modifier.padding(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** A change of quality that would not play, said for a moment over the variant that plays on (_video_controls.dart's snack bar). */
@Composable
private fun QualityFailed(playback: VideoPlayback, modifier: Modifier) {
    LaunchedEffect(Unit) {
        delay(3_000)
        playback.qualityFailureSeen()
    }
    Text(
        stringResource(Res.string.reader_video_failed),
        color = Color.White,
        modifier = modifier.padding(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** A video that would not start: why, and a way to start the player again (_video.dart's error poster). */
@Composable
private fun FailedOverlay(playback: VideoPlayback) {
    Column(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.54f)).padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(ReaderIcons.ErrorOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
        Text(stringResource(Res.string.reader_video_failed), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 12.dp))
        Button(onClick = playback::retry) { Text(stringResource(Res.string.reader_video_restart)) }
    }
}

/** The ⋮ menu, and the speed and quality lists it leads to, in the platform's [VideoMenuSurface]. */
@Composable
private fun VideoMenu(sheet: VideoSheet?, state: VideoState, playback: VideoPlayback, chrome: VideoChrome, show: (VideoSheet?) -> Unit) {
    sheet ?: return
    VideoMenuSurface(onDismiss = { show(null) }) { close ->
        when (sheet) {
            VideoSheet.MORE -> MoreRows(state, playback, chrome, show, close)
            VideoSheet.SPEED -> VideoRules.SPEEDS.reversed().forEach { speed ->
                CheckRow(stringResource(Res.string.reader_video_speed_value, VideoRules.speedText(speed)), kotlin.math.abs(speed - state.speed) < 0.01) {
                    close { playback.setSpeed(speed) }
                }
            }
            VideoSheet.QUALITY -> state.qualities.forEach { quality ->
                CheckRow(quality.label, quality.url == state.url) {
                    close { playback.setQuality(quality.url) }
                }
            }
        }
    }
}

/**
 * Where the video's ⋮ menu shows its rows ([content]): on a phone, a sheet
 * rising from the foot of the screen; on the desktop, a dark menu standing
 * at the ⋮ button over the video, as a desktop player's settings menu does.
 * Composed beside the button. [content]'s `close` closes it, then does what
 * it is given.
 */
@Composable
internal expect fun VideoMenuSurface(onDismiss: () -> Unit, content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit)

/** The ⋮ menu's rows, in XTA's order: speed, quality, subtitles, fit or fill, download. */
@Composable
private fun MoreRows(state: VideoState, playback: VideoPlayback, chrome: VideoChrome, show: (VideoSheet?) -> Unit, close: (then: () -> Unit) -> Unit) {
    SheetRow(ReaderIcons.Speed, stringResource(Res.string.reader_video_speed)) { show(VideoSheet.SPEED) }
    if (state.qualities.size > 1) SheetRow(ReaderIcons.HighQuality, stringResource(Res.string.reader_video_quality)) { show(VideoSheet.QUALITY) }
    if (state.hasSubtitles) {
        SheetRow(if (state.subtitles) ReaderIcons.ClosedCaption else ReaderIcons.ClosedCaptionOff, stringResource(Res.string.reader_video_subtitles), checked = state.subtitles) {
            close { playback.setSubtitles(!state.subtitles) }
        }
    }
    chrome.onToggleFill?.let { toggle ->
        SheetRow(if (chrome.fill) ReaderIcons.FullscreenExit else ReaderIcons.AspectRatio, stringResource(if (chrome.fill) Res.string.reader_video_fit else Res.string.reader_video_fill)) {
            close(toggle)
        }
    }
    chrome.onDownload?.let { download ->
        SheetRow(ReaderIcons.Download, stringResource(Res.string.reader_download)) {
            close(download)
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, checked: Boolean? = null, onClick: () -> Unit) {
    val look = VideoMenuRowLook.of(LocalMenuRowMetrics.current)
    // A row that switches something (subtitles) says on or off, as a check box does; the others are buttons.
    Row((checked?.let { Modifier.menuToggle(it) } ?: Modifier).then(look.row(onClick)), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(look.icon))
        Text(label, style = look.text(), modifier = Modifier.weight(1f).padding(start = look.gap))
        if (checked == true) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(look.icon))
    }
}

@Composable
private fun CheckRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val look = VideoMenuRowLook.of(LocalMenuRowMetrics.current)
    Row(look.choice(selected, onClick), verticalAlignment = Alignment.CenterVertically) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(look.icon)) else Spacer(Modifier.width(look.icon))
        Text(label, style = look.text(), modifier = Modifier.padding(start = look.gap))
    }
}

/** A row of the video's menu: a sheet's roomy one, or a pointer menu's denser one ([MenuRowMetrics.Pointer]). */
private class VideoMenuRowLook(val vertical: Dp, val icon: Dp, val gap: Dp, val minHeight: Dp, val pointer: Boolean) {
    fun row(onClick: () -> Unit): Modifier =
        Modifier.fillMaxWidth().heightIn(min = minHeight).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = vertical)

    /** [row] for one of a set of choices, said as the chosen one or not. */
    fun choice(selected: Boolean, onClick: () -> Unit): Modifier =
        Modifier.fillMaxWidth().heightIn(min = minHeight).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = vertical)

    @Composable
    fun text(): TextStyle = if (pointer) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge

    companion object {
        private val Sheet = VideoMenuRowLook(vertical = 14.dp, icon = 24.dp, gap = 16.dp, minHeight = 0.dp, pointer = false)

        fun of(metrics: MenuRowMetrics): VideoMenuRowLook =
            if (metrics == MenuRowMetrics.Pointer) VideoMenuRowLook(metrics.verticalPadding, metrics.iconSize, metrics.gap, metrics.minHeight, pointer = true) else Sheet
    }
}
