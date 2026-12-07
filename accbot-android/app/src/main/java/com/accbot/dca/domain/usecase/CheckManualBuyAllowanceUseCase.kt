package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaDatabase
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import javax.inject.Inject

/** Result of the pre-flight check for a manual "Buy now". */
data class ManualBuyCheck(
    val needsConfirmation: Boolean,
    val buysLast24h: Int,
    val spentLast24h: BigDecimal,
    val fiat: String
)

/**
 * Decides whether a manual buy of a plan must be explicitly confirmed because the plan
 * already bought a lot in the last 24h (see [BuySafetyPolicy.manualBuyNeedsConfirmation]).
 */
class CheckManualBuyAllowanceUseCase @Inject constructor(
    private val database: DcaDatabase
) {
    suspend operator fun invoke(planId: Long, now: Instant = Instant.now()): ManualBuyCheck {
        val plan = database.dcaPlanDao().getPlanById(planId)
            ?: return ManualBuyCheck(false, 0, BigDecimal.ZERO, "")
        val since = now.minus(Duration.ofHours(24))
        val dao = database.transactionDao()
        val count = dao.countCompletedBuysSince(planId, since)
        val spent = (dao.sumCompletedBuysFiatSince(planId, since) ?: BigDecimal.ZERO)
            .setScale(2, RoundingMode.HALF_UP)
        val expected = BuySafetyPolicy.expectedBuysPerDay(BuySafetyPolicy.effectiveIntervalMinutes(plan))
        return ManualBuyCheck(
            needsConfirmation = BuySafetyPolicy.manualBuyNeedsConfirmation(count, expected),
            buysLast24h = count,
            spentLast24h = spent,
            fiat = plan.fiat
        )
    }
}
