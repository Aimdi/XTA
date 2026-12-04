package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.session.DeckColumn

/** What the wall can show, and which of it, decided apart from its screen. */
internal object WallSources {
    /**
     * The wall's sources, in the order its list shows them: Following, every
     * group, each plugin with a feed ([feeds], by id: the accounts followed
     * in it), the searches followed, the antennas and Saved's folders.
     */
    fun of(names: ColumnNames, feeds: Set<String> = emptySet()): List<DeckColumn> =
        listOf(DeckColumn.Following) +
            names.groups.map { DeckColumn.Group(it.id) } +
            feeds.sorted().map(DeckColumn::Network) +
            names.searches.map(DeckColumn::Search) +
            names.antennas.keys.map(DeckColumn::Antenna) +
            names.folders.keys.map(DeckColumn::SavedFolder)

    /** The source shown: the one last chosen ([stored], its id) while it is still offered, else the first. */
    fun chosen(stored: String, sources: List<DeckColumn>): DeckColumn =
        sources.firstOrNull { it.id == stored } ?: sources.firstOrNull() ?: DeckColumn.Following
}
