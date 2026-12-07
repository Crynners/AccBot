package com.accbot.dca.domain.usecase

import java.math.BigDecimal

/** Why (or whether) the Sell button of a plan can be used. */
sealed interface SellAvailability {
    data object Available : SellAvailability
    data object NoHoldings : SellAvailability
    data object TradingDisabled : SellAvailability
    data object MissingCredentials : SellAvailability
    data object ExchangeUnsupported : SellAvailability
}

/**
 * Returns null when the plan does not allow sells (no Sell button at all), otherwise the
 * first blocking reason or [SellAvailability.Available].
 */
fun sellAvailability(
    allowSells: Boolean,
    tradingEnabled: Boolean,
    hasCredentials: Boolean,
    supportsLimitSell: Boolean,
    held: BigDecimal
): SellAvailability? {
    if (!allowSells) return null
    return when {
        !hasCredentials -> SellAvailability.MissingCredentials
        !supportsLimitSell -> SellAvailability.ExchangeUnsupported
        !tradingEnabled -> SellAvailability.TradingDisabled
        held.signum() <= 0 -> SellAvailability.NoHoldings
        else -> SellAvailability.Available
    }
}

/**
 * Save-time rule for plan forms: the plan keeps the user's choice and, when sells are
 * allowed, the global trading switch is turned on so the plan can actually sell.
 */
fun resolveAllowSellsOnSave(formAllowSells: Boolean, enableTrading: () -> Unit): Boolean {
    if (formAllowSells) enableTrading()
    return formAllowSells
}
