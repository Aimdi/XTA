package com.aimdi.xtanative.networks.stocks

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.store.backup.StockSubscriptionRow
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchlistRowsTest {
    private val now = Instant.parse("2026-11-04T12:30:00Z")
    private val pepe = CryptoAsset.of("ethereum", "0x6982508145454Ce325dDbE47a25d4ec3d2311933", "PEPE", "Pepe")!!

    @Test
    fun aTickerOrATokenIsWatchedOnceAsXtasTableKeepsIt() {
        val rows = WatchlistRows.added(WatchlistRows.added(emptyList(), " \$aapl ", now, ZoneOffset.UTC), pepe.encode(), now, ZoneOffset.UTC)

        assertEquals(listOf(StockSubscriptionRow("aapl", "AAPL", createdAt = "2026-11-04 12:30:00"), StockSubscriptionRow(pepe.id, pepe.encode(), createdAt = "2026-11-04 12:30:00")), rows)
        assertEquals(rows, WatchlistRows.added(rows, "AAPL", now), "a ticker already watched stays as it is")
        assertEquals(rows, WatchlistRows.added(rows, "not a ticker!", now), "what is no ticker changes nothing")
        assertEquals(listOf("AAPL", pepe.encode()), WatchlistRows.symbols(rows))
    }

    @Test
    fun theRowsAreXtasBackupRowsAndReadBack() {
        val rows = listOf(StockSubscriptionRow("aapl", "AAPL", createdAt = "2026-01-01 00:00:00"), StockSubscriptionRow("tsla", "TSLA", inFeed = false))
        val text = WatchlistRows.encode(rows)

        assertEquals(rows, WatchlistRows.decode(text))
        assertEquals(listOf("id", "symbol", "in_feed", "created_at"), J.parse(text)[0].keys.toList())
        assertEquals(1L, J.parse(text)[0]["in_feed"].long)
        assertEquals(listOf(StockSubscriptionRow("x", "X")), WatchlistRows.decode("""[{"id":"x","symbol":"X"},{"id":"no symbol"},"junk"]"""))
        assertEquals(emptyList(), WatchlistRows.decode("nope"))
    }

    @Test
    fun aTickerIsRemovedByItsSymbolAndATokenByItsIdAndItsCashtagChoiceIsKept() {
        val rows = WatchlistRows.added(WatchlistRows.added(emptyList(), "AAPL", now), pepe.encode(), now)

        assertEquals(listOf(pepe.id), WatchlistRows.removed(rows, "AAPL").map { it.id })
        assertEquals(listOf("aapl"), WatchlistRows.removed(rows, pepe.id).map { it.id })
        val withCashtag = WatchlistRows.withCashtag(rows, pepe, include = true)
        assertEquals(pepe.id, withCashtag.last().id)
        assertTrue(CryptoAsset.decode(withCashtag.last().symbol)!!.includeCashtag)
    }

    @Test
    fun anUndoneRemovalPutsTheRowBackWhereItStoodAndOnce() {
        val rows = listOf(StockSubscriptionRow("aapl", "AAPL", createdAt = "2026-01-01 00:00:00"), StockSubscriptionRow(pepe.id, pepe.encode()), StockSubscriptionRow("tsla", "TSLA"))
        val ticker = WatchlistRows.removal(rows, "AAPL")!!
        val token = WatchlistRows.removal(rows, pepe.id)!!

        assertEquals(WatchlistRemoval(rows[0], 0), ticker, "a ticker is found by its symbol, its row kept whole")
        assertEquals(WatchlistRemoval(rows[1], 1), token)
        assertEquals(rows, WatchlistRows.restored(WatchlistRows.removed(rows, "AAPL"), ticker))
        assertEquals(rows, WatchlistRows.restored(WatchlistRows.removed(rows, pepe.id), token))
        assertEquals(listOf(rows[0], rows[1]), WatchlistRows.restored(listOf(rows[0]), token), "fewer rows now take it at their end")
        assertEquals(rows, WatchlistRows.restored(rows, token), "one watched again meanwhile stays once")
        assertNull(WatchlistRows.removal(rows, "MSFT"))
    }

    @Test
    fun theStarAsksByUpperCaseAndADraggedRowMoves() {
        assertTrue(WatchlistRows.watches(listOf("AAPL"), "aapl"))
        assertFalse(WatchlistRows.watches(listOf("AAPL"), "TSLA"))
        assertEquals(listOf("b", "c", "a"), WatchlistRows.moved(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), WatchlistRows.moved(listOf("a", "b", "c"), 2, 0))
        assertEquals(listOf("a", "b"), WatchlistRows.moved(listOf("a", "b"), 5, 0))
        assertEquals(0, WatchlistRows.step(3, 1, up = true))
        assertEquals(2, WatchlistRows.step(3, 1, up = false))
        assertNull(WatchlistRows.step(3, 0, up = true), "the first row goes no higher")
        assertNull(WatchlistRows.step(3, 2, up = false), "the last no lower")
        assertNull(WatchlistRows.step(1, 0, up = false), "a list of one")
        assertNull(WatchlistRows.step(3, 5, up = true), "a row not there")
    }

    @Test
    fun aRouteNamesATickerOrAToken() {
        assertEquals(StocksRoute.Ticker("BRK.B"), StocksRoutes.parse(StocksRoutes.ticker("\$BRK.B")!!))
        assertEquals(StocksRoute.Ticker("^GSPC"), StocksRoutes.parse(StocksRoutes.ticker("^GSPC")!!))
        assertEquals(StocksRoute.Asset(pepe), StocksRoutes.parse(StocksRoutes.asset(pepe)))
        assertNull(StocksRoutes.ticker("not a symbol"))
        assertNull(StocksRoutes.parse("asset?token=crypto%3Av1%3Anot"))
        assertNull(StocksRoutes.parse("elsewhere"))
    }
}
