package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaPlanEntity
import com.accbot.dca.domain.util.CronUtils

/**
 * Pure guard-rails that bound how often a single DCA plan can place orders, independent of
 * the root cause. Two layers:
 *  - [shouldRetryAfterConfirmedFailure] caps the 5-minute network-retry loop.
 *  - [isRunaway] is a circuit breaker: if a plan has bought far more than its schedule
 *    allows in the last 24h, something is wrong and the plan should be auto-disabled.
 */
object BuySafetyPolicy {

    /** Max times a single slot will retry in 5-minute steps before giving up to the next interval. */
    const val MAX_NETWORK_RETRIES = 3

    /** A plan may legitimately buy up to this multiple of its expected daily count (catch-up). */
    const val RUNAWAY_FACTOR = 2

    fun shouldRetryAfterConfirmedFailure(currentRetryCount: Int): Boolean =
        currentRetryCount < MAX_NETWORK_RETRIES

    fun expectedBuysPerDay(intervalMinutes: Long): Int {
        if (intervalMinutes <= 0) return 1
        return (MINUTES_PER_DAY / intervalMinutes).coerceAtLeast(1).toInt()
    }

    /** Best-effort minutes between executions; shared by the worker and the manual buy check. */
    fun effectiveIntervalMinutes(plan: DcaPlanEntity): Long =
        if (plan.cronExpression != null) {
            CronUtils.getIntervalMinutesEstimate(plan.cronExpression) ?: 1440L
        } else {
            plan.frequency.intervalMinutes
        }

    fun isRunaway(buysLast24h: Int, expectedBuysPerDay: Int): Boolean {
        val cap = maxOf(expectedBuysPerDay * RUNAWAY_FACTOR, expectedBuysPerDay + 2)
        return buysLast24h > cap
    }

    /**
     * True when a manual "Buy now" should ask for an explicit confirmation: the buy about to
     * be placed would cross the normal runaway limit. The worker skips an UNCONFIRMED manual
     * buy only at `isRunaway(all, expected + 1)`, i.e. one buy later, so the UI deliberately
     * asks one buy earlier than the worker would refuse (the thresholds are NOT identical).
     * Counts every exchange buy of the plan in the last 24h (scheduled and manual, not
     * hand-entered rows).
     */
    fun manualBuyNeedsConfirmation(buysLast24h: Int, expectedBuysPerDay: Int): Boolean =
        isRunaway(buysLast24h + 1, expectedBuysPerDay + 1)

    /**
     * Decides whether the worker may place the next buy of a plan.
     *
     * @param isAutomatic scheduled run or catch-up of missed scheduled buys
     * @param tokenAccepted manual runs only: null = no confirmation token, true = the token was
     *   consumed just now (first use), false = the token was already used (replayed job)
     * @param scheduledBuys24h completed scheduled exchange buys of the plan in the last 24h
     * @param allBuys24h completed exchange buys of the plan in the last 24h (scheduled + manual)
     * @param repeatCount extra allowance on top of [expectedPerDay]: 0 for a scheduled run,
     *   the catch-up count for catch-up, the repeat count for a manual run
     */
    fun decide(
        isAutomatic: Boolean,
        tokenAccepted: Boolean?,
        scheduledBuys24h: Int,
        allBuys24h: Int,
        expectedPerDay: Int,
        repeatCount: Int
    ): BuyGate {
        if (isAutomatic) {
            return if (isRunaway(scheduledBuys24h, expectedPerDay + repeatCount)) {
                BuyGate.DISABLE_PLAN
            } else {
                BuyGate.PROCEED
            }
        }
        return when (tokenAccepted) {
            true -> BuyGate.PROCEED
            false -> BuyGate.SKIP_SILENTLY
            null -> if (isRunaway(allBuys24h, expectedPerDay + repeatCount)) {
                BuyGate.SKIP_AND_NOTIFY
            } else {
                BuyGate.PROCEED
            }
        }
    }

    private const val MINUTES_PER_DAY = 1440L
}

/** Outcome of [BuySafetyPolicy.decide] for one planned buy. */
enum class BuyGate {
    /** Place the buy. */
    PROCEED,
    /** Do nothing: the confirmation was already used (replayed job). No notification. */
    SKIP_SILENTLY,
    /** Manual buy over the limit without confirmation: skip and tell the user; plan stays on. */
    SKIP_AND_NOTIFY,
    /** Scheduled buys ran away: pause the plan and tell the user. */
    DISABLE_PLAN
}
