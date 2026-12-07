package com.accbot.dca.domain.usecase

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.ExchangeConnectionEntity
import com.accbot.dca.data.local.UserPreferences
import com.accbot.dca.domain.model.DcaFrequency
import com.accbot.dca.domain.model.DcaStrategy
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.PlanType
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class CreateSellOnlyPlanTest {
    private lateinit var db: DcaDatabase
    private lateinit var useCase: CreateDcaPlanUseCase

    @Before fun setUp() {
        db = buildInMemoryDb()
        val context = ApplicationProvider.getApplicationContext<Context>()
        useCase = CreateDcaPlanUseCase(db.dcaPlanDao(), db.exchangeConnectionDao(), UserPreferences(context))
    }

    @After fun tearDown() = db.close()

    @Test fun sellOnlyPlanIsStoredDisabledWithoutSchedule() = runTest {
        val connectionId = db.exchangeConnectionDao().insert(ExchangeConnectionEntity(exchange = Exchange.COINMATE))
        val id = useCase.execute(
            exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK",
            amount = BigDecimal("500"), frequency = DcaFrequency.WEEKLY, cronExpression = "0 0 * * *",
            strategy = DcaStrategy.Classic, withdrawalEnabled = true, withdrawalAddress = "addr",
            connectionId = connectionId, planType = PlanType.SELL_ONLY
        )
        val plan = db.dcaPlanDao().getPlanById(id)!!
        assertEquals(PlanType.SELL_ONLY, plan.planType)
        assertEquals(0, BigDecimal.ZERO.compareTo(plan.amount))
        assertEquals(DcaFrequency.DAILY, plan.frequency)
        assertNull(plan.cronExpression)
        assertFalse(plan.isEnabled)
        assertNull(plan.nextExecutionAt)
        assertTrue(plan.allowSells)
        assertFalse(plan.withdrawalEnabled)
        assertNull(plan.withdrawalAddress)
    }

    @Test fun dcaPlanStaysEnabledAndScheduled() = runTest {
        val connectionId = db.exchangeConnectionDao().insert(ExchangeConnectionEntity(exchange = Exchange.COINMATE))
        val id = useCase.execute(
            exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK",
            amount = BigDecimal("500"), frequency = DcaFrequency.DAILY, cronExpression = null,
            strategy = DcaStrategy.Classic, connectionId = connectionId
        )
        val plan = db.dcaPlanDao().getPlanById(id)!!
        assertEquals(PlanType.DCA, plan.planType)
        assertTrue(plan.isEnabled)
    }
}
