package com.accbot.dca.exchange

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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** KuCoin's API secret is a UUID and signs as plain text, the same way KuCoin's own SDK does it. */
@RunWith(RobolectricTestRunner::class)
internal class KuCoinSignInTest {

    private val requests = mutableListOf<Request>()
    private val bodies = mutableListOf<String>()

    @Test
    fun `the key check is signed with the plain text secret`() {
        val valid = runBlocking { api("""{"code":"200000","data":[]}""").validateCredentials() }

        assertTrue(valid)
        val request = requests.single()
        assertEquals("/api/v1/accounts", request.url.encodedPath)
        assertEquals("key", request.header("KC-API-KEY"))
        assertEquals("2", request.header("KC-API-KEY-VERSION"))
        assertEquals(SIGNED_PASSPHRASE, request.header("KC-API-PASSPHRASE"))
        assertEquals(
            sign(request.header("KC-API-TIMESTAMP") + "GET/api/v1/accounts"),
            request.header("KC-API-SIGN")
        )
    }

    @Test
    fun `an order is signed together with the body that is sent`() {
        runBlocking {
            api("""{"code":"200000","data":{"orderId":"order1"}}""").marketBuy("BTC", "USDT", BigDecimal("10"))
        }

        val request = requests.single()
        assertEquals(SIGNED_PASSPHRASE, request.header("KC-API-PASSPHRASE"))
        assertEquals(
            sign(request.header("KC-API-TIMESTAMP") + "POST/api/v1/orders" + bodies.single()),
            request.header("KC-API-SIGN")
        )
    }

    @Test
    fun `a refused signature is not a valid key`() {
        val valid = runBlocking {
            api("""{"code":"400005","msg":"Invalid KC-API-SIGN"}""").validateCredentials()
        }

        assertFalse(valid)
    }

    private fun sign(message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(TEST_SECRET.toByteArray(), "HmacSHA256"))
        return Base64.getEncoder().encodeToString(mac.doFinal(message.toByteArray()))
    }

    private fun api(vararg responses: String): KuCoinApi {
        val credentials = ExchangeCredentials(
            exchange = Exchange.KUCOIN,
            apiKey = "key",
            apiSecret = TEST_SECRET,
            passphrase = "test-passphrase"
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

    private companion object {
        /** Made up, in the format KuCoin issues. */
        const val TEST_SECRET = "00000000-1111-2222-3333-444444444444"

        /** base64(HMAC-SHA256(TEST_SECRET, "test-passphrase")), computed outside the app. */
        const val SIGNED_PASSPHRASE = "9lFIPg92nroFjjRTDBEXy2FREqpFyIzo/88qkYbqaEk="
    }
}
