package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaPlanDao
import com.accbot.dca.data.local.TransactionDao
import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.exchange.ExchangeApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import com.accbot.dca.domain.model.TransactionSide
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/** Which part of the exchange history an API import fetches. */
sealed interface ImportRange {
    /** Trades after the plan's last recorded purchase; the whole history when it has none. */
    data object SinceLastPurchase : ImportRange
    /** Trades from [millis] (epoch milliseconds) on. */
    data class SinceDate(val millis: Long) : ImportRange
    data object AllHistory : ImportRange
}

/**
 * Default import range for a plan: everything when it has no filled buy; from the manual entry's
 * date when that entry is the newest filled buy; otherwise since the last purchase.
 */
fun defaultImportRange(transactions: List<TransactionEntity>): ImportRange {
    val newest = transactions
        .filter { it.side == TransactionSide.BUY && it.status.hasFilledPortion }
        .maxByOrNull { it.executedAt }
        ?: return ImportRange.AllHistory
    return if (newest.isManualEntry) ImportRange.SinceDate(newest.executedAt.toEpochMilli())
    else ImportRange.SinceLastPurchase
}

sealed class ApiImportResultState {
    data class Success(val imported: Int, val skipped: Int) : ApiImportResultState()
    data class Error(val message: String) : ApiImportResultState()
}

sealed class ApiImportProgress {
    data class Fetching(val page: Int, val totalFetched: Int) : ApiImportProgress()
    data class Deduplicating(val count: Int) : ApiImportProgress()
    data class Importing(val newCount: Int) : ApiImportProgress()
    data class Complete(val imported: Int, val skipped: Int) : ApiImportProgress()
    data class Error(val message: String) : ApiImportProgress()
}

class ImportTradeHistoryUseCase @Inject constructor(
    private val transactionDao: TransactionDao,
    private val dcaPlanDao: DcaPlanDao
) {
    /** Execution time of the plan's latest buy that has fills, or null when there is none. */
    suspend fun lastPurchaseAt(planId: Long): Instant? =
        transactionDao.getTransactionsByPlanSync(planId)
            .filter { it.side == TransactionSide.BUY && it.status.hasFilledPortion }
            .maxOfOrNull { it.executedAt }

    /** The `sinceDate` to pass to [importFromApi] for [range]; null fetches the whole history. */
    suspend fun sinceDateFor(range: ImportRange, planId: Long): Instant? = when (range) {
        ImportRange.AllHistory -> null
        is ImportRange.SinceDate -> Instant.ofEpochMilli(range.millis)
        // Fills of the last purchase can carry their own trade IDs (Binance, Coinbase), so
        // they would not match the stored order ID; skip a short margin after it instead.
        ImportRange.SinceLastPurchase -> lastPurchaseAt(planId)?.plus(LAST_PURCHASE_MARGIN)
    }

    fun importFromApi(
        api: ExchangeApi,
        planId: Long,
        crypto: String,
        fiat: String,
        exchange: Exchange,
        sinceDate: Instant? = null
    ): Flow<ApiImportProgress> = flow {
        try {
            // Fetch all pages – from sinceDate if provided, otherwise from the beginning.
            // Deduplication by exchangeOrderId prevents duplicates, so there's no need
            // for a timestamp cursor which can skip historical trades when the only
            // existing transactions are from auto-buy (not from a prior API import).
            val allTrades = mutableListOf<com.accbot.dca.domain.model.HistoricalTrade>()
            var cursor: Instant? = sinceDate
            var page = 0
            val maxPages = 10_000  // Safety cap only; pagination stops naturally via hasMore

            do {
                page++
                emit(ApiImportProgress.Fetching(page, allTrades.size))

                val result = api.getTradeHistory(
                    crypto = crypto,
                    fiat = fiat,
                    sinceTimestamp = cursor,
                    limit = 100
                )

                // Filter to BUY trades only
                val buyTrades = result.trades.filter { it.side == "BUY" }
                allTrades.addAll(buyTrades)

                // Update cursor to the latest trade timestamp for next page
                if (result.trades.isNotEmpty()) {
                    cursor = result.trades.maxOf { it.timestamp }
                }

                if (!result.hasMore || page >= maxPages) break
            } while (true)

            // Filter by sinceDate if provided
            if (sinceDate != null) {
                allTrades.removeAll { it.timestamp.isBefore(sinceDate) }
            }

            if (allTrades.isEmpty()) {
                emit(ApiImportProgress.Complete(imported = 0, skipped = 0))
                return@flow
            }

            // Dedup via existing exchangeOrderIds
            emit(ApiImportProgress.Deduplicating(allTrades.size))
            val existingOrderIds = transactionDao.getExchangeOrderIdsByPlan(planId).toSet()
            val newTrades = allTrades.filter { it.orderId !in existingOrderIds }

            if (newTrades.isEmpty()) {
                emit(ApiImportProgress.Complete(imported = 0, skipped = allTrades.size))
                return@flow
            }

            emit(ApiImportProgress.Importing(newTrades.size))

            // Resolve the plan's connectionId so imported rows are attributed to the right
            // account. Leaving it null breaks per-connection aggregation and backup-restore
            // dedup (which keys on (orderId, connectionId)). Use the suspend DAO variant -
            // the flow runs on the caller's (main) thread and a blocking Room query there
            // throws "cannot access database on the main thread".
            // Mirror MIGRATION_21_22: only attribute a real connection (> 0); leave null
            // for plans without one, so fresh imports and the backfill stay consistent.
            val connectionId = dcaPlanDao.getPlanById(planId)?.connectionId?.takeIf { it > 0 }

            // Map to TransactionEntity and batch insert
            val entities = newTrades.map { trade ->
                TransactionEntity(
                    planId = planId,
                    exchange = exchange,
                    connectionId = connectionId,
                    crypto = trade.crypto,
                    fiat = trade.fiat,
                    fiatAmount = trade.fiatAmount,
                    cryptoAmount = trade.cryptoAmount,
                    price = trade.price,
                    fee = trade.fee,
                    feeAsset = trade.feeAsset,
                    status = TransactionStatus.COMPLETED,
                    exchangeOrderId = trade.orderId,
                    executedAt = trade.timestamp
                )
            }

            transactionDao.insertTransactions(entities)

            emit(ApiImportProgress.Complete(
                imported = newTrades.size,
                skipped = allTrades.size - newTrades.size
            ))
        } catch (e: Exception) {
            emit(ApiImportProgress.Error(e.message ?: "Import failed"))
        }
    }

    companion object {
        /** Trades this close after the last recorded purchase are treated as part of it. */
        val LAST_PURCHASE_MARGIN: Duration = Duration.ofMinutes(5)
    }
}
