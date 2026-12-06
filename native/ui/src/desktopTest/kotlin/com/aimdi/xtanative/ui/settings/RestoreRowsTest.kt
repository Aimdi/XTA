package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.store.backup.AccountRow
import com.aimdi.xtanative.store.backup.GroupRow
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class RestoreRowsTest {
    @Test
    fun anAccountRowIsRestoredWithItsHeadersInEitherForm() {
        val asText = BackupRestore.accountOf(AccountRow("1", JsonPrimitive("""{"cookie":"ct0=a","x-csrf-token":"a"}"""), "reader"))!!
        assertEquals(mapOf("cookie" to "ct0=a", "x-csrf-token" to "a"), asText.headers)
        assertEquals("reader", asText.screenName)
        val asObject = BackupRestore.accountOf(AccountRow("2", buildJsonObject { put("authorization", "Bearer b") }))!!
        assertEquals(mapOf("authorization" to "Bearer b"), asObject.headers, "a bearer sign-in without a cookie is kept")
        assertNull(asObject.cookie)
    }

    @Test
    fun anAccountRowThatCouldSignNothingInIsLeftOut() {
        assertNull(BackupRestore.accountOf(AccountRow("1", JsonPrimitive("{}"))), "no header at all")
        assertNull(BackupRestore.accountOf(AccountRow("1", JsonPrimitive("""{"n":1}"""))), "no header of text")
        assertNull(BackupRestore.accountOf(AccountRow("", JsonPrimitive("""{"cookie":"ct0=a"}"""))), "no id")
    }

    @Test
    fun onlyAGroupThatDoesNotKnowWhenItWasMadeTakesTheKeptLook() {
        val made = "2026-01-02T03:04:05.000Z"
        val rows = listOf(
            GroupRow("old", "Old", icon = """{"pack":"custom","key":"star"}""", color = 0xFF00FF00, createdAt = made, markStyle = 2),
            GroupRow("known", "Known", color = 0xFFFF0000, createdAt = made),
        )
        val session = Session(
            groups = listOf(
                FollowGroup("old", "Old", emptyList()),
                FollowGroup("known", "Known", emptyList(), color = 0xFF0000FF, createdAt = 5),
                FollowGroup("other", "No row", emptyList()),
            ),
        )
        val restored = BackupRestore.withKeptLooks(session, rows).groups.associateBy { it.id }
        assertEquals(0xFF00FF00, restored.getValue("old").color)
        assertEquals("""{"pack":"custom","key":"star"}""", restored.getValue("old").icon)
        assertEquals(2, restored.getValue("old").markStyle)
        assertEquals(Instant.parse(made).toEpochMilli(), restored.getValue("old").createdAt)
        assertEquals(session.groups[1], restored.getValue("known"), "a group that knows when it was made keeps its own look")
        assertEquals(session.groups[2], restored.getValue("other"))
        val settled = BackupRestore.withKeptLooks(session, emptyList())
        assertEquals(session, settled, "no rows, no change")
    }

    @Test
    fun forYouKeepsAtLeastOneAccountOn() {
        val ids = listOf("a", "b", "c")
        assertTrue(ForYouAccounts.canTurnOff("a", ids, hidden = emptyList()))
        assertTrue(ForYouAccounts.canTurnOff("a", ids, hidden = listOf("b")), "c is still on")
        assertFalse(ForYouAccounts.canTurnOff("a", ids, hidden = listOf("b", "c")), "the last one on")
        assertFalse(ForYouAccounts.canTurnOff("a", listOf("a"), hidden = emptyList()), "the only account")
        assertTrue(ForYouAccounts.canTurnOff("gone", ids, hidden = listOf("a", "b")), "an account no longer signed in never holds the rest")
    }

    @Test
    fun aGroupWithoutLooksToRestoreIsTheSameSession() {
        val session = Session(groups = listOf(FollowGroup("g", "G", emptyList(), createdAt = 9)))
        assertSame(session.groups.single(), BackupRestore.withKeptLooks(session, listOf(GroupRow("g", "G", createdAt = "2026-01-02T03:04:05.000Z"))).groups.single())
    }
}
