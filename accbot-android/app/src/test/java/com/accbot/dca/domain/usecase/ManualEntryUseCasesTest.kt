package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.DcaPlanEntity
import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.DcaFrequency
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ManualEntryUseCasesTest {
    private lateinit var db: DcaDatabase
    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val acquired = Instant.parse("2026-01-01T00:00:00Z")
    private val values = ManualEntryValues(BigDecimal("2000000"), BigDecimal("0.5"), BigDecimal("1000000"))

    @Before fun setUp() { db = buildInMemoryDb() }
    @After fun tearDown() = db.close()

    private suspend fun plan(): Long = db.dcaPlanDao().insertPlan(
        DcaPlanEntity(
            exchange = Exchange.COINMATE, connectionId = 7L, crypto = "BTC", fiat = "CZK",
            amount = BigDecimal("1000"), frequency = DcaFrequency.DAILY
        )
    )

    private suspend fun regularTx(planId: Long): Long = db.transactionDao().insertTransaction(
        TransactionEntity(
            planId = planId, exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK",
            fiatAmount = BigDecimal("100"), cryptoAmount = BigDecimal("0.001"), price = BigDecimal("100000"),
            fee = BigDecimal.ZERO, status = TransactionStatus.COMPLETED, exchangeOrderId = "abc"
        )
    )

    @Test
    fun `add stores manual entry and feeds cost basis`() = runTest {
        val planId = plan()
        val id = AddManualEntryUseCase(db)(planId, values, acquired, now).getOrThrow()
        val tx = db.transactionDao().getTransactionById(id)!!
        assertTrue(tx.isManualEntry)
        assertNull(tx.exchangeOrderId)
        assertEquals(TransactionStatus.COMPLETED, tx.status)
        assertEquals(TransactionSide.BUY, tx.side)
        assertEquals(7L, tx.connectionId)
        assertEquals(acquired, tx.executedAt)
        assertEquals(0, BigDecimal.ZERO.compareTo(tx.fee))
        val inv = CalculatePlanCostBasisUseCase(db)(planId)
        assertEquals(0, BigDecimal("0.5").compareTo(inv.available))
        assertEquals(0, BigDecimal("2000000").compareTo(inv.weightedAvgPrice))
    }

    @Test
    fun `add rejects future date`() = runTest {
        val planId = plan()
        val r = AddManualEntryUseCase(db)(planId, values, now.plusSeconds(60), now)
        assertEquals(ManualEntryError.FutureDate, (r.exceptionOrNull() as ManualEntryException).error)
        assertTrue(db.transactionDao().getTransactionsByPlanSync(planId).isEmpty())
    }

    @Test
    fun `add rejects missing plan and non positive values`() = runTest {
        val r = AddManualEntryUseCase(db)(999L, values, acquired, now)
        assertEquals(ManualEntryError.PlanNotFound, (r.exceptionOrNull() as ManualEntryException).error)
        val planId = plan()
        val bad = values.copy(cryptoAmount = BigDecimal.ZERO)
        val r2 = AddManualEntryUseCase(db)(planId, bad, acquired, now)
        assertEquals(ManualEntryError.NotPositive, (r2.exceptionOrNull() as ManualEntryException).error)
    }

    @Test
    fun `update changes manual entry`() = runTest {
        val planId = plan()
        val id = AddManualEntryUseCase(db)(planId, values, acquired, now).getOrThrow()
        val newValues = ManualEntryValues(BigDecimal("1000000"), BigDecimal("1"), BigDecimal("1000000"))
        val newDate = Instant.parse("2026-02-01T00:00:00Z")
        assertTrue(UpdateManualEntryUseCase(db)(id, newValues, newDate, now).isSuccess)
        val tx = db.transactionDao().getTransactionById(id)!!
        assertEquals(0, BigDecimal.ONE.compareTo(tx.cryptoAmount))
        assertEquals(newDate, tx.executedAt)
        assertTrue(tx.isManualEntry)
    }

    @Test
    fun `update and delete refuse regular and missing transactions`() = runTest {
        val planId = plan()
        val id = regularTx(planId)
        assertTrue(UpdateManualEntryUseCase(db)(id, values, acquired, now).isFailure)
        assertTrue(DeleteManualEntryUseCase(db)(id).isFailure)
        assertNotNull(db.transactionDao().getTransactionById(id))
        assertEquals(0, BigDecimal("0.001").compareTo(db.transactionDao().getTransactionById(id)!!.cryptoAmount))
        assertTrue(UpdateManualEntryUseCase(db)(12345L, values, acquired, now).isFailure)
        assertTrue(DeleteManualEntryUseCase(db)(12345L).isFailure)
    }

    @Test
    fun `delete removes manual entry`() = runTest {
        val planId = plan()
        val id = AddManualEntryUseCase(db)(planId, values, acquired, now).getOrThrow()
        assertTrue(DeleteManualEntryUseCase(db)(id).isSuccess)
        assertNull(db.transactionDao().getTransactionById(id))
        assertFalse(db.transactionDao().getManualEntriesForPlan(planId).any { it.id == id })
    }

    @Test
    fun `manual entries query returns only manual rows`() = runTest {
        val planId = plan()
        regularTx(planId)
        val id = AddManualEntryUseCase(db)(planId, values, acquired, now).getOrThrow()
        assertEquals(listOf(id), db.transactionDao().getManualEntriesForPlan(planId).map { it.id })
    }
}
