package com.aimdi.xtanative.networks.stocks

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** How a wait for the prices' source is told to the reader ([TickerQuoteCache.parked]). */
object StocksWait {
    /** [until] as a time of day in [locale]'s short form, in [zone]. */
    fun time(until: Instant, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(until.atZone(zone))
}
