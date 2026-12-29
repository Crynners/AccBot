package com.accbot.dca.data.remote

import com.accbot.dca.domain.model.Exchange
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
internal class CoinPricesTest {

    private val paths = mutableListOf<String>()
    private val service = MarketDataService(
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            paths += chain.request().url.encodedPath
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"market_data":{"current_price":{"eur":600.5},"ath":{"eur":1100}}}""".toResponseBody())
                .build()
        }).build(),
        Gson()
    )

    @Test
    fun `BNB has a market price`() {
        val data = runBlocking { service.getCryptoData("BNB", "EUR") }

        assertEquals(BigDecimal("600.5"), data?.currentPrice)
        assertEquals("/api/v3/coins/binancecoin", paths.single())
    }

    @Test
    fun `every coin offered by an exchange has a market price`() {
        Exchange.entries.flatMap { it.supportedCryptos }.distinct().forEach { crypto ->
            assertNotNull(crypto, runBlocking { service.getCryptoData(crypto, "EUR") })
        }
    }
}
