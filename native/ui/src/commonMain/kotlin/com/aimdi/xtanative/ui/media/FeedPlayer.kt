package com.aimdi.xtanative.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.store.settings.MediaPrefs
import com.aimdi.xtanative.ui.common.LocalSettingsStore

/**
 * A feed's one player (XTA's video pool, kept to one): its tiles take turns
 * at it ([turns]), an X video under XTA's controls ([TileVideo]), a GIF
 * looping ([TileGif]); a network's tile plays as an X video does
 * (`ui/plugins`' MediaTiles). [Video], a silent looping preview while
 * Autoplay videos is on, media loads by itself and no data is saved on a
 * metered network, stays for what calls it.
 */
internal class FeedPlayer(val turns: PlayerTurns<VideoPlayer>, val warm: () -> Unit = {}) : InlinePlayer {
    @Composable
    override fun Video(url: String, modifier: Modifier) {
        val settings by LocalSettingsStore.current.state.collectAsStateWithLifecycle()
        if (settings?.get(MediaPrefs.autoplay) != true || settings?.get(MediaPrefs.loadManually) == true || savesMobileData()) return
        LoopingVideo(turns, VideoSource.looping(url), poster = null, modifier)
    }

    override fun pause() = turns.pause()

    override fun resume() = turns.resume()
}

/** A feed's one player over [players], let go with the feed: what `rememberInlinePlayer` gives where the platform plays videos. */
@Composable
internal fun rememberFeedPlayer(players: VideoPlayers): InlinePlayer {
    val turns = rememberPlayerTurns(players, shared = true)
    return remember(turns) { FeedPlayer(turns, players::warm) }
}

/**
 * The player a tile plays in: its feed's, else one of its own; null where
 * nothing plays in place (a desktop without libmpv). A tile on screen gets
 * the players ready ([VideoPlayers.warm]): the desktop loads libmpv for the
 * first video, not for every start.
 */
@Composable
internal fun rememberTilePlayer(): PlayerTurns<VideoPlayer>? {
    (LocalInlinePlayer.current as? FeedPlayer)?.let { feed ->
        LaunchedEffect(feed) { feed.warm() }
        return feed.turns
    }
    val players = rememberVideoPlayers() ?: return null
    LaunchedEffect(players) { players.warm() }
    return rememberPlayerTurns(players, shared = false)
}

/** Turns at a player made as the settings say when first wanted, let go with the caller. */
@Composable
private fun rememberPlayerTurns(players: VideoPlayers, shared: Boolean): PlayerTurns<VideoPlayer> {
    val settingsStore = LocalSettingsStore.current
    val turns = remember(players) {
        val options = VideoOptions.of(settingsStore.state.value)
        PlayerTurns({ players.make(options) }, options.backgroundPlay, shared)
    }
    DisposableEffect(turns) { onDispose(turns::release) }
    return turns
}
