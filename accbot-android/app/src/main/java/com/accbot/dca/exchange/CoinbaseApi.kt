package com.accbot.dca.exchange

import com.accbot.dca.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.time.Instant

/**
 * Coinbase Advanced Trade API implementation
 *
 * Uses legacy API keys with HMAC-SHA256 authentication.
 * Production: https://api.coinbase.com
 *
 * Auth headers: CB-ACCESS-KEY, CB-ACCESS-SIGN, CB-ACCESS-TIMESTAMP, CB-ACCESS-PASSPHRASE
 * Prehash: timestamp + method + requestPath + body
 * Signature: HMAC-SHA256 with base64-decoded secret, result base64-encoded
 */
class CoinbaseApi(
    private val credentials: ExchangeCredentials,
    private val isSandbox: Boolean = false,
    private val client: OkHttpClient
) : ExchangeApi {

    override val exchange = Exchange.COINBASE

    override val estimatedTakerFeeRate: BigDecimal = BigDecimal("0.0040")

    private val baseUrl = ExchangeConfig.getBaseUrl(Exchange.COINBASE, isSandbox)

    private val jsonMediaType = "application/json".toMediaType()

    /**
     * Create HMAC-SHA256 signature for Coinbase API authentication.
     * Prehash string: timestamp + method + requestPath + body
     */
    private fun sign(timestamp: String, method: String, path: String, body: String = ""): String {
        val prehash = "$timestamp$method$path$body"
        return CryptoUtils.hmacSha256Base64Secret(prehash, credentials.apiSecret)
    }

    /** Build an authenticated GET request */
    private fun buildGetRequest(path: String): Request {
        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val signature = sign(timestamp, "GET", path)

        return Request.Builder()
            .url("$baseUrl$path")
            .header("CB-ACCESS-KEY", credentials.apiKey)
            .header("CB-ACCESS-SIGN", signature)
            .header("CB-ACCESS-TIMESTAMP", timestamp)
            .header("CB-ACCESS-PASSPHRASE", credentials.passphrase ?: "")
            .get()
            .build()
    }

    /** Build an authenticated POST request */
    private fun buildPostRequest(path: String, body: String): Request {
        val timestamp = (System.currentTimeMillis() / 1000).toString()
        val signature = sign(timestamp, "POST", path, body)

        return Request.Builder()
            .url("$baseUrl$path")
            .header("CB-ACCESS-KEY", credentials.apiKey)
            .header("CB-ACCESS-SIGN", signature)
            .header("CB-ACCESS-TIMESTAMP", timestamp)
            .header("CB-ACCESS-PASSPHRASE", credentials.passphrase ?: "")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()
    }

    override suspend fun validateCredentials(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = buildGetRequest("/api/v3/brokerage/accounts")
            client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                if (!response.isSuccessful) {
                    val msg = body?.let {
                        try { JSONObject(it).optString("message", "") .takeIf { s -> s.isNotEmpty() } } catch (_: Exception) { null }
                    }
                    throw Exception(msg ?: "HTTP ${response.code}")
                }
                true
            }
        } catch (e: java.io.IOException) {
            throw Exception("Network error: ${e.message}")
        }
    }

    /** Reads `/api/v3/brokerage/key_permissions` (can_view / can_trade / can_transfer). */
    override suspend fun getKeyPermissions(): ApiKeyPermissions = withContext(Dispatchers.IO) {
        client.newCall(buildGetRequest("/api/v3/brokerage/key_permissions")).execute().use { response ->
            val body = response.body?.string() ?: throw java.io.IOException("Empty response")
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val json = JSONObject(body)
            ApiKeyPermissions(
                canTrade = json.optBoolean("can_trade", true),
                canWithdraw = json.optBoolean("can_transfer", true)
            )
        }
    }

    override suspend fun marketBuy(
        crypto: String,
        fiat: String,
        fiatAmount: BigDecimal
    ): DcaResult = withContext(Dispatchers.IO) {
        try {
            val productId = "$crypto-$fiat"
            val clientOrderId = java.util.UUID.randomUUID().toString()

            val body = JSONObject().apply {
                put("client_order_id", clientOrderId)
                put("product_id", productId)
                put("side", "BUY")
                put("order_configuration", JSONObject().apply {
                    put("market_market_ioc", JSONObject().apply {
                        put("quote_size", fiatAmount.setScale(2, RoundingMode.DOWN).toPlainString())
                    })
                })
            }.toString()

            val request = buildPostRequest("/api/v3/brokerage/orders", body)
            val (responseBody, responseCode, responseSuccessful) = client.newCall(request).execute().use { response ->
                val respBody = response.body?.string() ?: throw Exception("Empty response")
                Triple(respBody, response.code, response.isSuccessful)
            }

            if (!responseSuccessful) {
                val isRetryable = responseCode in 500..599 || responseCode == 429
                val errorMsg = try {
                    JSONObject(responseBody).optString("message", "HTTP $responseCode")
                } catch (_: Exception) { "HTTP $responseCode" }
                return@withContext DcaResult.Error(errorMsg, retryable = isRetryable)
            }

            val json = JSONObject(responseBody)

            // Check for order placement failure
            val successResponse = json.optJSONObject("success_response")
            val errorResponse = json.optJSONObject("error_response")

            if (errorResponse != null) {
                val error = errorResponse.optString("error", "Order failed")
                val message = errorResponse.optString("message", error)
                return@withContext DcaResult.Error(message, retryable = false, confirmedRejection = successResponse == null)
            }

            if (successResponse != null) {
                val orderId = successResponse.optString("order_id", "")

                // Try to get fill details by querying the order
                val fillDetails = queryOrderFill(orderId)
                if (fillDetails != null) {
                    return@withContext DcaResult.Success(
                        Transaction(
                            planId = 0,
                            exchange = Exchange.COINBASE,
                            crypto = crypto,
                            fiat = fiat,
                            fiatAmount = fillDetails.cost,
                            cryptoAmount = fillDetails.filledSize,
                            price = fillDetails.avgPrice,
                            fee = fillDetails.fee,
                            status = TransactionStatus.COMPLETED,
                            exchangeOrderId = orderId,
                            executedAt = Instant.now()
                        )
                    )
                }

                // Order placed but details not yet available
                return@withContext DcaResult.Success(
                    Transaction(
                        planId = 0,
                        exchange = Exchange.COINBASE,
                        crypto = crypto,
                        fiat = fiat,
                        fiatAmount = fiatAmount,
                        cryptoAmount = BigDecimal.ZERO,
                        price = BigDecimal.ZERO,
                        fee = BigDecimal.ZERO,
                        status = TransactionStatus.PENDING,
                        exchangeOrderId = orderId,
                        executedAt = Instant.now()
                    )
                )
            }

            DcaResult.Error("Unexpected response format", retryable = false)
        } catch (e: java.io.IOException) {
            DcaResult.Error(e.message ?: "Network error", retryable = true, confirmedRejection = isPreSendFailure(e))
        } catch (e: Exception) {
            DcaResult.Error(e.message ?: "Unknown error", retryable = false)
        }
    }

    /** Query order to get fill details, retry up to 3 times */
    private suspend fun queryOrderFill(orderId: String): FillDetails? {
        repeat(3) { attempt ->
            try {
                if (attempt > 0) kotlinx.coroutines.delay(1000)

                val request = buildGetRequest("/api/v3/brokerage/orders/historical/$orderId")
                val result = client.newCall(request).execute().use { response ->
                    val body = response.body?.string() ?: return@use null
                    if (!response.isSuccessful) return@use null

                    val json = JSONObject(body)
                    val order = json.optJSONObject("order") ?: return@use null
                    val status = order.optString("status", "")

                    if (status == "FILLED") {
                        val filledSize = BigDecimal(order.optString("filled_size", "0"))
                        val avgPrice = BigDecimal(order.optString("average_filled_price", "0"))
                        val totalFees = BigDecimal(order.optString("total_fees", "0"))
                        val cost = if (filledSize > BigDecimal.ZERO && avgPrice > BigDecimal.ZERO) {
                            filledSize.multiply(avgPrice).setScale(8, RoundingMode.HALF_UP)
                        } else BigDecimal.ZERO

                        FillDetails(filledSize, cost, avgPrice, totalFees)
                    } else null
                }

                if (result != null) return result
            } catch (_: Exception) {
                // Continue retrying
            }
        }
        return null
    }

    private data class FillDetails(
        val filledSize: BigDecimal,
        val cost: BigDecimal,
        val avgPrice: BigDecimal,
        val fee: BigDecimal
    )

    override suspend fun getOrderStatus(
        orderId: String,
        crypto: String,
        fiat: String
    ): OrderStatusResult? = withContext(Dispatchers.IO) {
        try {
            val request = buildGetRequest("/api/v3/brokerage/orders/historical/$orderId")
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: return@withContext null
                if (!response.isSuccessful) return@withContext null

                val json = JSONObject(body)
                val order = json.optJSONObject("order") ?: return@withContext null
                val status = order.optString("status", "")

                val filledSize = BigDecimal(order.optString("filled_size", "0"))
                val avgPrice = BigDecimal(order.optString("average_filled_price", "0"))
                val totalFees = BigDecimal(order.optString("total_fees", "0"))
                val filledFiat = if (filledSize > BigDecimal.ZERO && avgPrice > BigDecimal.ZERO) {
                    filledSize.multiply(avgPrice).setScale(8, RoundingMode.HALF_UP)
                } else BigDecimal.ZERO

                val mappedStatus = when (status) {
                    "FILLED" -> TransactionStatus.COMPLETED
                    "OPEN", "PENDING", "CANCEL_QUEUED" -> if (filledSize > BigDecimal.ZERO) {
                        TransactionStatus.PARTIAL
                    } else TransactionStatus.PENDING
                    "PARTIALLY_FILLED" -> TransactionStatus.PARTIAL
                    "CANCELLED", "EXPIRED" ->
                        if (filledSize > BigDecimal.ZERO) TransactionStatus.PARTIAL_CANCELLED
                        else TransactionStatus.CANCELLED
                    "FAILED", "REJECTED" ->
                        if (filledSize > BigDecimal.ZERO) TransactionStatus.PARTIAL_CANCELLED
                        else TransactionStatus.FAILED
                    else -> return@withContext null
                }

                OrderStatusResult(
                    status = mappedStatus,
                    filledCryptoAmount = filledSize,
                    filledFiatAmount = filledFiat,
                    avgFillPrice = if (filledSize > BigDecimal.ZERO) avgPrice else null,
                    fee = totalFees,
                    feeAsset = fiat
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getBalance(currency: String): BigDecimal? = withContext(Dispatchers.IO) {
        try {
            val request = buildGetRequest("/api/v3/brokerage/accounts")
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: return@withContext null
                if (!response.isSuccessful) return@withContext null

                val json = JSONObject(body)
                val accounts = json.optJSONArray("accounts") ?: return@withContext null

                for (i in 0 until accounts.length()) {
                    val account = accounts.getJSONObject(i)
                    if (account.optString("currency") == currency) {
                        val availableBalance = account.optJSONObject("available_balance")
                        return@withContext availableBalance?.let {
                            BigDecimal(it.optString("value", "0"))
                        }
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getCurrentPrice(crypto: String, fiat: String): BigDecimal? = withContext(Dispatchers.IO) {
        try {
            val productId = "$crypto-$fiat"
            val request = buildGetRequest("/api/v3/brokerage/products/$productId")
            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: return@withContext null
                if (!response.isSuccessful) return@withContext null

                val json = JSONObject(body)
                BigDecimal(json.getString("price"))
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns every matching purchase in one page ([TradeHistoryPage.hasMore] is always false).
     *
     * Coinbase pages with its own cursor, which callers do not know. Moving [sinceTimestamp]
     * forward instead would skip older fills. A failed page fails the whole call, because a
     * partial history would leave a silent gap.
     */
    override suspend fun getTradeHistory(
        crypto: String,
        fiat: String,
        sinceTimestamp: Instant?,
        limit: Int
    ): TradeHistoryPage = withContext(Dispatchers.IO) {
        val productId = "$crypto-$fiat"
        val basePath = buildString {
            append("/api/v3/brokerage/orders/historical/fills?product_ids=$productId&limit=$limit")
            if (sinceTimestamp != null) append("&start_sequence_timestamp=${encode(sinceTimestamp.toString())}")
        }

        // Entries can move between pages while they load, so each one is taken only once.
        val fillsById = linkedMapOf<String, JSONObject>()
        var cursor = ""
        do {
            val page = fetchFillsPage(if (cursor.isEmpty()) basePath else "$basePath&cursor=${encode(cursor)}")
            val fills = page.optJSONArray("fills") ?: JSONArray()
            for (i in 0 until fills.length()) {
                val fill = fills.getJSONObject(i)
                fillsById.putIfAbsent(fill.optString("entry_id").ifEmpty { fill.toString() }, fill)
            }

            val next = if (page.isNull("cursor")) "" else page.optString("cursor")
            val hasMore = next.isNotBlank() && fills.length() > 0
            check(!hasMore || next != cursor) { "Coinbase returned the same history page twice" }
            cursor = next
        } while (hasMore)

        val trades = fillsById.values
            .filter { it.optString("side") == "BUY" && it.optString("product_id", productId) == productId }
            .map { parseFill(it, crypto, fiat) }
            .filter { sinceTimestamp == null || it.timestamp.isAfter(sinceTimestamp) }
            .sortedBy { it.timestamp }
        TradeHistoryPage(trades = trades, hasMore = false)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun fetchFillsPage(path: String): JSONObject =
        client.newCall(buildGetRequest(path)).execute().use { response ->
            val body = response.body?.string().orEmpty()
            check(response.isSuccessful) {
                val message = runCatching { JSONObject(body).optString("message") }.getOrNull()
                message.orEmpty().ifEmpty { "HTTP ${response.code}" }
            }
            JSONObject(body)
        }

    private fun parseFill(fill: JSONObject, crypto: String, fiat: String): HistoricalTrade {
        val size = BigDecimal(fill.optString("size", "0"))
        val price = BigDecimal(fill.optString("price", "0"))
        // Orders placed for an amount of fiat, like AccBot's own, report the size in fiat.
        val sizeInFiat = fill.optBoolean("size_in_quote") && price.signum() > 0
        return HistoricalTrade(
            orderId = fill.optString("trade_id", fill.optString("order_id", "")),
            timestamp = Instant.parse(fill.getString("trade_time")),
            crypto = crypto,
            fiat = fiat,
            cryptoAmount = if (sizeInFiat) size.divide(price, AMOUNT_SCALE, RoundingMode.HALF_UP) else size,
            fiatAmount = (if (sizeInFiat) size else size.multiply(price)).setScale(AMOUNT_SCALE, RoundingMode.HALF_UP),
            price = price,
            fee = BigDecimal(fill.optString("commission", "0")),
            feeAsset = fiat,
            side = "BUY"
        )
    }

    private companion object {
        const val AMOUNT_SCALE = 8
    }

    override suspend fun withdraw(
        crypto: String,
        amount: BigDecimal,
        address: String
    ): Result<String> = Result.failure(
        NotImplementedError(
            "Coinbase Advanced Trade API does not support withdrawals. " +
                    "Please use the Coinbase app or website for withdrawals."
        )
    )

    override suspend fun getWithdrawalFee(crypto: String): BigDecimal? = null
}
