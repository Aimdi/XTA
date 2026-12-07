package com.aimdi.xtanative.ui.search

import com.aimdi.xtanative.core.x.search.XAdvancedSearch
import com.aimdi.xtanative.core.x.search.XAdvancedSearch.Filter
import com.aimdi.xtanative.core.x.search.XAdvancedSearch.Inclusion
import kotlin.test.Test
import kotlin.test.assertEquals

class FilterLabelsTest {
    @Test
    fun theLinksAndRepliesChipsSayWhatTheirChoiceDoes() {
        val search = XAdvancedSearch(links = Inclusion.EXCLUDE, replies = Inclusion.ONLY)
        assertEquals(FilterLabel.HIDE_LINKS, SearchFilters.labelOf(Filter.LINKS, search))
        assertEquals(FilterLabel.ONLY_REPLIES, SearchFilters.labelOf(Filter.REPLIES, search))
        val other = XAdvancedSearch(links = Inclusion.ONLY, replies = Inclusion.EXCLUDE)
        assertEquals(FilterLabel.ONLY_LINKS, SearchFilters.labelOf(Filter.LINKS, other))
        assertEquals(FilterLabel.HIDE_REPLIES, SearchFilters.labelOf(Filter.REPLIES, other))
        assertEquals(FilterLabel.INCLUDE_LINKS, SearchFilters.labelOf(Filter.LINKS, XAdvancedSearch()))
        assertEquals(FilterLabel.INCLUDE_REPLIES, SearchFilters.labelOf(Filter.REPLIES, XAdvancedSearch()))
    }

    @Test
    fun noTwoFiltersShareALabel() {
        Inclusion.entries.forEach { links ->
            Inclusion.entries.forEach { replies ->
                val search = XAdvancedSearch(links = links, replies = replies)
                val labels = Filter.entries.map { SearchFilters.labelOf(it, search) }
                assertEquals(labels.size, labels.toSet().size, "links $links, replies $replies")
            }
        }
        assertEquals(FilterLabel.MIN_REPOSTS, SearchFilters.labelOf(Filter.MIN_RETWEETS, XAdvancedSearch()), "X's retweets are the app's reposts")
        assertEquals(FilterLabel.HIDE_RETWEETS, SearchFilters.labelOf(Filter.EXCLUDE_RETWEETS, XAdvancedSearch()))
    }
}
