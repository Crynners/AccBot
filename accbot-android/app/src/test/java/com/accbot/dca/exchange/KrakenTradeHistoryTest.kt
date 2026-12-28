package com.accbot.dca.exchange

import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import com.accbot.dca.domain.model.TradeHistoryPage
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.URLDecoder
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
internal class KrakenTradeHistoryTest {

    private val requests = mutableListOf<Map<String, String>>()

    @Test
    fun `history longer than one page is loaded completely, oldest first`() {
        // Kraken sends the newest trades first.
        val page = history(
            page((250 downTo 151), next = "a+b/c="),
            page((150 downTo 51), next = "second"),
            page((50 downTo 1), next = null)
        )

        assertEquals((1..250).map { "order$it" }, page.trades.map { it.orderId })
        assertFalse(page.hasMore)
        assertEquals(listOf(null, "a+b/c=", "second"), requests.map { it["cursor"] })
        requests.forEach {
            assertEquals("100", it["limit"])
            assertEquals("true", it["with_cursor"])
            assertEquals("XBTEUR", it["pair"])
        }
    }

    @Test
    fun `a page of sells does not end the import`() {
        val page = history(
            page(4 downTo 3, next = OLDER_PAGE, type = "sell"),
            page(2 downTo 1, next = null)
        )

        assertEquals(listOf("order1", "order2"), page.trades.map { it.orderId })
    }

    @Test
    fun `every page keeps the start date`() {
        history(page(2..2, next = OLDER_PAGE), page(1..1, next = null), since = Instant.ofEpochSecond(1_000))

        assertEquals(listOf("1001", "1001"), requests.map { it["start"] })
    }

    @Test
    fun `a rate limited later page is retried`() {
        val page = history(page(2..2, next = OLDER_PAGE), RATE_LIMITED, RATE_LIMITED, page(1..1, next = null))

        assertEquals(listOf("order1", "order2"), page.trades.map { it.orderId })
        assertEquals(listOf(null, OLDER_PAGE, OLDER_PAGE, OLDER_PAGE), requests.map { it["cursor"] })
    }

    @Test
    fun `a rate limited first page fails at once`() {
        assertThrows(Exception::class.java) { history(RATE_LIMITED, page(1..1, next = null)) }
        assertEquals(1, requests.size)
    }

    @Test
    fun `a failed later page fails the import instead of returning part of it`() {
        val error = assertThrows(Exception::class.java) {
            history(page(2..2, next = OLDER_PAGE), """{"error":["EService:Unavailable"]}""")
        }
        assertTrue(error.message!!.contains("EService:Unavailable"))
    }

    @Test
    fun `a repeated cursor does not loop forever`() {
        assertThrows(Exception::class.java) {
            history(page(2..2, next = "same"), page(1..1, next = "same"), page(1..1, next = "same"))
        }
        assertEquals(2, requests.size)
    }

    private fun history(vararg responses: String, since: Instant? = null): TradeHistoryPage {
        val queue = ArrayDeque(responses.toList())
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()
            requests += body.split("&").associate {
                it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(queue.removeFirst().toResponseBody())
                .build()
        }).build()
        val credentials = ExchangeCredentials(exchange = Exchange.KRAKEN, apiKey = "key", apiSecret = "c2VjcmV0")
        val api = KrakenApi(credentials, client = client, historyRetryDelayMs = 0)
        return runBlocking { api.getTradeHistory("BTC", "EUR", since, 100) }
    }

    private fun page(ids: IntProgression, next: String?, type: String = "buy"): String {
        val trades = ids.joinToString(",") {
            """"T$it":{"ordertxid":"order$it","pair":"XXBTZEUR","time":${1_700_000_000 + it}.25,""" +
                """"type":"$type","price":"50000","cost":"10","fee":"0.02","vol":"0.0002"}"""
        }
        val cursor = next?.let { ""","cursor":{"next":"$it"}""" }.orEmpty()
        return """{"error":[],"result":{"count":0,"trades":{$trades}$cursor}}"""
    }

    private companion object {
        const val OLDER_PAGE = "older"
        const val RATE_LIMITED = """{"error":["EAPI:Rate limit exceeded"]}"""
    }
}
