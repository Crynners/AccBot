package com.accbot.dca.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import com.accbot.dca.domain.share.sharedPlanFixture
import com.accbot.dca.presentation.utils.deleteSharedExports
import com.accbot.dca.testing.FakeAndroidKeyStore
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** "Delete all data" with real encrypted storage and in-memory databases. */
@RunWith(RobolectricTestRunner::class)
class AppDataEraserTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var prod: DcaDatabase
    private lateinit var sandbox: DcaDatabase
    private val shareId = "7f0f3a52-6c0e-4b7e-9d52-0c6a3f1d2b11"
    private val key = ExchangeCredentials(Exchange.KRAKEN, "key", "secret")

    @Before
    fun setUp() {
        FakeAndroidKeyStore.install()
        prod = buildInMemoryDb()
        sandbox = buildInMemoryDb()
    }

    @After
    fun tearDown() {
        prod.close()
        sandbox.close()
    }

    @Test
    fun `erases both databases, all keys, shared plans and exports`() = runBlocking {
        val credentials = CredentialsStore(context, prod.exchangeConnectionDao())
        val shared = SharedPlanStore(context)
        val ids = listOf(prod to false, sandbox to true).map { (db, isSandbox) ->
            val id = db.exchangeConnectionDao()
                .insert(ExchangeConnectionEntity(exchange = Exchange.KRAKEN, name = "Moje spoření"))
            credentials.saveCredentials(id, key, isSandbox)
            id
        }
        shared.save(sharedPlanFixture(shareId = shareId), key)
        val ownShareId = shared.shareIdForOwnPlan(1, isSandbox = false)
        val exports = File(context.cacheDir, "exports").apply { mkdirs() }
        File(exports, "accbot_backup.json").writeText("{}")

        AppDataEraser(
            clearCredentials = { credentials.clearAllCredentialsBothEnvironments() },
            sharedPlanStore = shared,
            databases = { listOf(prod, sandbox) },
            deleteExports = { deleteSharedExports(context) }
        ).eraseAll()

        assertTrue(prod.exchangeConnectionDao().getAll().isEmpty())
        assertTrue(sandbox.exchangeConnectionDao().getAll().isEmpty())
        assertFalse(credentials.hasCredentials(ids[0], isSandbox = false))
        assertFalse(credentials.hasCredentials(ids[1], isSandbox = true))
        assertTrue(shared.refresh().isEmpty())
        assertNull(shared.credentials(shareId))
        assertNotEquals(ownShareId, shared.shareIdForOwnPlan(1, isSandbox = false))
        assertFalse(exports.exists())
        // The store stays usable after the wipe.
        shared.save(sharedPlanFixture(shareId = shareId))
        assertEquals(1, shared.refresh().size)
    }
}
