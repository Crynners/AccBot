package com.accbot.dca.domain.usecase

import java.math.BigDecimal
import java.math.RoundingMode

data class ManualEntryValues(
    val price: BigDecimal,
    val cryptoAmount: BigDecimal,
    val fiatAmount: BigDecimal
)

/** Completes a manual entry from exactly two of price / crypto amount / fiat amount. */
object ManualEntryMath {
    private const val SCALE = 8

    fun complete(price: BigDecimal?, cryptoAmount: BigDecimal?, fiatAmount: BigDecimal?): ManualEntryValues? {
        val present = listOf(price, cryptoAmount, fiatAmount)
        if (present.count { it != null } != 2) return null
        if (present.any { it != null && it.signum() <= 0 }) return null
        return when {
            fiatAmount == null -> ManualEntryValues(
                price!!, cryptoAmount!!, (cryptoAmount * price).setScale(SCALE, RoundingMode.HALF_UP)
            )
            cryptoAmount == null -> ManualEntryValues(
                price!!, fiatAmount.divide(price, SCALE, RoundingMode.HALF_DOWN), fiatAmount
            )
            else -> ManualEntryValues(
                fiatAmount.divide(cryptoAmount, SCALE, RoundingMode.HALF_UP), cryptoAmount, fiatAmount
            )
        }
    }
}
