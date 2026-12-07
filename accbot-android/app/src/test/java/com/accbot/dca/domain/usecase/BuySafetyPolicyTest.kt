package com.accbot.dca.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-logic guards that bound how often a single plan can fire. No Android deps.
 */
class BuySafetyPolicyTest {

    @Test
    fun `retries soon while under the network-retry cap`() {
        assertTrue(BuySafetyPolicy.shouldRetryAfterConfirmedFailure(0))
        assertTrue(BuySafetyPolicy.shouldRetryAfterConfirmedFailure(1))
        assertTrue(BuySafetyPolicy.shouldRetryAfterConfirmedFailure(2))
    }

    @Test
    fun `stops the 5-minute retry loop once the cap is reached`() {
        assertFalse(BuySafetyPolicy.shouldRetryAfterConfirmedFailure(BuySafetyPolicy.MAX_NETWORK_RETRIES))
        assertFalse(BuySafetyPolicy.shouldRetryAfterConfirmedFailure(99))
    }

    @Test
    fun `circuit breaker flags a plan that bought far more than expected`() {
        // incident: every-8h plan (3/day) executed 53 times in under 2h
        assertTrue(BuySafetyPolicy.isRunaway(buysLast24h = 53, expectedBuysPerDay = 3))
    }

    @Test
    fun `circuit breaker tolerates normal cadence and modest catch-up`() {
        assertFalse(BuySafetyPolicy.isRunaway(buysLast24h = 3, expectedBuysPerDay = 3))
        assertFalse(BuySafetyPolicy.isRunaway(buysLast24h = 6, expectedBuysPerDay = 3))
    }

    @Test
    fun `circuit breaker trips just above twice the expected daily count`() {
        assertTrue(BuySafetyPolicy.isRunaway(buysLast24h = 7, expectedBuysPerDay = 3))
    }

    @Test
    fun `expected buys per day derived from interval minutes`() {
        assertEquals(3, BuySafetyPolicy.expectedBuysPerDay(480))   // every 8h
        assertEquals(1, BuySafetyPolicy.expectedBuysPerDay(1440))  // daily
        assertEquals(1, BuySafetyPolicy.expectedBuysPerDay(0))     // guard against div-by-zero
    }

    // --- Manual "Buy now" confirmation threshold (UI side) ---

    @Test
    fun `manual buy needs confirmation once the next buy would cross the limit`() {
        assertTrue(BuySafetyPolicy.manualBuyNeedsConfirmation(buysLast24h = 4, expectedBuysPerDay = 1))
        assertFalse(BuySafetyPolicy.manualBuyNeedsConfirmation(buysLast24h = 3, expectedBuysPerDay = 1))
        assertFalse(BuySafetyPolicy.manualBuyNeedsConfirmation(buysLast24h = 9, expectedBuysPerDay = 6))
        assertTrue(BuySafetyPolicy.manualBuyNeedsConfirmation(buysLast24h = 15, expectedBuysPerDay = 6))
    }

    // --- Worker gate: decide() ---

    @Test
    fun `automatic run counts only scheduled buys - manual buys never pause the plan`() {
        // incident guard: 5 manual buys today on a daily plan must not disable the next scheduled buy
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = null,
            scheduledBuys24h = 0, allBuys24h = 5, expectedPerDay = 1, repeatCount = 0
        ))
    }

    @Test
    fun `automatic run disables the plan when scheduled buys run away`() {
        assertEquals(BuyGate.DISABLE_PLAN, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = null,
            scheduledBuys24h = 7, allBuys24h = 7, expectedPerDay = 3, repeatCount = 0
        ))
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = null,
            scheduledBuys24h = 6, allBuys24h = 6, expectedPerDay = 3, repeatCount = 0
        ))
    }

    @Test
    fun `catch-up gets the repeat-count allowance on scheduled buys`() {
        // expected 3 + repeat 2 = 5 -> cap max(10, 7) = 10
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = null,
            scheduledBuys24h = 10, allBuys24h = 10, expectedPerDay = 3, repeatCount = 2
        ))
        assertEquals(BuyGate.DISABLE_PLAN, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = null,
            scheduledBuys24h = 11, allBuys24h = 11, expectedPerDay = 3, repeatCount = 2
        ))
    }

    @Test
    fun `automatic run ignores any confirmation token`() {
        assertEquals(BuyGate.DISABLE_PLAN, BuySafetyPolicy.decide(
            isAutomatic = true, tokenAccepted = true,
            scheduledBuys24h = 50, allBuys24h = 50, expectedPerDay = 1, repeatCount = 0
        ))
    }

    @Test
    fun `confirmed manual buy above the limit proceeds`() {
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = true,
            scheduledBuys24h = 50, allBuys24h = 50, expectedPerDay = 1, repeatCount = 1
        ))
    }

    @Test
    fun `replayed confirmation token skips silently even under the limit`() {
        assertEquals(BuyGate.SKIP_SILENTLY, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = false,
            scheduledBuys24h = 0, allBuys24h = 0, expectedPerDay = 1, repeatCount = 1
        ))
        assertEquals(BuyGate.SKIP_SILENTLY, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = false,
            scheduledBuys24h = 50, allBuys24h = 50, expectedPerDay = 1, repeatCount = 1
        ))
    }

    @Test
    fun `unconfirmed manual buy above the limit is skipped with a notice, never disables the plan`() {
        // expected 1 + repeat 1 = 2 -> cap max(4, 4) = 4, counted over all exchange buys
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = null,
            scheduledBuys24h = 0, allBuys24h = 4, expectedPerDay = 1, repeatCount = 1
        ))
        assertEquals(BuyGate.SKIP_AND_NOTIFY, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = null,
            scheduledBuys24h = 0, allBuys24h = 5, expectedPerDay = 1, repeatCount = 1
        ))
        assertEquals(BuyGate.SKIP_AND_NOTIFY, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = null,
            scheduledBuys24h = 50, allBuys24h = 50, expectedPerDay = 1, repeatCount = 1
        ))
    }

    @Test
    fun `unconfirmed manual buy counts all exchange buys, not just scheduled`() {
        assertEquals(BuyGate.PROCEED, BuySafetyPolicy.decide(
            isAutomatic = false, tokenAccepted = null,
            scheduledBuys24h = 99, allBuys24h = 0, expectedPerDay = 1, repeatCount = 1
        ))
    }
}
