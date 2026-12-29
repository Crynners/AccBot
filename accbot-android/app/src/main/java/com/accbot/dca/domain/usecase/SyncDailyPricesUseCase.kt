package com.accbot.dca.domain.usecase

import android.util.Log
import com.accbot.dca.data.local.DailyPriceDao
import com.accbot.dca.data.local.DailyPriceEntity
import com.accbot.dca.data.local.TransactionDao
import com.accbot.dca.data.remote.HistoricalPriceClient
import com.accbot.dca.data.remote.MarketDataService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** A pair to price although the user holds no transaction in it (e.g. a shared plan), from [since]. */
data class ExtraPricePair(val crypto: String, val fiat: String, val since: LocalDate)

/**
 * Orchestrates two-phase daily price sync:
 * 1. Forward sync (every sync): CoinGecko – fills the small gap between latest cached date and today
 * 2. Historical backfill (one-time per pair): DefiLlama – fetches older data in ≤500-day chunks backwards
 *
 * Historical prices are immutable – once fetched, they never need re-fetching.
 * After the one-time backfill, subsequent syncs only run phase 1 (0-2 API calls total).
 */
class SyncDailyPricesUseCase @Inject constructor(
    private val transactionDao: TransactionDao,
    private val dailyPriceDao: DailyPriceDao,
    private val marketDataService: MarketDataService
) {
    companion object {
        private const val TAG = "SyncDailyPrices"
        private const val RATE_LIMIT_DELAY_MS = 1500L
        private const val BACKFILL_CHUNK_DAYS = HistoricalPriceClient.MAX_DAYS

        /**
         * Own held pairs first, then extra pairs the user does not hold. Each pair carries the
         * earliest `since` of its extra pairs, so a held pair is also priced back to the start
         * of a shared plan that began earlier than the user's own purchases.
         */
        internal fun pairsToSync(own: List<Pair<String, String>>, extraPairs: List<ExtraPricePair>): List<PairToSync> {
            val earliestExtra = extraPairs.groupBy { it.crypto to it.fiat }
                .mapValues { (_, pairs) -> pairs.minOf { it.since } }
            val ownPairs = own.distinct()
            return ownPairs.map { PairToSync(it.first, it.second, earliestExtra[it]) } +
                earliestExtra.filterKeys { it !in ownPairs }.map { (pair, since) -> PairToSync(pair.first, pair.second, since) }
        }
    }

    /**
     * Sync daily prices for all crypto/fiat pairs that have completed transactions.
     * @return number of pairs synced successfully
     */
    suspend fun sync(extraPairs: List<ExtraPricePair> = emptyList()): Int {
        val holdings = pairsToSync(transactionDao.getHoldingsByPair().map { it.crypto to it.fiat }, extraPairs)
        if (holdings.isEmpty()) return 0

        val today = LocalDate.now()
        var syncedCount = 0

        for (holding in holdings) {
            try {
                val crypto = holding.crypto
                val fiat = holding.fiat

                // Desired start: the earlier of the first own transaction and a shared plan's start.
                val earliestTx = transactionDao.getEarliestTransactionDate(crypto, fiat)
                val earliestDate = listOfNotNull(
                    earliestTx?.let {
                        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                    },
                    holding.since
                ).minOrNull()
                val desiredStartDate = if (earliestDate != null) {
                    val idealDays = ChronoUnit.DAYS.between(earliestDate, today).toInt()
                        .coerceIn(30, 3650)
                    today.minusDays(idealDays.toLong())
                } else {
                    today.minusDays(365)
                }

                // ── Phase 1: Forward sync (CoinGecko, always, fast) ──
                val latestDay = dailyPriceDao.getLatestDay(crypto, fiat)
                val latestDate = latestDay?.let { LocalDate.ofEpochDay(it) }

                if (latestDate == null) {
                    // Brand new pair – bootstrap with last 365 days via CoinGecko
                    Log.d(TAG, "[$crypto/$fiat] Bootstrap: fetching last 365 days")
                    val prices = marketDataService.getDailyPriceHistory(crypto, fiat, 365)
                    if (prices != null && prices.isNotEmpty()) {
                        insertPrices(crypto, fiat, prices)
                        Log.d(TAG, "[$crypto/$fiat] Bootstrap: stored ${prices.size} days")
                    } else {
                        Log.w(TAG, "[$crypto/$fiat] Bootstrap: no data returned")
                    }
                    delay(RATE_LIMIT_DELAY_MS)
                } else if (latestDate.isBefore(today.minusDays(1))) {
                    // Fill forward gap
                    val gapDays = ChronoUnit.DAYS.between(latestDate, today).toInt() + 1
                    Log.d(TAG, "[$crypto/$fiat] Forward sync: fetching $gapDays days gap")
                    val prices = marketDataService.getDailyPriceHistory(crypto, fiat, gapDays)
                    if (prices != null && prices.isNotEmpty()) {
                        insertPrices(crypto, fiat, prices)
                        Log.d(TAG, "[$crypto/$fiat] Forward sync: stored ${prices.size} days")
                    }
                    delay(RATE_LIMIT_DELAY_MS)
                }

                // ── Phase 1b: Upsert today's real-time price (same source as Dashboard) ──
                val realtimePrice = marketDataService.getCachedPrice(crypto, fiat)
                if (realtimePrice != null) {
                    dailyPriceDao.insertPrices(listOf(
                        DailyPriceEntity(
                            crypto = crypto,
                            fiat = fiat,
                            dateEpochDay = today.toEpochDay(),
                            price = realtimePrice
                        )
                    ))
                }

                // ── Phase 2: Historical backfill (DefiLlama, one-time, backwards in chunks) ──
                val earliestCachedDay = dailyPriceDao.getEarliestDay(crypto, fiat)
                if (earliestCachedDay != null && earliestCachedDay > desiredStartDate.toEpochDay() + 1) {
                    Log.d(TAG, "[$crypto/$fiat] Backfill: earliest cached=${LocalDate.ofEpochDay(earliestCachedDay)}, desired=$desiredStartDate")
                    var chunkEndDate = LocalDate.ofEpochDay(earliestCachedDay).minusDays(1)

                    while (!chunkEndDate.isBefore(desiredStartDate)) {
                        val daysNeeded = ChronoUnit.DAYS.between(desiredStartDate, chunkEndDate).toInt() + 1
                        val limit = daysNeeded.coerceAtMost(BACKFILL_CHUNK_DAYS)

                        Log.d(TAG, "[$crypto/$fiat] Backfill chunk: $limit days ending at $chunkEndDate")
                        val prices = marketDataService.getDailyPriceHistoryRange(crypto, fiat, chunkEndDate, limit)
                        if (prices != null && prices.isNotEmpty()) {
                            insertPrices(crypto, fiat, prices)
                            val earliest = prices.minOf { it.first }
                            Log.d(TAG, "[$crypto/$fiat] Backfill chunk: stored ${prices.size} days (earliest=$earliest)")
                            chunkEndDate = earliest.minusDays(1)
                        } else {
                            Log.w(TAG, "[$crypto/$fiat] Backfill chunk: no data returned, stopping")
                            break
                        }

                        delay(RATE_LIMIT_DELAY_MS)
                    }
                }

                syncedCount++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error syncing prices for ${holding.crypto}/${holding.fiat}", e)
            }
        }

        return syncedCount
    }

    /** [since]: the earliest start of the extra pairs for this pair, null when there are none. */
    internal data class PairToSync(val crypto: String, val fiat: String, val since: LocalDate?)

    private suspend fun insertPrices(crypto: String, fiat: String, prices: List<Pair<LocalDate, java.math.BigDecimal>>) {
        val entities = prices.map { (date, price) ->
            DailyPriceEntity(
                crypto = crypto,
                fiat = fiat,
                dateEpochDay = date.toEpochDay(),
                price = price
            )
        }
        dailyPriceDao.insertPrices(entities)
    }
}
