package com.aimdi.xtanative.ui.chrome

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateOffersTest {
    private fun release(tag: String, prerelease: Boolean) =
        NativeRelease(tag, NativeUpdates.versionOf(tag)!!, "https://example.com/$tag", emptyMap(), prerelease)

    @Test
    fun aVersionNameIsItsNumbersWithOrWithoutAV() {
        assertEquals(listOf(0, 1, 45), NativeUpdates.numbersOf("0.1.45"))
        assertEquals(listOf(1, 0, 0), NativeUpdates.numbersOf(" v1.0.0 "))
        assertEquals(listOf(7), NativeUpdates.numbersOf("7"))
        assertNull(NativeUpdates.numbersOf("0.1.45-dev"), "a suffix makes it no version")
        assertNull(NativeUpdates.numbersOf("1..2"))
        assertNull(NativeUpdates.numbersOf(""))
        assertNull(NativeUpdates.numbersOf("native-0.1.45"), "a tag, not a version name")
    }

    @Test
    fun aReleaseIsOfferedOnlyReleasesAndEverythingElseEverything() {
        val all = listOf(release("native-0.2.1", prerelease = true), release("v1.0.0", prerelease = false), release("native-0.2.2", prerelease = true))
        assertEquals(listOf("v1.0.0"), NativeUpdates.offerable(all, "v0.9.0").map { it.tag })
        assertEquals(listOf("v1.0.0"), NativeUpdates.offerable(all, " v0.9.0 ").map { it.tag }, "the installed tag as written")
        assertEquals(all, NativeUpdates.offerable(all, "native-0.2.0"), "a prerelease is offered either")
        assertEquals(all, NativeUpdates.offerable(all, ""), "a local build has no tag")
        assertEquals(emptyList(), NativeUpdates.offerable(emptyList(), "v1.0.0"))
    }
}
