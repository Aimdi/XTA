package com.aimdi.xtanative.ui.speech

import com.aimdi.xtanative.services.speech.SpeechEngine
import com.aimdi.xtanative.services.speech.SpeechReader
import com.aimdi.xtanative.services.speech.Tts
import com.aimdi.xtanative.services.speech.TtsChoice
import com.aimdi.xtanative.services.speech.TtsFailureAction
import com.aimdi.xtanative.services.speech.UtteranceOutcome
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.SettingsStore
import com.aimdi.xtanative.store.settings.SpeechPrefs
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * The app's reading runs on [Dispatchers.Default], as it does in the app, so
 * the test waits for what it checks to have happened (a state, a notice, a
 * chunk the engine was handed) rather than for time to pass or a state that
 * may still be the previous reading's.
 */
class AppSpeechTest {
    /** Plays an engine, from any thread: records what it is handed, and holds an utterance while [hold] is set. */
    private class Engine(@Volatile var ready: Boolean = true) : SpeechEngine {
        private val said = MutableStateFlow<List<String>>(emptyList())
        val spoken: StateFlow<List<String>> = said
        val choices = CopyOnWriteArrayList<TtsChoice>()

        @Volatile
        var hold: CompletableDeferred<Unit>? = null

        @Volatile
        private var current: CompletableDeferred<UtteranceOutcome>? = null
        override val maxChunkChars = 3500

        override suspend fun prepare(choice: TtsChoice, textLanguage: String?): Boolean {
            choices += choice
            return ready
        }

        /** A held [chunk] shows in [spoken] only once [stop] can cut it short. */
        override suspend fun say(chunk: String): UtteranceOutcome {
            val held = hold ?: return UtteranceOutcome.COMPLETED.also { said.update { it + chunk } }
            val utterance = CompletableDeferred<UtteranceOutcome>().also { current = it }
            held.invokeOnCompletion { utterance.complete(UtteranceOutcome.COMPLETED) }
            said.update { it + chunk }
            return utterance.await()
        }

        override suspend fun stop() {
            current?.complete(UtteranceOutcome.CANCELLED)
        }

        /** Waits until [chunk] is being said. */
        suspend fun saying(chunk: String) {
            spoken.first { chunk in it }
        }
    }

    private fun settings() = SettingsStore(StoreDir(Files.createTempDirectory("speech-test").toFile()))

    private fun timed(block: suspend CoroutineScope.() -> Unit): Unit = runBlocking { withTimeout(30_000) { block() } }

    @Test
    fun readsWithTheVoiceSettingsAndShowsTheTitleWhileReading(): Unit = timed {
        val engine = Engine().apply { hold = CompletableDeferred() }
        val store = settings()
        store.set(SpeechPrefs.rate, 0.7)
        store.set(SpeechPrefs.voiceName, "de-de-x-nfh")
        store.set(SpeechPrefs.voiceLocale, "de-DE")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = AppSpeech(SpeechReader(listOf(engine)), store, scope, hasEngine = true)
        speech.speak("Maya", "Hallo, wie geht es dir heute?")
        engine.saying("Hallo, wie geht es dir heute?")
        assertTrue(speech.playback.value.speaking)
        assertTrue(speech.isReading("Maya"))
        assertFalse(speech.isReading("Someone else"))
        assertEquals(TtsChoice(voiceName = "de-de-x-nfh", voiceLocale = "de-DE", rate = 0.7), engine.choices.first())
        speech.toggle("Maya", "ignored")
        speech.playback.first { !it.speaking }
        assertNull(speech.notice.value)
        assertEquals(listOf("Hallo, wie geht es dir heute?"), engine.spoken.value)
        scope.cancel()
    }

    @Test
    fun aPostsOwnListenReadsItRatherThanStopAnotherOfItsAuthor(): Unit = timed {
        val engine = Engine().apply { hold = CompletableDeferred() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = AppSpeech(SpeechReader(listOf(engine)), settings(), scope, hasEngine = true)
        speech.speak("Maya", "The first post.")
        engine.saying("The first post.")
        assertTrue(speech.isReading("Maya", "The first post."))
        assertFalse(speech.isReading("Maya", "The second post."))
        speech.toggleExactly("Maya", "The second post.")
        // Not the first reading's state, which still names Maya until the second takes its place.
        engine.saying("The second post.")
        assertTrue(speech.isReading("Maya", "The second post."))
        assertFalse(speech.isReading("Maya", "The first post."))
        speech.toggleExactly("Maya", "The second post.")
        speech.playback.first { !it.speaking }
        assertEquals(listOf("The first post.", "The second post."), engine.spoken.value)
        scope.cancel()
    }

    @Test
    fun noEngineThatReadsLeavesTheWayOutXtaOffers(): Unit = timed {
        val engine = Engine(ready = false)
        val store = settings()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = AppSpeech(SpeechReader(listOf(engine)), store, scope, hasEngine = true)
        speech.speak("Article", "Some words to read.")
        assertEquals(SpeechNotice.Failed(TtsFailureAction.USE_SHERPA), speech.notice.first { it != null })
        engine.ready = true
        speech.useSherpa()
        engine.saying("Some words to read.")
        assertEquals(Tts.SHERPA_ENGINE, store.get(SpeechPrefs.engine))
        assertEquals(Tts.SHERPA_ENGINE, engine.choices.last().engine)
        assertEquals(listOf("Some words to read."), engine.spoken.value)
        scope.cancel()
    }

    @Test
    fun sherpaThatWillNotReadOffersToGetIt(): Unit = timed {
        val store = settings()
        store.set(SpeechPrefs.engine, Tts.SHERPA_ENGINE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = AppSpeech(SpeechReader(listOf(Engine(ready = false))), store, scope, hasEngine = true)
        speech.speak("Article", "Words.")
        assertEquals(SpeechNotice.Failed(TtsFailureAction.INSTALL_SHERPA), speech.notice.first { it != null })
        speech.dismiss(SpeechNotice.NothingToRead)
        assertEquals(SpeechNotice.Failed(TtsFailureAction.INSTALL_SHERPA), speech.notice.value)
        speech.dismiss(speech.notice.value)
        assertNull(speech.notice.value)
        scope.cancel()
    }

    @Test
    fun whereOnlyDownloadedVoicesReadTheWayOutIsTheVoiceSettings(): Unit = timed {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val speech = AppSpeech(SpeechReader(listOf(Engine(ready = false))), settings(), scope, hasEngine = true, voicesOnly = true)
        val asked = async(start = CoroutineStart.UNDISPATCHED) { speech.voiceSettingsAsked.first() }
        speech.speak("Article", "Some words to read.")
        assertEquals(SpeechNotice.NeedsVoice, speech.notice.first { it != null })
        speech.openVoiceSettings(speech.notice.value)
        asked.await()
        assertNull(speech.notice.value)
        scope.cancel()
    }

    @Test
    fun theDesktopSaysItHasNoEngineAndEmptyTextSaysThereIsNothingToRead(): Unit = timed {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val none = AppSpeech(SpeechReader(emptyList()), settings(), scope, hasEngine = false)
        none.speak("Post", "Words.")
        assertEquals(SpeechNotice.NoEngine, none.notice.value)
        val engine = Engine()
        val speech = AppSpeech(SpeechReader(listOf(engine)), settings(), scope, hasEngine = true)
        speech.speak("Post", "   ")
        assertEquals(SpeechNotice.NothingToRead, speech.notice.value)
        assertTrue(engine.spoken.value.isEmpty())
        scope.cancel()
    }
}
