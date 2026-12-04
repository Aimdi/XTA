package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.session.DeckColumn

/** What the wall can show, and which of it, decided apart from its screen. */
internal object WallSources {
    /**
     * The wall's sources, in the order its list shows them: Following, every
     * group, the searches followed and the antennas. Each is a feed of X's
     * posts the wall can read page by page; a network's own timeline draws
     * itself and is not one.
     */
    fun of(names: ColumnNames): List<DeckColumn> =
        listOf(DeckColumn.Following) +
            names.groups.map { DeckColumn.Group(it.id) } +
            names.searches.map(DeckColumn::Search) +
            names.antennas.keys.map(DeckColumn::Antenna)

    /** The source shown: the one last chosen ([stored], its id) while it is still offered, else the first. */
    fun chosen(stored: String, sources: List<DeckColumn>): DeckColumn =
        sources.firstOrNull { it.id == stored } ?: sources.firstOrNull() ?: DeckColumn.Following
}
