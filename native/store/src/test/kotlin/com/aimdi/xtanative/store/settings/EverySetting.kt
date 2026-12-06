package com.aimdi.xtanative.store.settings

import com.aimdi.xtanative.store.history.HistoryPrefs
import com.aimdi.xtanative.store.search.RecentSearchHistory

/** Every way the app reads [settings]: each preference it declares, a family's, and what a backup or Home makes of them. */
fun readEverySetting(settings: Settings) {
    val sections = XtaPrefs.sections + listOf(UpdatePrefs, DeckPrefs, WallPrefs, DesktopPrefs, DesignPrefs, HistoryPrefs)
    sections.flatMap { it.prefs }.forEach { it.read(settings.values[it.key]) }
    XtaPrefs.families.forEach { family -> settings.values.keys.mapNotNull(family::idOf).forEach { id -> family[id].let { it.read(settings.values[it.key]) } } }
    settings.preferences()
    settings.exported()
    settings.exported(includeSettings = false)
    DesignPrefs.hasCustomizations(settings)
    RecentSearchHistory.parse(settings[SearchPrefs.recent])
    SettingsMigrations.apply(FeedStripMigration.of(settings))
}
