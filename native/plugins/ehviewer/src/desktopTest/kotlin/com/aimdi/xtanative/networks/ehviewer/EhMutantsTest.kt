package com.aimdi.xtanative.networks.ehviewer

import com.aimdi.xtanative.networks.mutants.JsonMutants
import kotlin.test.Test

/**
 * The gallery API's JSON reshaped one field at a time ([JsonMutants]): a
 * field removed, null or of another type reads as what is left, or fails as
 * an [EhException], never a crash.
 */
class EhMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is EhException }

    @Test
    fun galleryMetadataReshapedNeverCrashes() {
        JsonMutants.assertReads(fixture("gdata.json"), typed) { EhParser.gdata(it) }
    }

    @Test
    fun tagSuggestionsReshapedNeverCrash() {
        JsonMutants.assertReads(fixture("tagsuggest.json"), typed) { EhParser.tagSuggestions(it) }
    }
}
