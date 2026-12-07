package com.accbot.dca.data.local

import com.accbot.dca.domain.model.DcaFrequency
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.PlanType
import com.accbot.dca.domain.model.canBuy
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
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class SellOnlyPlanSchedulingTest {

    private lateinit var db: DcaDatabase
    private val past = Instant.now().minusSeconds(3600)

    @Before fun setUp() { db = buildInMemoryDb() }
    @After fun tearDown() = db.close()

    private fun plan(type: PlanType, next: Instant? = past) = DcaPlanEntity(
        exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK", amount = BigDecimal("100"),
        frequency = DcaFrequency.DAILY, isEnabled = true, nextExecutionAt = next, planType = type
    )

    @Test fun sellOnlyPlanIsNotReturnedAsEnabled() = runTest {
        val sellId = db.dcaPlanDao().insertPlan(plan(PlanType.SELL_ONLY))
        val dcaId = db.dcaPlanDao().insertPlan(plan(PlanType.DCA))
        assertEquals(listOf(dcaId), db.dcaPlanDao().getEnabledPlans().map { it.id })
        assertFalse(sellId in db.dcaPlanDao().getEnabledPlans().map { it.id })
    }

    @Test fun sellOnlyPlanDoesNotAffectEarliestExecution() = runTest {
        db.dcaPlanDao().insertPlan(plan(PlanType.SELL_ONLY))
        assertNull(db.dcaPlanDao().getEarliestNextExecution())
    }

    @Test fun earliestExecutionIgnoresSellOnlyButKeepsDca() = runTest {
        val later = Instant.now().plusSeconds(7200)
        db.dcaPlanDao().insertPlan(plan(PlanType.SELL_ONLY))
        db.dcaPlanDao().insertPlan(plan(PlanType.DCA, next = later))
        assertEquals(later.toEpochMilli(), db.dcaPlanDao().getEarliestNextExecution()!!.let { it })
    }

    @Test fun canBuyOnlyForDca() {
        assertTrue(plan(PlanType.DCA).canBuy())
        assertFalse(plan(PlanType.SELL_ONLY).canBuy())
        assertTrue(PlanType.DCA.canBuy())
        assertFalse(PlanType.SELL_ONLY.canBuy())
    }
}
