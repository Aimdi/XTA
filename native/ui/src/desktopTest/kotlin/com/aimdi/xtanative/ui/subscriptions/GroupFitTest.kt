package com.aimdi.xtanative.ui.subscriptions

import com.aimdi.xtanative.services.ai.GroupingAccount
import com.aimdi.xtanative.services.ai.GroupingGroup
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupFitTest {
    @Test
    fun anAccountFitsAGroupByTheWordsItShares() {
        val chess = GroupingGroup("g", "Chess clubs", listOf(GroupingAccount("1", "lichess_org", "Lichess Openings")))
        assertEquals(2, UngroupedPlans.fitScore(GroupingAccount("2", "chess_news", "Chess Openings Daily"), chess), "chess, openings")
        assertEquals(1, UngroupedPlans.fitScore(GroupingAccount("3", "CLUBS_hq", "Clubs"), chess), "a word met twice is one word")
        assertEquals(0, UngroupedPlans.fitScore(GroupingAccount("4", "go_game", "Go"), chess), "words under three letters do not count")
        assertEquals(0, UngroupedPlans.fitScore(GroupingAccount("5", "шахматы", "Шахматы"), chess), "only Latin letters and digits make words")
    }

    @Test
    fun anAccountsWordsAreThoseOfItsHandleAndName() {
        assertEquals(setOf("chess", "news", "daily"), UngroupedPlans.accountTokens(GroupingAccount("1", "chess_news", "Chess-News DAILY")))
        assertEquals(setOf("f1fan", "2026"), UngroupedPlans.accountTokens(GroupingAccount("2", "F1fan", "2026 by")))
    }

    @Test
    fun aStoredMarkStyleOutsideXtasFourIsAutomatic() {
        assertEquals(GroupMarkStyle.AUTO, GroupMarkStyle.coerce(null))
        assertEquals(GroupMarkStyle.AUTO, GroupMarkStyle.coerce(-1))
        assertEquals(GroupMarkStyle.AUTO, GroupMarkStyle.coerce(4))
        assertEquals(GroupMarkStyle.SYMBOL, GroupMarkStyle.coerce(2))
        assertEquals(GroupMarkStyle.GENERATED, GroupMarkStyle.coerce(3))
    }
}
