package com.aimdi.xtanative.services.speech

/**
 * The language a piece of prose is written in, as a short code (`de`, `en`,
 * …), or null when it cannot tell (text_language.dart). Counting the
 * commonest little words is crude, but it is all reading aloud needs: the
 * text's language decides which voice reads it, and a German voice reading
 * English is what made articles sound broken for readers whose app
 * language differs from what they read.
 */
fun detectTextLanguage(text: String, sample: Int = 4000): String? {
    val words = wordPattern.findAll(if (text.length > sample) text.substring(0, sample) else text).map { it.value.lowercase() }.toList()
    if (words.size < 8) return null
    val ranked = stopWords.map { (language, common) -> language to words.count { it in common } }.sortedByDescending { it.second }
    val (best, score) = ranked[0]
    val enough = score >= 3 && score >= words.size * 0.08
    return if (enough && score > ranked[1].second * 1.2) best else null
}

private val wordPattern = Regex("[\\p{L}']+")

/** The twenty or so commonest short words of each language reading aloud is likely to meet. */
private val stopWords: Map<String, Set<String>> = mapOf(
    "en" to "the and of to is that it was for with this are but have not they you be on which",
    "de" to "der die das und ist nicht mit ein eine zu sich auf auch den dem von für sie wir ich",
    "fr" to "le la les et est des une du que pas pour dans qui sur avec nous vous il ce au",
    "es" to "el los las y es que una del por para con no se su como pero más lo al está",
    "it" to "il gli e è che una della per non sono con del di questo anche come ma nel alla più",
    "nl" to "de het een en van is niet dat op zijn met voor ook maar wij ik je dit aan er",
    "pt" to "o os as e é que uma do da não para com em por mais como mas se ao são",
).mapValues { (_, words) -> words.split(' ').toSet() }

/**
 * Text cut into utterances an engine will actually finish (speech_store.dart):
 * the platform silently drops the end of a very long one. Cuts fall between
 * sentences, so a break never lands mid-word; a single sentence longer than
 * [maxChars] is cut where it has to be. The first utterance is kept to
 * [firstMaxChars] where sentences allow: a voice that synthesises before it
 * plays starts speaking sooner on a short one. Paragraphs stay apart within
 * an utterance, so a title is not run into the line after it.
 */
fun chunkForSpeech(text: String, maxChars: Int = 3500, firstMaxChars: Int = maxChars): List<String> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.length <= minOf(maxChars, firstMaxChars)) return listOf(trimmed)
    val chunks = ArrayList<String>()
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) chunks.add(buffer.toString())
        buffer.clear()
    }
    for (paragraph in trimmed.split(paragraphBreak)) {
        var opening = true
        for (sentence in paragraph.split(sentenceBreak)) {
            if (sentence.isEmpty()) continue
            if (sentence.length > maxChars) {
                flush()
                chunks.addAll(cutWhole(sentence, maxChars))
                opening = false
                continue
            }
            val limit = if (chunks.isEmpty()) minOf(maxChars, firstMaxChars) else maxChars
            val joint = if (opening) PARAGRAPH else " "
            if (buffer.length + sentence.length + joint.length > limit) flush()
            if (buffer.isNotEmpty()) buffer.append(joint)
            buffer.append(sentence)
            opening = false
        }
    }
    flush()
    return chunks
}

private const val PARAGRAPH = "\n\n"

/**
 * [text] in pieces of at most [max] UTF-16 units, none ending between the
 * two halves of a character outside the Basic Multilingual Plane (an emoji):
 * a half on its own is no character, and a voice reads it as a question
 * mark, if at all.
 */
private fun cutWhole(text: String, max: Int): List<String> {
    val pieces = ArrayList<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + max, text.length)
        if (end < text.length && end - start > 1 && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
        pieces.add(text.substring(start, end))
        start = end
    }
    return pieces
}

/**
 * A blank line, however it is spaced: a whole run of space with two line
 * breaks in it. It is looked for only where such a run starts, so a run
 * with fewer breaks is passed over in one step, not once from each of its
 * characters, which took seconds on a page padded with thousands of spaces.
 */
private val paragraphBreak = Regex("(?<![\\s\\p{Z}])[\\s\\p{Z}]*\\n[\\s\\p{Z}]*\\n[\\s\\p{Z}]*")

/** After a sentence's end, any run of space, the ideographic space included. */
private val sentenceBreak = Regex("(?<=[.!?。！？])[\\s\\p{Z}]+")

/** Where a new sentence or paragraph starts, after its break. */
private val anyBreak = Regex(paragraphBreak.pattern + "|" + sentenceBreak.pattern)

/**
 * What is left of [chunk] for a reading held after about [saidChars]
 * characters of it: from the start of the sentence that character is in, so
 * the reading goes on with a whole sentence.
 */
fun restOfChunk(chunk: String, saidChars: Int): String {
    val at = saidChars.coerceIn(0, (chunk.length - 1).coerceAtLeast(0))
    val start = anyBreak.findAll(chunk).map { it.range.last + 1 }.takeWhile { it <= at }.lastOrNull() ?: 0
    return chunk.substring(start)
}

/**
 * The rest of [full] from [needle], a paragraph the reader held to start
 * reading there. When the paragraph is not found, its first line, then its
 * first 48 characters, are looked for; failing that the needle itself is
 * what to read, since the page sent the rest from that paragraph.
 */
fun textFromHere(full: String, needle: String): String {
    val clip = needle.trim()
    val hay = full.trim()
    if (clip.isEmpty()) return hay
    if (hay.isEmpty()) return clip
    var at = hay.indexOf(clip)
    if (at < 0) {
        val line = clip.split(Regex("\n+")).first().trim()
        if (line.length >= 12) at = hay.indexOf(line)
    }
    if (at < 0) at = hay.indexOf(clip.take(48))
    return when {
        at == 0 -> hay
        at < 0 -> clip
        else -> hay.substring(at)
    }
}
