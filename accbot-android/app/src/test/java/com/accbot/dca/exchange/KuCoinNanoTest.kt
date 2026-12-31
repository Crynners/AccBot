package com.accbot.dca.exchange

import com.accbot.dca.domain.model.DcaResult
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import com.accbot.dca.domain.model.TransactionStatus
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** Nano (XNO) trades on KuCoin as `XNO-USDT`, the symbol KuCoinApi already builds as `crypto-fiat`. */
@RunWith(RobolectricTestRunner::class)
internal class KuCoinNanoTest {

    private val requests = mutableListOf<Request>()
    private val bodies = mutableListOf<String>()

    @Test
    fun `KuCoin offers XNO plans in USDT`() {
        assertTrue(Exchange.KUCOIN.supportedCryptos.contains("XNO"))
        assertEquals(listOf("USDT"), Exchange.KUCOIN.fiatsFor("XNO"))
    }

    @Test
    fun `an XNO buy is a market order for funds on XNO-USDT`() {
        val result = runBlocking {
            api("""{"code":"200000","data":{"orderId":"6789xno"}}""").marketBuy("XNO", "USDT", BigDecimal("10"))
        }

        val order = JSONObject(bodies.single())
        assertEquals("/api/v1/orders", requests.single().url.encodedPath)
        assertEquals("XNO-USDT", order.getString("symbol"))
        assertEquals("market", order.getString("type"))
        assertEquals("10.00", order.getString("funds"))
        val tx = (result as DcaResult.Success).transaction
        assertEquals("XNO", tx.crypto)
        assertEquals("6789xno", tx.exchangeOrderId)
    }

    @Test
    fun `a filled XNO order is read back against XNO-USDT`() {
        val status = runBlocking {
            api(
                """{"code":"200000","data":{"id":"6789xno","symbol":"XNO-USDT","side":"buy","isActive":false,""" +
                    """"dealSize":"49.8","dealFunds":"9.99","fee":"0.00999","feeCurrency":"USDT","cancelExist":false}}"""
            ).getOrderStatus("6789xno", "XNO", "USDT")
        }

        assertEquals(TransactionStatus.COMPLETED, status!!.status)
        assertEquals(BigDecimal("49.8"), status.filledCryptoAmount)
        assertEquals("/api/v1/orders/6789xno", requests.single().url.encodedPath)
    }

    private fun api(vararg responses: String): KuCoinApi {
        val credentials = ExchangeCredentials(
            exchange = Exchange.KUCOIN,
            apiKey = "key",
            apiSecret = "secret",
            passphrase = "pass"
        )
        return KuCoinApi(credentials, client = client(*responses))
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
}
