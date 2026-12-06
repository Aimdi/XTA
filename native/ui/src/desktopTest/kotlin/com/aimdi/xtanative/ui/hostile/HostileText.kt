package com.aimdi.xtanative.ui.hostile

/**
 * Text that breaks readers of text, by name, as :services' tests keep it:
 * what a post, a page or the reader can type or paste into a field of :ui.
 * Emoji and the joiners
 * that build them, marks that turn the text right to left, halves of
 * characters on their own, words and runs of space or punctuation far longer
 * than any sentence, and control characters.
 */
object HostileText {
    private const val EMOJI = "😀"

    val all: List<Pair<String, String>> = listOf(
        "empty" to "",
        "a space" to " ",
        "NUL" to "\u0000",
        "emoji" to "Reading $EMOJI is good. 👍🏽 Yes! 🇩🇪🇫🇷",
        "a family emoji, joined" to "👨‍👩‍👧‍👦 ".repeat(500),
        "joiners alone" to "‍‌‍ a‍b c‌d. ‍",
        "right-to-left marks" to "‏‮evil‬ text. ‎שלום עולם. مرحبا بالعالم.",
        "a lone high surrogate" to "abc \ud83d def. ghi",
        "a lone low surrogate" to "abc \ude00 def.",
        "halves reversed" to "\ude00\ud83d",
        "a high surrogate last" to "the end \ud83d",
        "a very long word" to "a".repeat(200_000),
        "a very long emoji word" to EMOJI.repeat(100_000),
        "a letter then emoji across every cut" to "a" + EMOJI.repeat(50_000),
        "a long run of spaces" to "a" + " ".repeat(200_000) + "b",
        "a long run of spaces round one line break" to "a" + " ".repeat(100_000) + "\n" + " ".repeat(100_000) + "b",
        "a long run of no-break spaces" to "a" + " ".repeat(200_000) + "b",
        "ideographic spaces after a full stop" to "a。" + "　".repeat(200_000) + "b",
        "line and paragraph separators" to "a b c. ".repeat(20_000),
        "many paragraphs" to "p.\n\n".repeat(50_000),
        "many line breaks" to "\n".repeat(200_000),
        "carriage returns" to "a\r\n\r\nb\r\rc\r".repeat(20_000),
        "many sentences" to "Go. ".repeat(50_000),
        "punctuation only" to "!?.。".repeat(50_000),
        "dots" to ".".repeat(200_000),
        "addresses run together" to "https://".repeat(20_000),
        "www run together" to "www.".repeat(50_000),
        "a long address" to "see https://example.com/" + "a".repeat(100_000) + " now",
        "combining marks" to "e" + "́".repeat(100_000),
        "mixed scripts" to "Der Hund. The dog. 犬。 Собака. 개.",
        "control characters" to (0..31).map { it.toChar() }.joinToString("").repeat(1_000),
        "replacement characters" to "�".repeat(1_000),
        "a byte-order mark" to "﻿text",
        "common words" to "the dog and the cat is not for you ".repeat(10_000),
        "apostrophes" to "'".repeat(100_000),
    )
}
