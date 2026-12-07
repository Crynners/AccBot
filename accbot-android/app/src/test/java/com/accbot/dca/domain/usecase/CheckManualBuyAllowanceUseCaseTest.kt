package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.DcaPlanEntity
import com.accbot.dca.data.local.ExchangeConnectionEntity
import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.DcaFrequency
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class CheckManualBuyAllowanceUseCaseTest {
    private lateinit var db: DcaDatabase
    private lateinit var useCase: CheckManualBuyAllowanceUseCase
    private val now = Instant.parse("2026-12-07T12:00:00Z")
    private var planId = 0L
    private var connectionId = 0L

    @Before
    fun setUp() = runTest {
        db = buildInMemoryDb()
        useCase = CheckManualBuyAllowanceUseCase(db)
        connectionId = db.exchangeConnectionDao().insert(ExchangeConnectionEntity(exchange = Exchange.COINMATE))
        planId = db.dcaPlanDao().insertPlan(
            DcaPlanEntity(
                exchange = Exchange.COINMATE, connectionId = connectionId, crypto = "BTC", fiat = "CZK",
                amount = BigDecimal("100"), frequency = DcaFrequency.DAILY,
                nextExecutionAt = now.plusSeconds(3600)
            )
        )
    }

    @After
    fun tearDown() = db.close()

    private suspend fun buy(hoursAgo: Long, fiat: String = "100", manual: Boolean = false) {
        db.transactionDao().insertTransaction(
            TransactionEntity(
                planId = planId, exchange = Exchange.COINMATE, connectionId = connectionId,
                crypto = "BTC", fiat = "CZK", fiatAmount = BigDecimal(fiat),
                cryptoAmount = BigDecimal("0.001"), price = BigDecimal("1000000"), fee = BigDecimal.ZERO,
                status = TransactionStatus.COMPLETED,
                executedAt = now.minusSeconds(hoursAgo * 3600), isManualEntry = manual
            )
        )
    }

    @Test
    fun `three buys on a daily plan do not need confirmation and manual entries are ignored`() = runTest {
        buy(1); buy(2); buy(3); buy(4, manual = true)

        val check = useCase(planId, now)

        assertFalse(check.needsConfirmation)
        assertEquals(3, check.buysLast24h)
    }

    @Test
    fun `four buys need confirmation and spent is summed`() = runTest {
        buy(1, "100"); buy(2, "100"); buy(3, "50.5"); buy(4, "100")

        val check = useCase(planId, now)

        assertTrue(check.needsConfirmation)
        assertEquals(4, check.buysLast24h)
        assertEquals(0, BigDecimal("350.50").compareTo(check.spentLast24h))
        assertEquals("CZK", check.fiat)
    }

    @Test
    fun `buys older than 24 hours are not counted`() = runTest {
        buy(1); buy(2); buy(3); buy(30); buy(48)

        val check = useCase(planId, now)

        assertFalse(check.needsConfirmation)
        assertEquals(3, check.buysLast24h)
    }
}
