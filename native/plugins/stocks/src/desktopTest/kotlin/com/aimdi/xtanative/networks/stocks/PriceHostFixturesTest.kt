package com.aimdi.xtanative.networks.stocks

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The price hosts' answers read from fixtures shaped like theirs: empty
 * answers, answers leaving out what is optional, and error or maintenance
 * bodies, which are failures of their own kind, never "nothing found".
 */
class PriceHostFixturesTest {
    private val health = PriceSourceHealth()
    private val bonk = CryptoAsset(chain = "solana", address = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", symbol = "Bonk", name = "Bonk")

    private fun yahoo(respond: (okhttp3.HttpUrl) -> XResponse): TickerClient = TickerClient(FakeHttp(respond), coinSources = emptyList(), health = health)

    private fun badResponse(read: suspend () -> Any?) =
        assertEquals(TickerErrorKind.BAD_RESPONSE, assertFailsWith<TickerException> { runBlocking { read() } }.kind)

    @Test
    fun aSearchThatMatchesNothingIsAnEmptyLastPage() = runBlocking<Unit> {
        val client = yahoo { answer(fixture("yahoo_search_empty.json")) }
        val hits = client.searchSymbols("zzzzqx")
        assertTrue(hits.items.isEmpty())
        assertNull(hits.next)
        assertTrue(client.fetchNews("ZZZZQX").items.isEmpty())
    }

    @Test
    fun anErrorOrMaintenancePageWhereASearchWasIsABadResponseNotNothingFound() {
        for (body in listOf(fixture("yahoo_error.json"), fixture("yahoo_unavailable.html"), """{"count": 0}""")) {
            val client = yahoo { answer(body) }
            badResponse { client.searchSymbols("apple") }
            badResponse { client.fetchNews("AAPL") }
            badResponse { client.fetchTrending() }
        }
        assertFalse(health.resting(PriceHosts.YAHOO), "a garbled answer is no refusal")
    }

    @Test
    fun yahoosErrorWithItsOwnStatusIsThatRefusal() {
        val error = assertFailsWith<NetworkRequestException> { runBlocking { yahoo { answer(fixture("yahoo_error.json"), 400) }.searchSymbols("") } }
        assertEquals(PriceHosts.YAHOO to 400, error.network to error.code)
        assertEquals(TickerErrorKind.UNAVAILABLE, TickerErrorKind.of(error))
    }

    @Test
    fun headlinesWithoutAPublisherOrLinkKeepTheirTitle() = runBlocking<Unit> {
        val news = yahoo { answer(fixture("yahoo_news.json")) }.fetchNews("NVDA")
        assertEquals(
            listOf(
                TickerNewsItem("Nvidia's next chip ships early", "https://finance.yahoo.com/news/nvidia-next-chip-ships-early-120000123.html", "Reuters"),
                TickerNewsItem("Chipmakers rally"),
            ),
            news.items,
        )
        assertNull(news.next)
    }

    @Test
    fun aQuietTrendingListIsEmptyAndAResultThatIsNoListIsABadResponse() = runBlocking<Unit> {
        val quiet = yahoo { answer(fixture("yahoo_trending_empty.json")) }.fetchTrending("GB")
        assertTrue(quiet.items.isEmpty())
        assertNull(quiet.next)
        badResponse { yahoo { answer("""{"finance": {"result": null, "error": null}}""") }.fetchTrending() }
    }

    @Test
    fun aChartLeavingOutItsOptionalFiguresReadsThemAsNoneAndSkipsAHolidaysNullClose() = runBlocking<Unit> {
        val quote = yahoo { answer(fixture("yahoo_chart_sparse.json")) }.fetchQuote("VWAGY", prefer = TickerInstrument.STOCK)
        assertEquals("VWAGY", quote.symbol)
        assertEquals(listOf(10.42, 10.61), quote.points.map { it.close })
        assertEquals(Instant.ofEpochSecond(1764685800), quote.points.last().at)
        assertNull(quote.currency)
        assertNull(quote.price)
        assertNull(quote.previousClose)
        assertNull(quote.shortName)
        assertNull(quote.volume)
        assertNull(quote.yearHigh)
        assertNull(quote.dayOpen, "no session, so no telling which bar opened it")
        assertNull(quote.regularPeriod)
        assertNull(quote.marketState)
        assertNull(quote.regularMarketTime)
        assertFalse(quote.tradesAroundTheClock)
    }

    @Test
    fun aDelistedSymbolIsNotFoundAndTheSameBodyOnA200IsABadResponse() {
        val missing = assertFailsWith<NetworkRequestException> {
            runBlocking { yahoo { answer(fixture("yahoo_chart_not_found.json"), 404) }.fetchQuote("GONE", prefer = TickerInstrument.STOCK) }
        }
        assertEquals(TickerErrorKind.NOT_FOUND, TickerErrorKind.of(missing))
        badResponse { yahoo { answer(fixture("yahoo_chart_not_found.json")) }.fetchQuote("GONE", prefer = TickerInstrument.STOCK) }
    }

    @Test
    fun aTokenSearchThatFindsNothingIsEmptyWhetherDexScreenerSendsAnEmptyListOrNull() = runBlocking<Unit> {
        for (body in listOf(fixture("dexscreener_search_empty.json"), """{"schemaVersion":"1.0.0","pairs":null}""")) {
            val found = CryptoClient(FakeHttp { answer(body) }, health).search("zzzzqx")
            assertTrue(found.items.isEmpty(), body)
            assertNull(found.next)
        }
    }

    @Test
    fun anErrorOrMaintenancePageWhereATokenSearchWasIsABadResponse() {
        for (body in listOf(fixture("dexscreener_error.json"), fixture("yahoo_unavailable.html"))) {
            badResponse { CryptoClient(FakeHttp { answer(body) }, health).search("pepe") }
        }
    }

    @Test
    fun aPoolLeavingOutItsOptionalFiguresIsPricedWithTheRestNone() = runBlocking<Unit> {
        val http = FakeHttp { answer(fixture("dexscreener_token_pairs_sparse.json")) }
        val market = CryptoClient(http, health).fetch(bonk)!!
        assertEquals("/token-pairs/v1/solana/DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", http.asked.single().encodedPath)
        assertEquals(0.00002, market.price!!, 1e-12)
        assertEquals("7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", market.pairAddress)
        assertNull(market.changePercent)
        assertNull(market.change1h)
        assertNull(market.volume24h)
        assertNull(market.marketCap)
        assertNull(market.fdv)
        assertEquals(0.0, market.liquidity)
    }

    @Test
    fun geckoTerminalWithNoPoolsIsNoMarketAndItsErrorOnA200RestsIt() = runBlocking<Unit> {
        fun client(gecko: XResponse) = CryptoClient(FakeHttp { url -> if (url.host == DexScreener.HOST) answer("[]") else gecko }, health)
        assertNull(client(answer("""{"data": []}""")).fetch(bonk))
        assertNull(client(answer(fixture("geckoterminal_error.json"), 404)).fetch(bonk), "its 404 says it has no such token")
        assertFalse(health.resting(PriceHosts.GECKO_TERMINAL))
        assertNull(client(answer(fixture("geckoterminal_error.json"))).fetch(bonk), "DexScreener said there is none")
        assertTrue(health.resting(PriceHosts.GECKO_TERMINAL), "an answer that is not its format rests it")
    }

    @Test
    fun errorsFromBothTokenHostsAreUnavailableNotNoMarket() {
        val http = FakeHttp { url -> if (url.host == DexScreener.HOST) answer(fixture("dexscreener_error.json")) else answer(fixture("geckoterminal_error.json")) }
        val error = assertFailsWith<TickerException> { runBlocking { CryptoClient(http, health).fetch(bonk) } }
        assertEquals(TickerErrorKind.UNAVAILABLE, error.kind)
        assertTrue(health.resting(PriceHosts.DEX_SCREENER))
    }

    @Test
    fun anExchangesErrorObjectOnA200RestsItWhereItsOwnStatusSaysItHasNoSuchCoin() = runBlocking<Unit> {
        val week = TickerRange.WEEK.window
        val kraken = answer(fixture("kraken_ohlc.json"))
        fun chain(coinbase: XResponse): CoinSourceChain {
            val http = FakeHttp { url -> if (url.host == "api.kraken.com") kraken else coinbase }
            return CoinSourceChain(listOf(CoinbaseSource(http), KrakenSource(http)), health)
        }
        assertEquals(101.0, chain(answer(fixture("coinbase_error.json"))).chart("BTC-USD", week) { error("Yahoo is not asked") }.price)
        assertTrue(health.resting(PriceHosts.COINBASE), "garbled, so resting")
        assertTrue(health.lists(PriceHosts.COINBASE, "BTC"), "the coin may well be there")

        health.answered(PriceHosts.COINBASE)
        assertEquals(101.0, chain(answer(fixture("coinbase_error.json"), 404)).chart("ETH-USD", week) { error("Yahoo is not asked") }.price)
        assertFalse(health.resting(PriceHosts.COINBASE))
        assertFalse(health.lists(PriceHosts.COINBASE, "ETH"), "its 404 says it has no such coin")
    }

    @Test
    fun exchangeBodiesThatAreNoBarsAreBadResponsesAndNoTradesIsNoSuchCoin() {
        val binanceError = J.parse(fixture("binance_error.json"))
        assertEquals(TickerErrorKind.BAD_RESPONSE, assertFailsWith<TickerException> { CoinBars.binance(binanceError) }.kind)
        assertEquals(TickerErrorKind.BAD_RESPONSE, assertFailsWith<TickerException> { CoinBars.coinbase(j(mapOf("message" to "NotFound"))) }.kind)
        assertEquals(TickerErrorKind.BAD_RESPONSE, assertFailsWith<TickerException> { CoinBars.kraken(j(mapOf("error" to emptyList<String>(), "result" to emptyMap<String, Any>()))) }.kind)
        assertEquals(TickerErrorKind.UNAVAILABLE, assertFailsWith<TickerException> { CoinBars.kraken(J.parse(fixture("kraken_unavailable.json"))) }.kind)
        val noTrades = CoinBars.binance(j(emptyList<Any>()))
        assertEquals(TickerErrorKind.NOT_FOUND, assertFailsWith<TickerException> { CoinBars.quote("NOPE-USD", noTrades, TickerRange.DAY.window.span, "USDT") }.kind)
    }

    @Test
    fun binancesUnknownSymbolStatusIsNoSuchCoin() {
        val http = FakeHttp { answer(fixture("binance_error.json"), 400) }
        val error = assertFailsWith<NetworkRequestException> { runBlocking { BinanceSource(http).chart("NOPE", TickerRange.DAY.window) } }
        assertEquals(TickerErrorKind.NOT_FOUND, TickerErrorKind.of(error))
    }
}
