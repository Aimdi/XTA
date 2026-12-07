package com.aimdi.xtanative.ui.media

/**
 * A wall's tile: a post's first picture or video ([item]) and where each of
 * the post's pictures stands among every tile of the feed ([pages], which
 * the viewer opens at), so the card can page through them.
 */
data class WallTile(val item: MediaGridItem, val pages: List<Int>) {
    /** Where the first picture stands among the feed's. */
    val index: Int get() = pages.first()

    /** How many pictures and videos the post has. */
    val count: Int get() = pages.size
}

/** A wall's tiles, decided apart from the grid that draws them. */
object WallTiles {
    /**
     * One tile a post, in the feed's order: a post with four pictures stands
     * once, by its first, and says it has four. The viewer still pages over
     * every one of [items].
     */
    fun of(items: List<MediaGridItem>): List<WallTile> {
        val pages = HashMap<String, MutableList<Int>>()
        items.forEachIndexed { index, item -> pages.getOrPut(item.post.id) { ArrayList() } += index }
        val seen = HashSet<String>()
        return items.mapIndexedNotNull { index, item ->
            if (seen.add(item.post.id)) WallTile(item, pages.getValue(item.post.id)) else null
        }
    }
}
