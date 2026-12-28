package com.accbot.dca.exchange

import android.util.Log
import com.accbot.dca.domain.model.Exchange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for fetching minimum order sizes from exchange APIs.
 * Caches results for 1 hour, falls back to hardcoded Exchange.minOrderSize on failure.
 */
@Singleton
class MinOrderSizeRepository @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private data class CachedValue(val minOrderSize: BigDecimal, val timestamp: Long)

    private val cache = ConcurrentHashMap<String, CachedValue>()
    private val cacheTtlMs = 3_600_000L // 1 hour

    /**
     * Get the minimum order size in fiat for a given exchange/crypto/fiat combination.
     * Returns the API-fetched value (cached), or falls back to Exchange.minOrderSize.
     */
    suspend fun getMinOrderSize(exchange: Exchange, crypto: String, fiat: String): BigDecimal {
        val cacheKey = "${exchange}_${crypto}_${fiat}"
        val now = System.currentTimeMillis()

        // Check cache
        cache[cacheKey]?.let { cached ->
            if (now - cached.timestamp < cacheTtlMs) {
                return cached.minOrderSize
            }
        }

        // Fetch from API
        val fetched = try {
            when (exchange) {
                Exchange.COINMATE -> fetchCoinmateMinOrder(crypto, fiat)
                Exchange.BINANCE -> fetchBinanceMinOrder(crypto, fiat)
                Exchange.KRAKEN -> fetchKrakenMinOrder(crypto, fiat)
                else -> null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch min order size for $cacheKey", e)
            null
        }

        val result = fetched ?: exchange.minOrderSize[fiat] ?: BigDecimal.ONE

        // Cache the result
        cache[cacheKey] = CachedValue(result, now)

        return result
    }

    /**
     * Coinmate: GET /tradingPairs → minAmount (crypto), then multiply by current price.
     */
    private suspend fun fetchCoinmateMinOrder(crypto: String, fiat: String): BigDecimal? =
        withContext(Dispatchers.IO) {
            val baseUrl = ExchangeConfig.getBaseUrl(Exchange.COINMATE, false)
            val pair = "${crypto}_${fiat}"

            // 1. Get minAmount from trading pairs
            val pairsRequest = Request.Builder()
                .url("$baseUrl/tradingPairs")
                .get()
                .build()

            val minAmount = okHttpClient.newCall(pairsRequest).execute().use { pairsResponse ->
                if (!pairsResponse.isSuccessful) return@withContext null

                val pairsBody = pairsResponse.body?.string() ?: return@withContext null
                val pairsJson = JSONObject(pairsBody)
                val pairsData = pairsJson.optJSONArray("data") ?: return@withContext null

                var found: BigDecimal? = null
                for (i in 0 until pairsData.length()) {
                    val pairObj = pairsData.getJSONObject(i)
                    if (pairObj.getString("name") == pair) {
                        found = BigDecimal(pairObj.getString("minAmount"))
                        break
                    }
                }
                found
            }
            if (minAmount == null) return@withContext null

            // 2. Get current price from ticker
            val tickerRequest = Request.Builder()
                .url("$baseUrl/ticker?currencyPair=$pair")
                .get()
                .build()

            val lastPrice = okHttpClient.newCall(tickerRequest).execute().use { tickerResponse ->
                if (!tickerResponse.isSuccessful) return@withContext null

                val tickerBody = tickerResponse.body?.string() ?: return@withContext null
                val tickerJson = JSONObject(tickerBody)
                val tickerData = tickerJson.optJSONObject("data") ?: return@withContext null
                BigDecimal(tickerData.getString("last"))
            }

            // 3. minAmount (crypto) × price = minimum fiat amount, rounded up
            val minFiat = minAmount.multiply(lastPrice).setScale(2, RoundingMode.UP)
            // buyInstant enforces a separate minimum fiat total, not exposed via API.
            val instantBuyFloor = COINMATE_INSTANT_BUY_MIN[fiat]
            val result = if (instantBuyFloor != null) maxOf(minFiat, instantBuyFloor) else minFiat
            Log.d(TAG, "Coinmate $pair: minAmount=$minAmount, price=$lastPrice, minFiat=$minFiat, floor=$instantBuyFloor, result=$result")
            result
        }

    /**
     * Binance: GET /api/v3/exchangeInfo → NOTIONAL filter → minNotional (fiat).
     */
    private suspend fun fetchBinanceMinOrder(crypto: String, fiat: String): BigDecimal? =
        withContext(Dispatchers.IO) {
            val baseUrl = ExchangeConfig.getBaseUrl(Exchange.BINANCE, false)
            val symbol = "${crypto}${fiat}" // Binance uses no underscore

            val request = Request.Builder()
                .url("$baseUrl/api/v3/exchangeInfo?symbol=$symbol")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null

                val body = response.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                val symbols = json.optJSONArray("symbols")
                if (symbols == null || symbols.length() == 0) return@withContext null

                val symbolObj = symbols.getJSONObject(0)
                val filters = symbolObj.getJSONArray("filters")

                for (i in 0 until filters.length()) {
                    val filter = filters.getJSONObject(i)
                    if (filter.getString("filterType") == "NOTIONAL") {
                        val minNotional = BigDecimal(filter.getString("minNotional"))
                        Log.d(TAG, "Binance $symbol: minNotional=$minNotional")
                        return@withContext minNotional
                    }
                }

                null
            }
        }

    /**
     * Kraken: GET /0/public/AssetPairs → ordermin (crypto) and costmin (fiat), then the
     * last price from /0/public/Ticker. Kraken's minimum is set per coin (18 NANO, but
     * 0.00005 BTC), so a fixed fiat amount per exchange can't catch every pair.
     * The fixed amount stays the floor; a pair's own minimum only raises it.
     */
    private suspend fun fetchKrakenMinOrder(crypto: String, fiat: String): BigDecimal? =
        withContext(Dispatchers.IO) {
            val baseUrl = ExchangeConfig.getBaseUrl(Exchange.KRAKEN, false)
            val pair = krakenPair(crypto, fiat)

            val pairRequest = Request.Builder()
                .url("$baseUrl/0/public/AssetPairs?pair=$pair")
                .get()
                .build()
            val (orderMin, costMin) = okHttpClient.newCall(pairRequest).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val result = JSONObject(response.body?.string() ?: return@withContext null)
                    .optJSONObject("result") ?: return@withContext null
                val key = result.keys().asSequence().firstOrNull() ?: return@withContext null
                val info = result.getJSONObject(key)
                val orderMin = info.optString("ordermin").toBigDecimalOrNull() ?: return@withContext null
                orderMin to (info.optString("costmin").toBigDecimalOrNull() ?: BigDecimal.ZERO)
            }

            val tickerRequest = Request.Builder()
                .url("$baseUrl/0/public/Ticker?pair=$pair")
                .get()
                .build()
            val lastPrice = okHttpClient.newCall(tickerRequest).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val result = JSONObject(response.body?.string() ?: return@withContext null)
                    .optJSONObject("result") ?: return@withContext null
                val key = result.keys().asSequence().firstOrNull() ?: return@withContext null
                BigDecimal(result.getJSONObject(key).getJSONArray("c").getString(0))
            }

            val result = krakenMinOrderFiat(orderMin, costMin, lastPrice, Exchange.KRAKEN.minOrderSize[fiat])
            Log.d(TAG, "Kraken $pair: ordermin=$orderMin, costmin=$costMin, price=$lastPrice, result=$result")
            result
        }

    companion object {
        private const val TAG = "MinOrderSizeRepo"

        /** The taker fee [KrakenApi.marketBuy] sets aside when it sizes an order. */
        private val KRAKEN_TAKER_FEE_RATE = BigDecimal("0.0026")

        /**
         * The smallest fiat amount that still buys [orderMin] of the coin once the taker fee is set
         * aside, as [KrakenApi.marketBuy] sizes its orders, rounded up to the cent. Never below
         * [costMin] or the exchange's fixed [floor].
         */
        internal fun krakenMinOrderFiat(
            orderMin: BigDecimal,
            costMin: BigDecimal,
            price: BigDecimal,
            floor: BigDecimal?
        ): BigDecimal {
            val forOrderMin = orderMin
                .multiply(price)
                .multiply(BigDecimal.ONE.plus(KRAKEN_TAKER_FEE_RATE))
                .setScale(2, RoundingMode.UP)
            return listOfNotNull(forOrderMin, costMin, floor).max()
        }

        // Coinmate buyInstant minimum fiat total (not exposed via /tradingPairs API).
        // Only CZK is confirmed; EUR is left to the dynamic calculation.
        private val COINMATE_INSTANT_BUY_MIN = mapOf(
            "CZK" to BigDecimal("50"),
            "EUR" to BigDecimal("2")
        )
    }
}
