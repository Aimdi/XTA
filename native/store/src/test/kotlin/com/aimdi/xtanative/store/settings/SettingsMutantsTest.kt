package com.aimdi.xtanative.store.settings

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.store.Mutated
import com.aimdi.xtanative.store.search.RecentSearchHistory
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * The settings file, which a crash, a newer build or a hand may have left
 * in any shape, and a backup's settings section: every mutant reads as
 * settings (the unreadable file kept aside), and every preference, Home's
 * strip, the export and the launch steps read them without a crash.
 */
class SettingsMutantsTest {
    /** XTA's own preferences, as its backup carries them. */
    private val xta = resource("/settings/xta_seeds.json")

    /** What this app writes once the reader has set things XTA's seeds leave out. */
    private val written: String = SettingsStore.encode(
        SettingsMigrations.apply(Settings().restoring((J.parse(xta).raw as JsonObject)))
            .with(HomePrefs.topBarPins["g"], listOf("bluesky", "rss"))
            .with(PostsPrefs.catchUp["g"], true)
            .with(SearchPrefs.recent, RecentSearchHistory().remember("x", "dart").remember("reddit", "kotlin").encode())
            .with(ReadingPrefs.translation, """{"provider":"deepl","target":"en"}"""),
    )

    @Test
    fun everyMutantOfTheSettingsFileReadsAsSettings() = Mutated.assertNoCrashes(
        Mutated.run("settings.json", written, read = ::decoded),
        Mutated.run("xta in settings.json", """{"v":1,"preferences":$xta}""", read = ::decoded),
    )

    @Test
    fun everyMutantOfTheSettingsFileLoadsFromTheDisk() = Mutated.assertNoCrashes(
        Mutated.run("settings.json", written, cap = Mutated.ON_DISK) { text ->
            Mutated.inFreshDir { dir ->
                Mutated.place(dir, SettingsStore.FILE, text)
                runBlocking { readEverySetting(SettingsStore(dir).load()) }
            }
        },
    )

    @Test
    fun everyMutantOfABackupsSettingsRestores() = Mutated.assertNoCrashes(
        Mutated.run("xta_seeds", xta) { text -> (J.parse(text).raw as? JsonObject)?.let { readEverySetting(Settings().restoring(it)) } },
        Mutated.run("xta_seeds on disk", xta, cap = Mutated.ON_DISK) { text ->
            val section = J.parse(text).raw as? JsonObject ?: return@run
            Mutated.inFreshDir { dir -> runBlocking { readEverySetting(SettingsStore(dir).restore(section)) } }
        },
    )

    @Test
    fun everyMutantOfTheRecentSearchesReadsAsAHistory() = Mutated.assertNoCrashes(
        Mutated.run("recent searches", """{"x":["dart","kotlin"],"reddit":["compose"],"mastodon":[]}""") { text ->
            RecentSearchHistory.parse(text).let { it.remember("x", "again").remove("reddit", "compose").clear("mastodon").encode() }
        },
    )

    private fun decoded(text: String) {
        SettingsStore.decode(text)?.let { readEverySetting(SettingsMigrations.apply(it)) }
    }

    private fun resource(path: String): String = checkNotNull(javaClass.getResource(path)) { path }.readText().trim()
}
