package com.accbot.dca.presentation.screens.plans.sell

import java.math.BigDecimal
import java.math.RoundingMode

/** Pure profit math for the sell wizard: profit = net proceeds after fees - amount * average buy price. */
object SellProfit {
    /** Net proceeds (after fees) of selling [cryptoAmount] at [price]. */
    fun net(cryptoAmount: BigDecimal, price: BigDecimal, feeRate: BigDecimal): BigDecimal =
        (cryptoAmount * price * (BigDecimal.ONE - feeRate)).setScale(2, RoundingMode.HALF_UP)

    /** Fiat profit, 2 decimals; null when the average buy price is unknown or not positive. */
    fun profit(cryptoAmount: BigDecimal, netProceeds: BigDecimal, avgBuyPrice: BigDecimal?): BigDecimal? {
        if (avgBuyPrice == null || avgBuyPrice <= BigDecimal.ZERO) return null
        return (netProceeds - cryptoAmount * avgBuyPrice).setScale(2, RoundingMode.HALF_UP)
    }

    /** Profit as percent of cost basis, 1 decimal, HALF_UP; null when not computable. */
    fun profitPct(cryptoAmount: BigDecimal, profit: BigDecimal?, avgBuyPrice: BigDecimal?): BigDecimal? {
        if (profit == null || avgBuyPrice == null || avgBuyPrice <= BigDecimal.ZERO) return null
        val cost = cryptoAmount * avgBuyPrice
        if (cost.signum() <= 0) return null
        return profit.divide(cost, 4, RoundingMode.HALF_UP).multiply(BigDecimal(100)).setScale(1, RoundingMode.HALF_UP)
    }
}
