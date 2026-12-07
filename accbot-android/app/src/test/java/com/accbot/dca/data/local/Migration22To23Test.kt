package com.accbot.dca.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.accbot.dca.domain.model.DcaFrequency
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.PlanType
import com.accbot.dca.domain.model.PurchaseTrigger
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class Migration22To23Test {

    @Test
    fun `migration adds columns with defaults to existing rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : SupportSQLiteOpenHelper.Callback(22) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.use {
            val db = it.writableDatabase
            db.execSQL("CREATE TABLE dca_plans (id INTEGER PRIMARY KEY NOT NULL, crypto TEXT NOT NULL)")
            db.execSQL("CREATE TABLE transactions (id INTEGER PRIMARY KEY NOT NULL, planId INTEGER NOT NULL)")
            db.execSQL("INSERT INTO dca_plans (id, crypto) VALUES (1, 'BTC')")
            db.execSQL("INSERT INTO transactions (id, planId) VALUES (1, 1)")

            DcaDatabase.MIGRATION_22_23.migrate(db)

            db.query("SELECT planType FROM dca_plans").use { c ->
                c.moveToFirst()
                assertEquals("DCA", c.getString(0))
            }
            db.query("SELECT `trigger`, isManualEntry FROM transactions").use { c ->
                c.moveToFirst()
                assertEquals("SCHEDULED", c.getString(0))
                assertEquals(0, c.getInt(1))
            }
        }
    }

    @Test
    fun `latest schema opens`() = runTest {
        val db = buildInMemoryDb()
        try {
            val planId = db.dcaPlanDao().insertPlan(
                DcaPlanEntity(
                    exchange = Exchange.COINMATE, connectionId = 1, crypto = "BTC", fiat = "CZK",
                    amount = BigDecimal("50"), frequency = DcaFrequency.WEEKLY
                )
            )
            val txId = db.transactionDao().insertTransaction(
                TransactionEntity(
                    planId = planId, exchange = Exchange.COINMATE, crypto = "BTC", fiat = "CZK",
                    fiatAmount = BigDecimal("50"), cryptoAmount = BigDecimal("0.00003"),
                    price = BigDecimal("1500000"), fee = BigDecimal.ZERO, status = TransactionStatus.COMPLETED
                )
            )
            assertEquals(PlanType.DCA, db.dcaPlanDao().getAllPlansOnce().single().planType)
            val tx = db.transactionDao().getTransactionById(txId)!!
            assertEquals(PurchaseTrigger.SCHEDULED, tx.trigger)
            assertFalse(tx.isManualEntry)
        } finally {
            db.close()
        }
    }
}
