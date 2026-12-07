package com.aimdi.xtanative.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.aimdi.xtanative.ui.theme.LocalLanguage
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/** The JVM's default, which the reader's language sets; read again when that changes. */
@Composable
internal actual fun currentLocale(): Locale {
    LocalLanguage.current
    return Locale.getDefault()
}

/**
 * Java 17, which the app ships with, has no date skeletons: the locale's own
 * medium date stands in, without its year where the skeleton has none, and
 * the whole month name beside the year for "yMMMM".
 */
internal actual fun datePattern(locale: Locale, skeleton: String): String {
    val medium = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale)
    return when (skeleton) {
        "yMMMM" -> "MMMM y"
        "MMMd" -> withoutYear(medium)
        else -> medium
    }
}

private val yearAtStart = Regex("^y+[^A-Za-z']*")

/** The year at the end with what joins it on: spaces, commas, a slash or dash, and the marks that keep a right-to-left date's order (U+200E, U+200F, U+061C). */
private val yearAtEnd = Regex("(?:[\\s,]*'[^']*')?[\\s,/\\-\u200E\u200F\u061C]*y+[^A-Za-z']*$")

/**
 * "MMM d, y" to "MMM d", "dd.MM.y" to "dd.MM.", "y/MM/dd" to "MM/dd", "d 'de' MMM 'de' y" to "d 'de' MMM",
 * Arabic's "dd‏/MM‏/y" to "dd‏/MM".
 */
internal fun withoutYear(pattern: String): String =
    pattern.replace(yearAtStart, "").replace(yearAtEnd, "").ifBlank { pattern }

/** The locale's short time: "3:04 PM", "15:04"; one format per locale, not one per post's time drawn, and [then] written once. */
@Composable
internal actual fun timeOfDayText(then: Instant, locale: Locale): String {
    val format = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
    val zone = ZoneId.systemDefault()
    return remember(format, then, zone) { format.format(then.atZone(zone)) }
}

/** Java's compact number format (CLDR's short style), one per number of decimals; NumberFormat is used on one thread at a time, the UI's. */
internal actual fun compactCounts(locale: Locale): ((Long, Int) -> String)? {
    val formats = (0..1).map { decimals ->
        NumberFormat.getCompactNumberInstance(locale, NumberFormat.Style.SHORT).apply {
            roundingMode = RoundingMode.DOWN
            maximumFractionDigits = decimals
            isGroupingUsed = true
        }
    }
    return { n, decimals -> formats[decimals.coerceIn(0, 1)].format(n) }
}
