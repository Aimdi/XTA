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

/** How the wall lays itself out in the window it has. */
internal object WallLayout {
    /** Under this width, in dp, the sources' column would leave the wall too little: they become a row of chips over it. */
    const val NARROW_UNDER = 600f

    fun narrow(widthDp: Float): Boolean = widthDp < NARROW_UNDER
}
