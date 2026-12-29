package com.accbot.dca.data.remote

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TreeMap

/**
 * Daily prices from before the last 365 days, which is as far back as CoinGecko goes for free.
 *
 * DefiLlama has them in USD only. Other currencies are converted with the daily reference rates
 * of the European Central Bank, served by Frankfurter. Neither service needs an API key.
 */
internal class HistoricalPriceClient(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {

    /**
     * Prices for [days] days up to and including [toDate], oldest first. Days for which there is
     * no price are left out, so the result is empty for a time before the coin was traded.
     *
     * @param coinId CoinGecko ID of the coin, which DefiLlama understands too
     * @param days at most [MAX_DAYS]
     * @throws IOException when a service does not answer or refuses the request
     */
    fun getDailyPrices(
        coinId: String,
        currency: String,
        toDate: LocalDate,
        days: Int
    ): List<Pair<LocalDate, BigDecimal>> {
        val usdPrices = fetchUsdPrices(coinId, toDate, days)
        if (currency == USD || usdPrices.isEmpty()) return usdPrices.toList()

        val rates = fetchUsdRates(currency, usdPrices.firstKey(), toDate)
        return usdPrices.mapNotNull { (date, price) ->
            // There are no rates for weekends and holidays, the last one before them applies.
            rates.floorEntry(date)?.let { date to price.multiply(it.value).setScale(PRICE_SCALE, RoundingMode.HALF_UP) }
        }
    }

    private fun fetchUsdPrices(coinId: String, toDate: LocalDate, days: Int): TreeMap<LocalDate, BigDecimal> {
        val coin = "coingecko:$coinId"
        val end = toDate.atStartOfDay(ZoneOffset.UTC).toEpochSecond()
        val response = get("$LLAMA_URL/chart/$coin?end=$end&span=$days&period=1d", LlamaChartResponse::class.java)

        return response.coins?.get(coin)?.prices.orEmpty()
            .filter { it.price > BigDecimal.ZERO }
            .associateTo(TreeMap()) { nearestDay(it.timestamp) to it.price }
    }

    private fun fetchUsdRates(currency: String, from: LocalDate, to: LocalDate): TreeMap<LocalDate, BigDecimal> {
        val start = from.minusDays(LONGEST_RATE_GAP_DAYS)
        val url = "$FRANKFURTER_URL/rates?from=$start&to=$to&base=$USD&quotes=$currency&providers=ECB"

        return get(url, Array<FrankfurterRate>::class.java)
            .associateTo(TreeMap()) { LocalDate.parse(it.date) to it.rate }
    }

    // DefiLlama's daily prices are from around midnight UTC, some a few minutes before it.
    private fun nearestDay(timestamp: Long): LocalDate =
        Instant.ofEpochSecond(timestamp).plus(HALF_DAY).atZone(ZoneOffset.UTC).toLocalDate()

    private fun <T> get(url: String, type: Class<T>): T {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        return okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("${request.url.host} answered HTTP ${response.code}")
            gson.fromJson(response.body?.string(), type) ?: throw IOException("${request.url.host} sent no data")
        }
    }

    companion object {
        /** The longest period to ask for at once. DefiLlama refuses much longer ones. */
        const val MAX_DAYS = 500

        private const val LLAMA_URL = "https://coins.llama.fi"
        private const val FRANKFURTER_URL = "https://api.frankfurter.dev/v2"
        private const val USD = "USD"
        private const val PRICE_SCALE = 8
        private const val LONGEST_RATE_GAP_DAYS = 7L
        private val HALF_DAY = Duration.ofHours(12)
    }
}

private data class LlamaChartResponse(
    @SerializedName("coins")
    val coins: Map<String, LlamaCoin>?
)

private data class LlamaCoin(
    @SerializedName("prices")
    val prices: List<LlamaPrice>?
)

private data class LlamaPrice(
    @SerializedName("timestamp")
    val timestamp: Long,
    @SerializedName("price")
    val price: BigDecimal
)

private data class FrankfurterRate(
    @SerializedName("date")
    val date: String,
    @SerializedName("rate")
    val rate: BigDecimal
)
