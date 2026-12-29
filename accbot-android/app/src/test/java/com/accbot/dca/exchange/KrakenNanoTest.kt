package com.accbot.dca.exchange

import com.accbot.dca.domain.model.DcaResult
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** Nano (XNO) is listed on Kraken as asset `NANO`, in pairs `NANOEUR` and `NANOUSD`. */
@RunWith(RobolectricTestRunner::class)
internal class KrakenNanoTest {

    private val requests = mutableListOf<Request>()
    private val bodies = mutableListOf<String>()

    @Test
    fun `XNO is sent to Kraken as NANO`() {
        assertEquals(NANO_EUR, krakenPair("XNO", "EUR"))
        assertEquals("NANOUSD", krakenPair("XNO", "USD"))
        // Unchanged for the coins that were there before.
        assertEquals("XBTEUR", krakenPair("BTC", "EUR"))
        assertEquals("ETHEUR", krakenPair("ETH", "EUR"))
    }

    @Test
    fun `the price of XNO is read from the NANOEUR ticker`() {
        val price = runBlocking {
            api(TICKER_NANOEUR).getCurrentPrice("XNO", "EUR")
        }

        assertEquals(BigDecimal("0.195000"), price)
        assertEquals(NANO_EUR, requests.single().url.queryParameter("pair"))
    }

    @Test
    fun `a NANO balance is read back as XNO`() {
        val balance = runBlocking {
            api("""{"error":[],"result":{"ZEUR":"3.10","NANO":"20.5000000000"}}""").getBalance("XNO")
        }

        assertEquals(BigDecimal("20.5000000000"), balance)
    }

    @Test
    fun `an XNO withdrawal asks Kraken for asset NANO`() {
        val result = runBlocking {
            api("""{"error":[],"result":{"refid":"ABC123"}}""").withdraw("XNO", BigDecimal("20"), "my nano wallet")
        }

        assertEquals("ABC123", result.getOrThrow())
        assertTrue(bodies.single(), bodies.single().contains("asset=NANO&"))
    }

    @Test
    fun `an XNO buy is placed on the NANOEUR pair`() {
        val result = runBlocking {
            api(
                TICKER_NANOEUR,
                """{"error":[],"result":{"txid":["OXNO-1"]}}""",
                """{"error":[],"result":{"OXNO-1":{"status":"closed","vol_exec":"51.14906371","cost":"9.97","fee":"0.03"}}}"""
            ).marketBuy("XNO", "EUR", BigDecimal("10"))
        }

        val order = bodies[1]
        assertTrue(order, order.contains("pair=NANOEUR&"))
        // 10 EUR / (0.195 EUR * 1.0026), in NANO.
        assertTrue(order, order.endsWith("volume=51.14906371"))
        assertEquals(BigDecimal("51.14906371"), (result as DcaResult.Success).transaction.cryptoAmount)
    }

    @Test
    fun `the minimum order covers Kraken's 18 NANO plus the fee set aside`() {
        // 18 NANO at 1.00 EUR is 18.00 EUR, and the buy keeps 0.26 % back for the taker fee.
        assertEquals(
            BigDecimal("18.05"),
            MinOrderSizeRepository.krakenMinOrderFiat(BigDecimal("18"), BigDecimal("0.45"), BigDecimal("1.00"), BigDecimal("10"))
        )
        // While 18 NANO costs less, the exchange's own 10 EUR still applies.
        assertEquals(
            BigDecimal("10"),
            MinOrderSizeRepository.krakenMinOrderFiat(BigDecimal("18"), BigDecimal("0.45"), BigDecimal("0.195"), BigDecimal("10"))
        )
        // And costmin is never undercut.
        assertEquals(
            BigDecimal("0.50"),
            MinOrderSizeRepository.krakenMinOrderFiat(BigDecimal("0.0001"), BigDecimal("0.50"), BigDecimal("1"), null)
        )
    }

    @Test
    fun `a plan below 18 NANO is caught before an order is sent`() {
        val min = runBlocking {
            MinOrderSizeRepository(client(ASSET_PAIRS_NANOEUR, TICKER_NANOEUR_1)).getMinOrderSize(Exchange.KRAKEN, "XNO", "EUR")
        }

        assertEquals(BigDecimal("18.05"), min)
        assertEquals(listOf(NANO_EUR, NANO_EUR), requests.map { it.url.queryParameter("pair") })
        assertEquals(listOf("/0/public/AssetPairs", "/0/public/Ticker"), requests.map { it.url.encodedPath })
    }

    @Test
    fun `without an answer from Kraken the fixed minimum is used`() {
        val min = runBlocking {
            MinOrderSizeRepository(client("""{"error":["EQuery:Unknown asset pair"]}"""))
                .getMinOrderSize(Exchange.KRAKEN, "XNO", "EUR")
        }

        assertEquals(BigDecimal("10"), min)
    }

    private fun api(vararg responses: String): KrakenApi {
        val credentials = ExchangeCredentials(exchange = Exchange.KRAKEN, apiKey = "key", apiSecret = "c2VjcmV0")
        return KrakenApi(credentials, client = client(*responses), historyRetryDelayMs = 0)
    }

    private fun client(vararg responses: String): OkHttpClient {
        val queue = ArrayDeque(responses.toList())
        return OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val request = chain.request()
            requests += request
            bodies += request.body?.let { body -> Buffer().also { body.writeTo(it) }.readUtf8() }.orEmpty()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(queue.removeFirst().toResponseBody())
                .build()
        }).build()
    }

    private companion object {
        const val NANO_EUR = "NANOEUR"
        const val TICKER_NANOEUR =
            """{"error":[],"result":{"NANOEUR":{"a":["0.195100","49","49.000"],"c":["0.195000","102.5"]}}}"""
        const val TICKER_NANOEUR_1 =
            """{"error":[],"result":{"NANOEUR":{"a":["1.000100","49","49.000"],"c":["1.000000","102.5"]}}}"""
        const val ASSET_PAIRS_NANOEUR =
            """{"error":[],"result":{"NANOEUR":{"altname":"NANOEUR","base":"NANO","quote":"ZEUR",""" +
                """"ordermin":"18","costmin":"0.45","lot_decimals":8,"pair_decimals":6}}}"""
    }
}
