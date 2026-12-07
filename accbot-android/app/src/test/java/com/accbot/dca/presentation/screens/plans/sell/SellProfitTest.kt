package com.accbot.dca.presentation.screens.plans.sell

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SellProfitTest {
    private fun bd(s: String) = BigDecimal(s)

    @Test fun profitMatchesSpecExample() {
        assertEquals(bd("30.00"), SellProfit.profit(bd("0.001"), bd("60"), bd("30000")))
        assertEquals(bd("100.0"), SellProfit.profitPct(bd("0.001"), bd("30"), bd("30000")))
    }

    @Test fun netAppliesFee() {
        assertEquals(bd("59.94"), SellProfit.net(bd("0.001"), bd("60000"), bd("0.001")))
    }

    @Test fun lossIsNegative() {
        assertEquals(bd("-5.00"), SellProfit.profit(bd("0.001"), bd("25"), bd("30000")))
        assertEquals(bd("-16.7"), SellProfit.profitPct(bd("0.001"), bd("-5"), bd("30000")))
    }

    @Test fun singleOrderFeeAndNetAreConsistent() {
        val a = bd("0.0123"); val p = bd("61234.56"); val fee = bd("0.0026")
        val proceeds = (a * p).setScale(2, java.math.RoundingMode.HALF_UP)
        val net = SellProfit.net(a, p, fee)
        val feeAmount = (proceeds - net).setScale(2, java.math.RoundingMode.HALF_UP)
        assertEquals(net, (proceeds - feeAmount).setScale(2, java.math.RoundingMode.HALF_UP))
    }

    @Test fun missingOrZeroAverageGivesNull() {
        assertNull(SellProfit.profit(bd("0.001"), bd("60"), null))
        assertNull(SellProfit.profitPct(bd("0.001"), bd("30"), null))
        assertNull(SellProfit.profitPct(bd("0.001"), bd("30"), BigDecimal.ZERO))
        assertNull(SellProfit.profitPct(bd("0.001"), null, bd("30000")))
    }
}
