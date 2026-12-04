package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.session.DeckColumnOptions
import com.aimdi.xtanative.core.session.Session
import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A saved named Deck workspace: its ordered column ids and per-column display options. */
data class DeckPreset(
    val id: String,
    val name: String,
    val columns: List<String>,
    val options: Map<String, DeckColumnOptions> = emptyMap(),
)

/** Persistence and matching rules for saved Deck workspaces ([com.aimdi.xtanative.store.settings.HomePrefs.deckPresets]). */
object DeckPresets {
    /** Supported auto-refresh intervals for the Deck, in minutes (0 = off). */
    val AUTO_REFRESH_MINUTES = listOf(0, 5, 15, 30)

    /** Parses stored JSON into valid saved layouts, ignoring malformed entries. */
    fun decode(raw: String): List<DeckPreset> {
        if (raw.isBlank()) return emptyList()
        val parsed = runCatching { J.parse(raw) }.getOrNull() ?: return emptyList()
        return parsed.list.mapNotNull { row ->
            val id = row["id"].string?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val name = row["name"].string?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val columns = row["columns"].list.mapNotNull { it.string?.takeIf { s -> s.isNotBlank() } }.distinct()
            if (columns.isEmpty()) return@mapNotNull null
            val optionsObj = row["options"]
            val options = optionsObj.keys.mapNotNull { key ->
                if (key !in columns) null else DeckColumnOptions.of(optionsObj[key])?.let { key to it }
            }.toMap()
            DeckPreset(id, name, columns, options)
        }
    }

    /** Encodes [presets] to compact JSON for [com.aimdi.xtanative.store.settings.HomePrefs.deckPresets]. */
    fun encode(presets: List<DeckPreset>): String {
        if (presets.isEmpty()) return ""
        return buildJsonArray {
            presets.forEach { preset ->
                add(
                    buildJsonObject {
                        put("id", preset.id)
                        put("name", preset.name)
                        put("columns", JsonArray(preset.columns.map(::JsonPrimitive)))
                        val keptOptions = preset.options.filterKeys { it in preset.columns }.filterValues { !it.isDefault }
                        if (keptOptions.isNotEmpty()) {
                            put("options", JsonObject(keptOptions.mapValues { DeckColumnOptions.json(it.value) }))
                        }
                    },
                )
            }
        }.toString()
    }

    /**
     * Saves the current Deck columns and options under [name]: if a preset
     * with the same name (case-insensitive) exists, updates it in place;
     * otherwise appends a new preset. Blank names or empty columns leave
     * [presets] unchanged.
     */
    fun save(
        presets: List<DeckPreset>,
        name: String,
        columns: List<String>,
        options: Map<String, DeckColumnOptions>,
        newId: () -> String = { UUID.randomUUID().toString() },
    ): List<DeckPreset> {
        val cleanName = name.trim()
        val cleanColumns = columns.filter { it.isNotBlank() }.distinct()
        if (cleanName.isEmpty() || cleanColumns.isEmpty()) return presets
        val cleanOptions = options.filterKeys { it in cleanColumns }.filterValues { !it.isDefault }
        val existing = presets.indexOfFirst { it.name.equals(cleanName, ignoreCase = true) }
        return if (existing >= 0) {
            presets.mapIndexed { idx, preset ->
                if (idx == existing) preset.copy(name = cleanName, columns = cleanColumns, options = cleanOptions) else preset
            }
        } else {
            presets + DeckPreset(newId(), cleanName, cleanColumns, cleanOptions)
        }
    }

    /** Updates the preset with [id] to hold [columns] and [options]. */
    fun update(presets: List<DeckPreset>, id: String, columns: List<String>, options: Map<String, DeckColumnOptions>): List<DeckPreset> {
        val cleanColumns = columns.filter { it.isNotBlank() }.distinct()
        if (cleanColumns.isEmpty()) return presets
        val cleanOptions = options.filterKeys { it in cleanColumns }.filterValues { !it.isDefault }
        return presets.map { if (it.id == id) it.copy(columns = cleanColumns, options = cleanOptions) else it }
    }

    /** Removes the preset with [id]. */
    fun remove(presets: List<DeckPreset>, id: String): List<DeckPreset> = presets.filterNot { it.id == id }

    /**
     * The saved preset matching [columns] and [options] right now, or null if
     * modified/unsaved. [gone] are the deck's ids no column answers to any
     * more (a deleted group): a preset that names one still matches without it.
     */
    fun matching(presets: List<DeckPreset>, columns: List<String>, options: Map<String, DeckColumnOptions>, gone: Set<String> = emptySet()): DeckPreset? {
        val normalizedOptions = options.filterKeys { it in columns }.filterValues { !it.isDefault }
        return presets.firstOrNull { preset ->
            val shown = preset.columns.filterNot { it in gone }
            shown == columns && preset.options.filterKeys { it in shown }.filterValues { !it.isDefault } == normalizedOptions
        }
    }

    /** Applies [preset] onto [session], replacing its Deck columns and options. */
    fun apply(session: Session, preset: DeckPreset): Session =
        session.copy(
            deck = preset.columns,
            deckOptions = preset.options.filterKeys { it in preset.columns }.filterValues { !it.isDefault },
        )
}
