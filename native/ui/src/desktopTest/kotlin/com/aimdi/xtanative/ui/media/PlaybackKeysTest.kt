package com.aimdi.xtanative.ui.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackKeysTest {
    /** A player that only notes what it is asked to do. */
    private class Player(state: VideoState) : VideoPlayback {
        override val state = MutableStateFlow(state)
        val asked = mutableListOf<String>()

        override fun playOrPause() {
            asked += "play/pause"
        }

        override fun seekTo(positionMs: Long) {
            asked += "seek $positionMs"
        }

        override fun setMuted(muted: Boolean) {
            asked += "muted $muted"
        }

        override fun setSpeed(speed: Double) {
            asked += "speed $speed"
        }

        override fun setQuality(url: String) = Unit

        override fun setSubtitles(shown: Boolean) = Unit

        override fun retry() = Unit

        override fun qualityFailureSeen() = Unit
    }

    private fun asked(key: VideoKey, state: VideoState): Pair<Boolean, List<String>> {
        val player = Player(state)
        return playbackKey(key, player) to player.asked
    }

    private val minute = VideoState(positionMs = 30_000, durationMs = 60_000, speed = 1.0)

    @Test
    fun skipsStayInsideTheVideo() {
        assertEquals(true to listOf("seek 20000"), asked(VideoKey.BACK, minute))
        assertEquals(true to listOf("seek 40000"), asked(VideoKey.FORWARD, minute))
        assertEquals(listOf("seek 0"), asked(VideoKey.BACK, minute.copy(positionMs = 4_000)).second, "not before the start")
        assertEquals(listOf("seek 60000"), asked(VideoKey.FORWARD, minute.copy(positionMs = 55_000)).second, "nor past the end")
        assertEquals(listOf("seek 0"), asked(VideoKey.RESTART, minute).second)
    }

    @Test
    fun theEndAndTheTenthsWaitForTheLength() {
        assertEquals(listOf("seek 60000"), asked(VideoKey.END, minute).second)
        assertEquals(listOf("seek 30000"), asked(VideoKey.JUMP_5, minute).second)
        assertEquals(listOf("seek 0"), asked(VideoKey.JUMP_0, minute).second)
        val loading = minute.copy(durationMs = 0)
        assertEquals(true to emptyList(), asked(VideoKey.END, loading), "taken, but every place would be the start")
        assertEquals(true to emptyList(), asked(VideoKey.JUMP_9, loading))
    }

    @Test
    fun speedStepsAlongTheOffersAndStopsAtEitherEnd() {
        assertEquals(listOf("speed 1.25"), asked(VideoKey.FASTER, minute).second)
        assertEquals(listOf("speed 0.75"), asked(VideoKey.SLOWER, minute).second)
        assertEquals(listOf("speed 2.0"), asked(VideoKey.FASTER, minute.copy(speed = 2.0)).second)
        assertEquals(listOf("speed 0.25"), asked(VideoKey.SLOWER, minute.copy(speed = 0.25)).second)
    }

    @Test
    fun muteTurnsTheVideoTheOtherWay() {
        assertEquals(listOf("muted true"), asked(VideoKey.MUTE, minute.copy(muted = false)).second)
        assertEquals(listOf("muted false"), asked(VideoKey.MUTE, minute.copy(muted = true)).second)
        assertFalse(VideoMute.muted(setting = true), "and the app's choice with it")
        assertEquals(listOf("play/pause"), asked(VideoKey.PLAY_PAUSE, minute).second)
    }

    @Test
    fun keysThatAreNotTheVideosAreLeftAlone() {
        listOf(VideoKey.NONE, VideoKey.LEAVE, VideoKey.FULLSCREEN).forEach { key ->
            val (taken, calls) = asked(key, minute)
            assertFalse(taken, "$key")
            assertTrue(calls.isEmpty())
        }
    }
}
