package com.accbot.dca.data.local

import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.PurchaseTrigger
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

/**
 * Runs the raw breaker queries against a real (in-memory) schema - the `trigger` column is an
 * SQL keyword, so a missing quote would only show up here.
 */
@RunWith(RobolectricTestRunner::class)
class TransactionDaoBuyCountTest {

    private lateinit var db: DcaDatabase
    private val now = Instant.now()
    private val since = now.minus(Duration.ofHours(24))
    private var orderSeq = 0

    @Before fun setUp() { db = buildInMemoryDb() }
    @After fun tearDown() = db.close()

    private suspend fun buy(
        fiat: String,
        trigger: PurchaseTrigger = PurchaseTrigger.SCHEDULED,
        isManualEntry: Boolean = false,
        status: TransactionStatus = TransactionStatus.COMPLETED,
        planId: Long = PLAN,
        side: TransactionSide = TransactionSide.BUY,
        executedAt: Instant = now.minus(Duration.ofHours(1))
    ) = db.transactionDao().insertTransaction(
        TransactionEntity(
            planId = planId, exchange = Exchange.COINMATE, connectionId = 1,
            crypto = "BTC", fiat = "CZK", fiatAmount = BigDecimal(fiat),
            cryptoAmount = BigDecimal("0.00003"), price = BigDecimal("1500000"),
            fee = BigDecimal("0.17"), status = status, side = side,
            exchangeOrderId = "o${orderSeq++}", executedAt = executedAt,
            trigger = trigger, isManualEntry = isManualEntry
        )
    )

    private suspend fun seedBriefScenario() {
        buy("100.10")
        buy("100.20")
        buy("50.30", trigger = PurchaseTrigger.MANUAL)
        buy("60.40", trigger = PurchaseTrigger.MANUAL)
        buy("70.50", trigger = PurchaseTrigger.MANUAL)
        buy("999", isManualEntry = true)
        buy("888", status = TransactionStatus.FAILED)
    }

    @Test
    fun `breaker counts split scheduled, exchange and manual-entry buys`() = runTest {
        seedBriefScenario()
        val dao = db.transactionDao()

        assertEquals(2, dao.countCompletedScheduledBuysSinceSync(PLAN, since))
        assertEquals(5, dao.countCompletedBuysSinceSync(PLAN, since))
        assertEquals(5, dao.countCompletedBuysSince(PLAN, since))
        assertEquals(0, BigDecimal("381.50").compareTo(dao.sumCompletedBuysFiatSince(PLAN, since)))
    }

    @Test
    fun `counts ignore other plans, older buys and sells`() = runTest {
        seedBriefScenario()
        buy("1", planId = OTHER_PLAN)
        buy("1", executedAt = since.minusSeconds(1))
        buy("1", trigger = PurchaseTrigger.MANUAL, executedAt = since.minusSeconds(1))
        buy("1", side = TransactionSide.SELL)
        val dao = db.transactionDao()

        assertEquals(2, dao.countCompletedScheduledBuysSinceSync(PLAN, since))
        assertEquals(5, dao.countCompletedBuysSinceSync(PLAN, since))
        assertEquals(5, dao.countCompletedBuysSince(PLAN, since))
        assertEquals(0, BigDecimal("381.50").compareTo(dao.sumCompletedBuysFiatSince(PLAN, since)))
    }

    @Test
    fun `fiat sum is null when there are no buys`() = runTest {
        assertNull(db.transactionDao().sumCompletedBuysFiatSince(PLAN, since))
        assertEquals(0, db.transactionDao().countCompletedBuysSince(PLAN, since))
    }

    @Test
    fun `latest confirmed purchase ignores a newer manual entry`() = runTest {
        val realId = buy("100", executedAt = now.minus(Duration.ofDays(3)))
        buy("999", isManualEntry = true, executedAt = now.minus(Duration.ofDays(1)))

        val latest = db.transactionDao().observeLatestConfirmedPurchasePerPlan().first()

        assertEquals(listOf(realId), latest.map { it.id })
    }

    @Test
    fun `plan with only a manual entry has no latest confirmed purchase`() = runTest {
        buy("999", isManualEntry = true)

        assertEquals(emptyList<TransactionEntity>(), db.transactionDao().observeLatestConfirmedPurchasePerPlan().first())
    }

    @Test
    fun `deleting closed transactions of a plan keeps manual entries`() = runTest {
        val manualId = buy("999", isManualEntry = true)
        val closedId = buy("100")
        val pendingId = buy("50", status = TransactionStatus.PENDING)
        val otherPlanId = buy("1", planId = OTHER_PLAN)

        val deleted = db.transactionDao().deleteClosedTransactionsByPlanId(PLAN)

        assertEquals(1, deleted)
        val remaining = mutableSetOf<Long>()
        db.query("SELECT id FROM transactions", null).use { c ->
            while (c.moveToNext()) remaining.add(c.getLong(0))
        }
        assertEquals(setOf(manualId, pendingId, otherPlanId), remaining)
        assertEquals(false, closedId in remaining)
    }

    private companion object {
        const val PLAN = 7L
        const val OTHER_PLAN = 8L
    }
}
