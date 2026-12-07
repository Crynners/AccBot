package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.TransactionStatus
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

class DefaultImportRangeTest {
    private val march1 = Instant.parse("2026-03-01T10:00:00Z")
    private val march5 = Instant.parse("2026-03-05T10:00:00Z")

    private fun tx(
        at: Instant,
        manual: Boolean = false,
        status: TransactionStatus = TransactionStatus.COMPLETED,
        side: TransactionSide = TransactionSide.BUY
    ) = TransactionEntity(
        planId = 1, exchange = Exchange.COINMATE, crypto = "BTC", fiat = "EUR",
        fiatAmount = BigDecimal.TEN, cryptoAmount = BigDecimal.ONE, price = BigDecimal.TEN,
        fee = BigDecimal.ZERO, status = status, executedAt = at, side = side,
        isManualEntry = manual
    )

    @Test fun emptyListIsAllHistory() {
        assertEquals(ImportRange.AllHistory, defaultImportRange(emptyList()))
    }

    @Test fun onlyManualEntryIsSinceItsDate() {
        assertEquals(
            ImportRange.SinceDate(march1.toEpochMilli()),
            defaultImportRange(listOf(tx(march1, manual = true)))
        )
    }

    @Test fun newerExchangePurchaseIsSinceLastPurchase() {
        assertEquals(
            ImportRange.SinceLastPurchase,
            defaultImportRange(listOf(tx(march1, manual = true), tx(march5)))
        )
    }

    @Test fun failedNewerPurchaseIsIgnored() {
        assertEquals(
            ImportRange.SinceDate(march1.toEpochMilli()),
            defaultImportRange(listOf(tx(march1, manual = true), tx(march5, status = TransactionStatus.FAILED)))
        )
    }
}
