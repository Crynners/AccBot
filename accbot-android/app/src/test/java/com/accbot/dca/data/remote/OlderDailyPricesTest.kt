package com.accbot.dca.data.remote

import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/** Daily prices from before the last 365 days: DefiLlama in USD, converted with ECB rates. */
@RunWith(RobolectricTestRunner::class)
internal class OlderDailyPricesTest {

    private val requests = mutableListOf<HttpUrl>()

    @Test
    fun `prices are converted with the rate of the day`() {
        val prices = load("CZK", llama(MONDAY to MONDAY_PRICE, TUESDAY to "2000"), RATES)

        assertEquals(listOf(day(9) to BigDecimal("25707.84750000"), day(10) to BigDecimal("51142.00000000")), prices)
        val (llama, rates) = requests
        assertEquals("/chart/coingecko:bitcoin", llama.encodedPath)
        assertEquals("$TUESDAY", llama.queryParameter("end"))
        assertEquals("$DAYS", llama.queryParameter("span"))
        assertEquals("USD", rates.queryParameter("base"))
        assertEquals("CZK", rates.queryParameter("quotes"))
        assertEquals("2017-01-02", rates.queryParameter("from"))
        assertEquals("2017-01-10", rates.queryParameter("to"))
    }

    @Test
    fun `weekend uses the last rate before it`() {
        val prices = load("CZK", llama(SATURDAY to "100", SUNDAY to "200"), RATES)

        assertEquals(listOf(day(7) to BigDecimal("2551.80000000"), day(8) to BigDecimal("5103.60000000")), prices)
    }

    @Test
    fun `a price from just before or after midnight belongs to the nearest day`() {
        val prices = load("USD", llama(SATURDAY + 1080 to "1", SUNDAY - 60 to "2", MONDAY - 3 to "3"))

        assertEquals(listOf(day(7), day(8), day(9)), prices?.map { it.first })
    }

    @Test
    fun `dollars and dollar stablecoins need no conversion`() {
        listOf("USD", "USDT", "USDC").forEach { fiat ->
            requests.clear()
            assertEquals(listOf(day(9) to BigDecimal(MONDAY_PRICE)), load(fiat, llama(MONDAY to MONDAY_PRICE)))
            assertEquals(1, requests.size)
        }
    }

    @Test
    fun `a time before the coin was traded has no prices`() {
        assertEquals(emptyList<Any>(), load("CZK", """{"coins":{}}"""))
        assertEquals(1, requests.size)
    }

    @Test
    fun `prices are never returned unconverted`() {
        assertNull(load("CZK", llama(MONDAY to MONDAY_PRICE), null))
        assertEquals(emptyList<Any>(), load("CZK", llama(MONDAY to MONDAY_PRICE), "[]"))
    }

    @Test
    fun `failed or unreadable answer gives null`() {
        assertNull(load("USD", null))
        assertNull(load("USD", "<html>"))
        assertNull(load("USD", ""))
    }

    // Answers the requests in the given order. Null stands for HTTP 429.
    private fun load(fiat: String, vararg answers: String?): List<Pair<LocalDate, BigDecimal>>? {
        val queue = ArrayDeque(answers.toList())
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            requests += chain.request().url
            val body = queue.removeFirst()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 429 else 200)
                .message("")
                .body(body.orEmpty().toResponseBody())
                .build()
        }).build()
        return runBlocking { MarketDataService(client, Gson()).getDailyPriceHistoryRange("BTC", fiat, day(10), DAYS) }
    }

    private fun llama(vararg prices: Pair<Long, String>): String {
        val points = prices.joinToString { (time, price) -> """{"timestamp":$time,"price":$price}""" }
        return """{"coins":{"coingecko:bitcoin":{"symbol":"BTC","confidence":0.99,"prices":[$points]}}}"""
    }

    private fun day(dayOfJanuary: Int) = LocalDate.of(2017, 1, dayOfJanuary)

    private companion object {
        const val DAYS = 4

        // Midnight UTC, 7 to 10 January 2017
        const val SATURDAY = 1_483_747_200L
        const val SUNDAY = 1_483_833_600L
        const val MONDAY = 1_483_920_000L
        const val TUESDAY = 1_484_006_400L

        const val MONDAY_PRICE = "1000.5"

        const val RATES = """[
            {"date":"2017-01-05","base":"USD","quote":"CZK","rate":25.732},
            {"date":"2017-01-06","base":"USD","quote":"CZK","rate":25.518},
            {"date":"2017-01-09","base":"USD","quote":"CZK","rate":25.695},
            {"date":"2017-01-10","base":"USD","quote":"CZK","rate":25.571}
        ]"""
    }
}
