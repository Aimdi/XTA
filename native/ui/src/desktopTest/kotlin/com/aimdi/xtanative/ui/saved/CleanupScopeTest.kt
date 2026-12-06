package com.aimdi.xtanative.ui.saved

import com.aimdi.xtanative.store.saved.SavedPost
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CleanupScopeTest {
    @Test
    fun onlyAnXPostIsAskedAfterWhenLookingForDeletedOnes() {
        assertTrue(SavedCleanup.isXPost(savedX("1234567890")))
        assertTrue(SavedCleanup.isXPost(SavedPost("1234567890", "u", null)), "one too large to keep is still X's, by its id")
        assertFalse(SavedCleanup.isXPost(savedReddit("abc")), "another network's")
        assertFalse(SavedCleanup.isXPost(SavedPost("mastodon:https://m.example/@a/1", "a", xTweet("1"))), "a prefixed id is never X's")
        assertFalse(SavedCleanup.isXPost(SavedPost("42", "u", json("""{"xtaPlugin":"link","url":"https://example.com/42"}"""))), "a number of another network's")
    }
}
