package com.accbot.dca.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class SellAvailabilityTest {

    private val held = BigDecimal("0.5")

    @Test
    fun `plan without allowed sells has no sell button`() {
        assertNull(sellAvailability(false, true, true, true, held))
        assertNull(sellAvailability(false, false, false, false, BigDecimal.ZERO))
    }

    @Test
    fun `missing credentials wins over everything else`() {
        assertEquals(
            SellAvailability.MissingCredentials,
            sellAvailability(true, false, false, false, BigDecimal.ZERO)
        )
    }

    @Test
    fun `unsupported exchange is checked before trading switch`() {
        assertEquals(
            SellAvailability.ExchangeUnsupported,
            sellAvailability(true, false, true, false, BigDecimal.ZERO)
        )
    }

    @Test
    fun `trading disabled is checked before holdings`() {
        assertEquals(
            SellAvailability.TradingDisabled,
            sellAvailability(true, false, true, true, BigDecimal.ZERO)
        )
    }

    @Test
    fun `no holdings when everything else is fine`() {
        assertEquals(
            SellAvailability.NoHoldings,
            sellAvailability(true, true, true, true, BigDecimal.ZERO)
        )
    }

    @Test
    fun `available when everything is fine`() {
        assertEquals(
            SellAvailability.Available,
            sellAvailability(true, true, true, true, held)
        )
    }

    @Test
    fun `saving plan with sells enables global trading and keeps flag`() {
        var tradingEnabled = false
        val allowSells = resolveAllowSellsOnSave(true) { tradingEnabled = true }
        assertTrue(allowSells)
        assertTrue(tradingEnabled)
    }

    @Test
    fun `saving plan without sells does not touch global trading`() {
        var called = false
        val allowSells = resolveAllowSellsOnSave(false) { called = true }
        assertEquals(false, allowSells)
        assertEquals(false, called)
    }
}
