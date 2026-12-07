package com.aimdi.xtanative.networks.stocks

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.store.backup.StockSubscriptionRow
import java.time.Duration
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * The price hosts' answers reshaped one field at a time ([JsonMutants]): a
 * field removed, null or of another type reads as what is left, or fails as
 * a [TickerException] or a [NetworkRequestException], never a crash.
 */
class StocksMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is TickerException || it is NetworkRequestException }
    private val token = "0x1111111111111111111111111111111111111111"
    private val asset = CryptoAsset(chain = "ethereum", address = token, symbol = "SAME", name = "Same")

    private fun yahoo(name: String, read: suspend TickerClient.() -> Unit) = JsonMutants.assertReads(fixture(name), typed) { body ->
        runBlocking { TickerClient(FakeHttp { answer(body) }, coinSources = emptyList(), health = PriceSourceHealth()).read() }
    }

    private fun parsed(name: String, read: (J) -> Unit) = JsonMutants.assertReads(fixture(name), typed) { read(J.parse(it)) }

    @Test
    fun yahoosAnswersReshapedNeverCrash() {
        yahoo("yahoo_chart_day.json") { fetchQuote("AAPL", prefer = TickerInstrument.STOCK) }
        yahoo("yahoo_chart_weekend.json") { fetchChart("AAPL", TickerRange.WEEK, TickerInstrument.STOCK) }
        yahoo("yahoo_chart_sparse.json") { fetchQuote("VWAGY", prefer = TickerInstrument.STOCK) }
        yahoo("yahoo_search.json") { searchSymbols("apple") }
        yahoo("yahoo_news.json") { fetchNews("NVDA") }
        yahoo("yahoo_trending.json") { fetchTrending() }
        parsed("yahoo_chart_day.json") { YahooFinance.quote(it, "AAPL") }
    }

    @Test
    fun exchangeCandlesReshapedNeverCrash() {
        parsed("coinbase_candles.json") { CoinBars.quote("BTC-USD", CoinBars.coinbase(it), Duration.ofDays(1), "USD") }
        parsed("kraken_ohlc.json") { CoinBars.quote("XBTUSD", CoinBars.kraken(it), Duration.ofDays(1), "USD") }
        parsed("binance_klines.json") { CoinBars.quote("BTCUSDT", CoinBars.binance(it), Duration.ofDays(1), "USD") }
    }

    @Test
    fun tokenPoolsReshapedNeverCrash() {
        parsed("dexscreener_search.json") { DexScreener.marketsForAddress(it, "0x6982508145454Ce325dDbE47a25d4ec3d2311933") }
        JsonMutants.assertReads(fixture("dexscreener_search.json"), typed) { body -> runBlocking { CryptoClient(FakeHttp { answer(body) }, PriceSourceHealth()).search("pepe") } }
        JsonMutants.assertReads(fixture("dexscreener_token_pairs.json"), typed) { body ->
            val http = FakeHttp { url -> if (url.host == DexScreener.HOST) answer(body) else answer(fixture("geckoterminal_pools.json")) }
            runBlocking { CryptoClient(http, PriceSourceHealth()).fetch(asset) }
        }
        parsed("geckoterminal_pools.json") { GeckoTerminal.market(it, asset) }
    }

    /**
     * The watchlist as kept (its backup's rows) and a token as a row keeps it
     * (`crypto:v1:{…}`): whatever is left of either reads, never a throw.
     */
    @Test
    fun theKeptWatchlistReshapedNeverCrashes() {
        val token = asset.withCashtag(true).encode()
        val rows = WatchlistRows.encode(listOf(StockSubscriptionRow("aapl", "AAPL", createdAt = "2026-11-01 10:00:00"), StockSubscriptionRow(asset.id, token)))
        JsonMutants.assertReads(rows, { false }) { text ->
            val kept = WatchlistRows.decode(text)
            val entries = Watchlist.read(WatchlistRows.symbols(kept), kept.map { it.id })
            entries.ids.forEach(entries::label)
            entries.assetForCashtag("SAME")
        }
        JsonMutants.assertReads(token.removePrefix(CryptoAsset.PREFIX), { false }) { json ->
            CryptoAsset.decode(CryptoAsset.PREFIX + json)?.let { Watchlist.row(it.encode()) }
        }
    }
}
