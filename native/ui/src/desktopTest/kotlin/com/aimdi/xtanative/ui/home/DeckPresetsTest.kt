package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.session.DeckColumnOptions
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.settings.DeckPrefs
import com.aimdi.xtanative.store.settings.SettingsStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking

class DeckPresetsTest {
    @Test
    fun roundTripsPresetsAndStripsDefaultOrOrphanedOptions() {
        val opts = mapOf(
            "following" to DeckColumnOptions(hideReposts = true, unreadCount = true),
            "group-1" to DeckColumnOptions(),
            "orphan" to DeckColumnOptions(mediaOnly = true),
        )
        val saved = DeckPresets.save(emptyList(), "  Morning News  ", listOf("following", "group-1", "following"), opts) { "p1" }
        assertEquals(1, saved.size)
        val encoded = DeckPresets.encode(saved)
        val decoded = DeckPresets.decode(encoded)
        assertEquals(
            listOf(
                DeckPreset(
                    id = "p1",
                    name = "Morning News",
                    columns = listOf("following", "group-1"),
                    options = mapOf("following" to DeckColumnOptions(hideReposts = true, unreadCount = true)),
                ),
            ),
            decoded,
        )
        assertEquals(emptyList(), DeckPresets.decode("not json"))
    }

    @Test
    fun aLayoutNamingAGroupSinceDeletedIsStillTheOneShown() {
        val saved = DeckPresets.save(emptyList(), "Work", listOf("following", "group:gone"), mapOf("group:gone" to DeckColumnOptions(mediaOnly = true))) { "id-1" }
        assertNull(DeckPresets.matching(saved, listOf("following"), emptyMap()))
        assertEquals(saved.single(), DeckPresets.matching(saved, listOf("following"), emptyMap(), gone = setOf("group:gone")))
    }

    @Test
    fun savingSameNameUpdatesInPlaceAndMatchingDetectsActiveLayout() {
        val first = DeckPresets.save(emptyList(), "Tech", listOf("following"), emptyMap()) { "id-1" }
        val updated = DeckPresets.save(first, "tech", listOf("following", "for-you"), mapOf("for-you" to DeckColumnOptions(mediaOnly = true))) { "id-2" }
        assertEquals(1, updated.size)
        assertEquals("id-1", updated.single().id)
        assertEquals(listOf("following", "for-you"), updated.single().columns)

        assertEquals(
            updated.single(),
            DeckPresets.matching(updated, listOf("following", "for-you"), mapOf("for-you" to DeckColumnOptions(mediaOnly = true))),
        )
        assertNull(DeckPresets.matching(updated, listOf("following"), emptyMap()))
    }

    @Test
    fun applyUpdateAndRemoveManageWorkspacesCleanly() {
        val preset = DeckPreset(
            id = "p1",
            name = "Art",
            columns = listOf("group-art", "pixiv"),
            options = mapOf("group-art" to DeckColumnOptions(mediaOnly = true)),
        )
        val applied = DeckPresets.apply(Session(deck = listOf("following")), preset)
        assertEquals(listOf("group-art", "pixiv"), applied.deck)
        assertEquals(mapOf("group-art" to DeckColumnOptions(mediaOnly = true)), applied.deckOptions)

        val updated = DeckPresets.update(listOf(preset), "p1", listOf("pixiv"), emptyMap())
        assertEquals(listOf("pixiv"), updated.single().columns)
        assertEquals(emptyMap(), updated.single().options)

        assertEquals(emptyList(), DeckPresets.remove(updated, "p1"))
    }

    @Test
    fun concurrentPresetEditsDoNotLoseUpdates(): Unit = runBlocking {
        val dir = Files.createTempDirectory("deck-presets").toFile()
        try {
            val store = SettingsStore(StoreDir(dir))
            val initial = listOf(
                DeckPreset("p1", "Morning", listOf("following")),
                DeckPreset("p2", "News", listOf("for-you")),
                DeckPreset("p3", "Art", listOf("group-art")),
            )
            store.set(DeckPrefs.presets, DeckPresets.encode(initial))

            listOf(
                async { removeDeckPreset(store, "p1") },
                async { removeDeckPreset(store, "p2") },
                async { updateDeckPreset(store, "p3", listOf("group-art", "pixiv"), emptyMap()) },
                async { saveDeckPreset(store, "Evening", listOf("following", "for-you"), emptyMap()) },
            ).awaitAll()

            val remaining = DeckPresets.decode(store.get(DeckPrefs.presets))
            assertEquals(listOf("Art", "Evening"), remaining.map { it.name })
            assertEquals(listOf("group-art", "pixiv"), remaining.first().columns)
            assertEquals(listOf("following", "for-you"), remaining.last().columns)
        } finally {
            dir.deleteRecursively()
        }
    }
}
