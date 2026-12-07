package com.accbot.dca.domain.usecase

import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class ExportTransactionsToCsvUseCaseTest {
    private fun tx(manual: Boolean, orderId: String?) = TransactionEntity(
        planId = 1L, exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK",
        fiatAmount = BigDecimal("100"), cryptoAmount = BigDecimal("0.001"), price = BigDecimal("100000"),
        fee = BigDecimal.ZERO, status = TransactionStatus.COMPLETED, exchangeOrderId = orderId,
        isManualEntry = manual
    )

    @Test
    fun `csv has Manual Entry as last column`() = runTest {
        val db = buildInMemoryDb()
        db.transactionDao().insertTransaction(tx(false, "ord1"))
        db.transactionDao().insertTransaction(tx(true, null))
        val csv = (ExportTransactionsToCsvUseCase(db.transactionDao()).execute() as CsvExportResult.Success).csvContent
        val lines = csv.trim().lines()
        assertTrue(lines[0].endsWith(",Side,Manual Entry"))
        assertEquals(1, lines.drop(1).count { it.endsWith(",BUY,true") })
        assertEquals(1, lines.drop(1).count { it.endsWith(",BUY,false") })
        db.close()
    }
}
