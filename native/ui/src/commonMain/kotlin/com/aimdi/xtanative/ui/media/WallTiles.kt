package com.aimdi.xtanative.ui.media

/**
 * A wall's tile: a post's first picture or video ([item]), where it stands
 * among every tile of the feed ([index], which the viewer opens at), and
 * how many the post has ([count]).
 */
data class WallTile(val item: MediaGridItem, val index: Int, val count: Int)

/** A wall's tiles, decided apart from the grid that draws them. */
object WallTiles {
    /**
     * One tile a post, in the feed's order: a post with four pictures stands
     * once, by its first, and says it has four. The viewer still pages over
     * every one of [items].
     */
    fun of(items: List<MediaGridItem>): List<WallTile> {
        val counts = items.groupingBy { it.post.id }.eachCount()
        val seen = HashSet<String>()
        return items.mapIndexedNotNull { index, item ->
            if (seen.add(item.post.id)) WallTile(item, index, counts.getValue(item.post.id)) else null
        }
    }
}
