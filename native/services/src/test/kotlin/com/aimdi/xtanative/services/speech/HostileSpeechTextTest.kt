package com.aimdi.xtanative.services.speech

import com.aimdi.xtanative.core.mutants.Survival
import com.aimdi.xtanative.services.HostileText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Text that breaks text readers, read aloud: emoji and the joiners that
 * build them, right-to-left marks, halves of characters on their own, words
 * and runs of space far longer than any sentence. The language is guessed,
 * the text cut into utterances and a held reading taken up again without a
 * throw and in time; every word reaches the voice, in order; no utterance
 * is longer than the voice takes; and no character is cut in half where it
 * could be kept whole.
 */
class HostileSpeechTextTest {
    /** What a voice says of [text]: everything but its space. */
    private fun said(text: String) = text.filterNot { it.isWhitespace() }

    private val limits = listOf(3500 to 3500, 300 to 100, 7 to 3, 2 to 1, 1 to 1)

    /** Cuts [text] as a voice taking [max] characters ([first] to begin with) is handed it, and checks the cut. */
    private fun cut(text: String, max: Int, first: Int): List<String> {
        val chunks = chunkForSpeech(text, max, first)
        assertTrue(chunks.all { it.isNotEmpty() && it.length <= max }, "every utterance is of 1 to $max characters")
        assertEquals(said(text), said(chunks.joinToString("")), "every word reaches the voice, in order")
        if (max >= 2) {
            assertTrue(chunks.zipWithNext().none { (a, b) -> a.last().isHighSurrogate() && b.first().isLowSurrogate() }, "no character is cut in half")
        }
        return chunks
    }

    @Test
    fun textThatBreaksTextReadersIsReadAloudWhole() {
        val survival = Survival("hostile text read aloud", millis = 20_000)
        HostileText.all.forEach { (name, text) ->
            survival.case("$name: its language") {
                detectTextLanguage(text)
                detectTextLanguage(text, sample = 1)
            }
            limits.forEach { (max, first) ->
                survival.case("$name in utterances of $max, $first first") {
                    cut(text, max, first).take(50).forEach { chunk ->
                        listOf(Int.MIN_VALUE, -1, 0, 1, chunk.length / 2, chunk.length, Int.MAX_VALUE).forEach { at ->
                            assertTrue(chunk.endsWith(restOfChunk(chunk, at)), "a held reading goes on with the rest of its utterance")
                        }
                    }
                }
            }
            survival.case("$name: reading from a paragraph") {
                listOf(text, text.take(60), text.takeLast(60), "", "\n\nx", text + text).forEach { needle ->
                    textFromHere(text, needle)
                    textFromHere(needle, text)
                }
            }
            survival.case("$name: as a voice's language") {
                Tts.languageTag(text)
                Tts.languageCandidates(text, text, text)
                Tts.languageCandidates(text.take(2), text, null)
                Tts.voiceSuits(text, text)
                Tts.languageListed(listOf(text, "en-US"), text)
                Tts.isSherpa(text)
                Tts.boundEngine(text, listOf(text), text)
                Tts.mergeEngines(listOf(text, ""), text)
                runBlocking { Tts.pickLanguage(Tts.languageCandidates(text), listOf(text)) { false } }
                TtsChoice.of(text, text, text, Double.NaN).hasVoice
                Tts.sherpaSpeed(Double.NaN)
                OfflineVoices.pick(OfflineVoices.CATALOG, text)
            }
        }
        survival.check()
    }
}
