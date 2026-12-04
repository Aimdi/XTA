package com.aimdi.xtanative.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.aimdi.xtanative.store.settings.MediaPrefs
import com.aimdi.xtanative.ui.common.LocalSettingsStore

/**
 * A platform's player for one video at a time, which XTA's controls drive
 * ([VideoPlayback]) and [Picture] shows: a feed's tiles take turns at one
 * ([PlayerTurns]); the viewer's page and a tile of a screen without a feed's
 * player have one each.
 */
internal interface VideoPlayer : PlayerCore {
    /**
     * Its picture, fitted to [modifier]'s box or, with [fill], filling it as
     * a tile's poster does. It is drawn in one place at a time: the place
     * composed last has it.
     */
    @Composable
    fun Picture(fill: Boolean, modifier: Modifier)
}

/** Makes the platform's players, as Settings › Media says ([VideoOptions]). */
internal fun interface VideoPlayers {
    fun make(options: VideoOptions): VideoPlayer

    /** Gets ready to make one soon, without waiting: a video is on screen. */
    fun warm() {}
}

/**
 * The players of this platform: Media3's on Android, libmpv's on the
 * desktop; none on a desktop without libmpv, where a video's poster leads to
 * the system's player.
 */
@Composable
internal expect fun rememberVideoPlayers(): VideoPlayers?

/** The videos kept on disk for playing again ([VideoCaching]): how much they take, and a way to drop them. */
internal interface VideoCacheControl {
    /** Bytes on disk now. */
    fun size(): Long

    /** Drops every video kept; what plays now reads from the network again. */
    fun clear()
}

/** The platform's video cache; null where the player keeps none on disk (the desktop). */
@Composable
internal expect fun rememberVideoCache(): VideoCacheControl?

/** Whether the phone saves data now (Android's Data Saver), when videos wait for a tap; never on the desktop. */
@Composable
internal expect fun rememberDataSaver(): Boolean

/** Pauses [player] when the app is left, unless Background play keeps a video that is heard going (pauseUponEnteringBackgroundMode). */
@Composable
internal fun PausesWhenLeft(player: VideoPlayer) {
    val settingsStore = LocalSettingsStore.current
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val background = settingsStore.state.value?.get(MediaPrefs.backgroundPlayback) ?: true
        if (VideoRules.pausesWhenLeft(background, heard = !player.state.value.muted)) player.setActive(false)
    }
}
