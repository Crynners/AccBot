package com.accbot.dca.exchange

import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import com.accbot.dca.domain.model.TradeHistoryPage
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant

private const val FIRST_TRADE_AT = 1_700_000_000L
private const val SIZE_IN_CRYPTO = "0.0002"

@RunWith(RobolectricTestRunner::class)
internal class CoinbaseTradeHistoryTest {

    private val key = TestCoinbaseKey()
    private val requests = mutableListOf<HttpUrl>()

    @Test
    fun `history longer than one page is loaded completely, oldest first`() {
        val page = history(
            page(fills(250 downTo 151), next = "a+b/c="),
            page(fills(150 downTo 51), next = OLDER_PAGE),
            page(fills(50 downTo 1), next = "")
        )

        assertEquals(tradeIds(1..250), page.trades.map { it.orderId })
        assertFalse(page.hasMore)
        assertEquals(listOf(null, "a+b/c=", OLDER_PAGE), requests.map { it.queryParameter("cursor") })
        requests.forEach {
            assertEquals("BTC-EUR", it.queryParameter("product_ids"))
            assertEquals("100", it.queryParameter("limit"))
        }
    }

    @Test
    fun `an empty last page ends the import`() {
        val page = history(page(fills(2 downTo 1), next = OLDER_PAGE), page(emptyList(), next = OLDER_PAGE))

        assertEquals(tradeIds(1..2), page.trades.map { it.orderId })
    }

    @Test
    fun `sells and other pairs are left out`() {
        val page = history(
            page(listOf(fill(4, side = "SELL"), fill(3, product = "ETH-EUR")), next = OLDER_PAGE),
            page(fills(2 downTo 1), next = "")
        )

        assertEquals(tradeIds(1..2), page.trades.map { it.orderId })
    }

    @Test
    fun `a fill repeated on the next page is imported once`() {
        val page = history(page(fills(3 downTo 2), next = OLDER_PAGE), page(fills(2 downTo 1), next = ""))

        assertEquals(tradeIds(1..3), page.trades.map { it.orderId })
    }

    @Test
    fun `every page keeps the start date and older fills are left out`() {
        val since = Instant.ofEpochSecond(FIRST_TRADE_AT + 1)
        val page = history(page(fills(3 downTo 2), next = OLDER_PAGE), page(fills(1..1), next = ""), since = since)

        assertEquals(tradeIds(2..3), page.trades.map { it.orderId })
        assertEquals(List(2) { since.toString() }, requests.map { it.queryParameter("start_sequence_timestamp") })
    }

    @Test
    fun `a size in fiat is converted to crypto`() {
        val inFiat = history(page(listOf(fill(1, size = "10", inQuote = true)), next = "")).trades.single()
        val inCrypto = history(page(listOf(fill(1, size = SIZE_IN_CRYPTO)), next = "")).trades.single()

        listOf(inFiat, inCrypto).forEach {
            assertEquals(0, BigDecimal(SIZE_IN_CRYPTO).compareTo(it.cryptoAmount))
            assertEquals(0, BigDecimal("10").compareTo(it.fiatAmount))
        }
    }

    @Test
    fun `a failed later page fails the import instead of returning part of it`() {
        val error = assertThrows(IllegalStateException::class.java) {
            history(page(fills(2..2), next = OLDER_PAGE), FAILURE)
        }
        assertEquals("rate limit exceeded", error.message)
    }

    @Test
    fun `a repeated cursor does not loop forever`() {
        val same = page(fills(1..1), next = OLDER_PAGE)

        assertThrows(IllegalStateException::class.java) { history(same, same, same) }
        assertEquals(2, requests.size)
    }

    private fun history(vararg responses: String, since: Instant? = null): TradeHistoryPage {
        val queue = ArrayDeque(responses.toList())
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            requests += chain.request().url
            assertTrue(key.verifies(chain.request().header("Authorization")!!.removePrefix("Bearer ")))
            val body = queue.removeFirst()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(if (body == FAILURE) 429 else 200)
                .message("")
                .body(body.toResponseBody())
                .build()
        }).build()
        val credentials = ExchangeCredentials(exchange = Exchange.COINBASE, apiKey = "key", apiSecret = key.pem)
        return runBlocking { CoinbaseApi(credentials, client = client).getTradeHistory("BTC", "EUR", since, 100) }
    }

    private companion object {
        const val OLDER_PAGE = "older"
        const val FAILURE = """{"message":"rate limit exceeded"}"""
    }
}

private fun tradeIds(ids: IntRange): List<String> = ids.map { "trade$it" }

private fun page(fills: List<String>, next: String): String =
    """{"fills":[${fills.joinToString(",")}],"cursor":"$next"}"""

private fun fills(ids: IntProgression): List<String> = ids.map { fill(it) }

private fun fill(
    id: Int,
    side: String = "BUY",
    product: String = "BTC-EUR",
    size: String = SIZE_IN_CRYPTO,
    inQuote: Boolean = false
): String {
    val time = Instant.ofEpochSecond(FIRST_TRADE_AT + id)
    return """{"entry_id":"entry$id","trade_id":"trade$id","order_id":"order$id","trade_time":"$time",""" +
        """"price":"50000","size":"$size","size_in_quote":$inQuote,"commission":"0.04",""" +
        """"product_id":"$product","side":"$side"}"""
}
