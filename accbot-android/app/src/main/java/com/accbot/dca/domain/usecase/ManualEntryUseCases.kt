package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.PurchaseTrigger
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.TransactionStatus
import java.math.BigDecimal
import java.time.Instant
import javax.inject.Inject

sealed interface ManualEntryError {
    data object NotTwoValues : ManualEntryError
    data object NotPositive : ManualEntryError
    data object FutureDate : ManualEntryError
    data object PlanNotFound : ManualEntryError
}

class ManualEntryException(val error: ManualEntryError) : Exception(error.toString())

private fun validate(values: ManualEntryValues, acquiredAt: Instant, now: Instant): ManualEntryError? = when {
    values.price.signum() <= 0 || values.cryptoAmount.signum() <= 0 || values.fiatAmount.signum() <= 0 ->
        ManualEntryError.NotPositive
    acquiredAt.isAfter(now) -> ManualEntryError.FutureDate
    else -> null
}

/** Records a user-entered BUY (opening position) with no exchange order behind it. */
class AddManualEntryUseCase @Inject constructor(private val database: DcaDatabase) {
    suspend operator fun invoke(
        planId: Long,
        values: ManualEntryValues,
        acquiredAt: Instant,
        now: Instant = Instant.now()
    ): Result<Long> {
        validate(values, acquiredAt, now)?.let { return Result.failure(ManualEntryException(it)) }
        val plan = database.dcaPlanDao().getPlanById(planId)
            ?: return Result.failure(ManualEntryException(ManualEntryError.PlanNotFound))
        return runCatching {
            database.transactionDao().insertTransaction(
                TransactionEntity(
                    planId = plan.id,
                    exchange = plan.exchange,
                    connectionId = plan.connectionId,
                    crypto = plan.crypto,
                    fiat = plan.fiat,
                    fiatAmount = values.fiatAmount,
                    cryptoAmount = values.cryptoAmount,
                    price = values.price,
                    fee = BigDecimal.ZERO,
                    feeAsset = plan.fiat,
                    status = TransactionStatus.COMPLETED,
                    exchangeOrderId = null,
                    executedAt = acquiredAt,
                    side = TransactionSide.BUY,
                    trigger = PurchaseTrigger.SCHEDULED,
                    isManualEntry = true
                )
            )
        }
    }
}

class UpdateManualEntryUseCase @Inject constructor(private val database: DcaDatabase) {
    suspend operator fun invoke(
        transactionId: Long,
        values: ManualEntryValues,
        acquiredAt: Instant,
        now: Instant = Instant.now()
    ): Result<Unit> {
        validate(values, acquiredAt, now)?.let { return Result.failure(ManualEntryException(it)) }
        val dao = database.transactionDao()
        val existing = dao.getTransactionById(transactionId)
        if (existing == null || !existing.isManualEntry) {
            return Result.failure(IllegalArgumentException("Not a manual entry: $transactionId"))
        }
        return runCatching {
            dao.updateTransaction(
                existing.copy(
                    fiatAmount = values.fiatAmount,
                    cryptoAmount = values.cryptoAmount,
                    price = values.price,
                    executedAt = acquiredAt
                )
            )
        }
    }
}

class DeleteManualEntryUseCase @Inject constructor(private val database: DcaDatabase) {
    suspend operator fun invoke(transactionId: Long): Result<Unit> {
        val dao = database.transactionDao()
        val existing = dao.getTransactionById(transactionId)
        if (existing == null || !existing.isManualEntry) {
            return Result.failure(IllegalArgumentException("Not a manual entry: $transactionId"))
        }
        return runCatching { dao.deleteClosedTransaction(transactionId) }
    }
}
