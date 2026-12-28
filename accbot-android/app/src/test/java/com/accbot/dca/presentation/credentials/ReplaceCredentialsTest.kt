package com.accbot.dca.presentation.credentials

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.accbot.dca.R
import com.accbot.dca.data.local.CredentialsStore
import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.ExchangeConnectionEntity
import com.accbot.dca.data.local.UserPreferences
import com.accbot.dca.data.repository.ExchangeConnectionRepository
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import com.accbot.dca.domain.usecase.ValidateAndSaveCredentialsUseCase
import com.accbot.dca.exchange.ApiKeyPermissions
import com.accbot.dca.testing.FakeAndroidKeyStore
import com.accbot.dca.testing.FakeExchangeApi
import com.accbot.dca.testing.buildInMemoryDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Replacing the API key of an existing connection from the exchange detail. */
@RunWith(RobolectricTestRunner::class)
class ReplaceCredentialsTest {
    private lateinit var db: DcaDatabase
    private lateinit var store: CredentialsStore
    private lateinit var delegate: CredentialFormDelegate
    private lateinit var main: ExchangeConnectionEntity
    private lateinit var savings: ExchangeConnectionEntity
    private val api = FakeExchangeApi()
    private val savingsKey = "savings"
    private val withdrawalKey = "risky"

    @Before
    fun setUp() = runBlocking {
        FakeAndroidKeyStore.install()
        val context = ApplicationProvider.getApplicationContext<Context>()
        UserPreferences.resetProcessSandboxModeForTests()
        val preferences = UserPreferences(context).apply { setSandboxMode(false) }
        db = buildInMemoryDb()
        store = CredentialsStore(context, db.exchangeConnectionDao())
        val repository = ExchangeConnectionRepository(
            db.exchangeConnectionDao(), db.dcaPlanDao(), db.exchangeBalanceDao(),
            db.withdrawalThresholdDao(), store, preferences, db
        )
        main = connection("")
        savings = connection("Spoření")
        store.saveCredentials(main.id, key("main"), isSandbox = false)
        store.saveCredentials(savings.id, key(savingsKey), isSandbox = false)
        delegate = CredentialFormDelegate(
            store, ValidateAndSaveCredentialsUseCase({ api }, store, repository, preferences),
            preferences, CoroutineScope(Dispatchers.Unconfined), repository
        )
        delegate.initialize()
    }

    @After
    fun tearDown() = db.close()

    private suspend fun connection(name: String, exchange: Exchange = Exchange.COINMATE): ExchangeConnectionEntity {
        val id = db.exchangeConnectionDao().insert(ExchangeConnectionEntity(exchange = exchange, name = name))
        return db.exchangeConnectionDao().getById(id)!!
    }

    private fun key(value: String) = ExchangeCredentials(
        exchange = Exchange.COINMATE, apiKey = value, apiSecret = "$value-secret", clientId = "$value-client"
    )

    private fun save(value: String): Boolean = runBlocking {
        delegate.setApiKey(value)
        delegate.setApiSecret("$value-secret")
        var saved = false
        delegate.validateAndSaveCredentials { saved = true }
        delegate.state.first { !it.isValidatingCredentials }
        saved
    }

    private fun keyOf(connection: ExchangeConnectionEntity) = store.getCredentials(connection.id, isSandbox = false)?.apiKey

    @Test
    fun `new key replaces only the key of the opened connection`() = runBlocking {
        delegate.initForConnection(savings)

        assertTrue(save("new"))

        assertEquals("new", keyOf(savings))
        assertEquals("main", keyOf(main))
        assertEquals("savings-client", store.getCredentials(savings.id, isSandbox = false)?.clientId)
        assertEquals(2, db.exchangeConnectionDao().getAll().size)
    }

    /** Coinbase expired its HMAC keys, so saving one would leave a connection that cannot work. */
    @Test
    fun `old kind of Coinbase key is refused and not saved`() = runBlocking {
        val coinbase = connection("Coinbase", Exchange.COINBASE)
        delegate.initForConnection(coinbase)

        assertFalse(save("old"))

        assertEquals(R.string.credentials_coinbase_unsupported_key, delegate.state.value.credentialsErrorRes)
        assertNull(keyOf(coinbase))
    }

    @Test
    fun `stored secret is never loaded into the form`() {
        delegate.initForConnection(savings)

        val state = delegate.state.value
        assertTrue(state.hasCredentials)
        assertEquals("savings-client", state.clientId)
        assertEquals("", state.apiKey)
        assertEquals("", state.apiSecret)
        assertEquals("", state.passphrase)
    }

    @Test
    fun `rejected key keeps the old one`() = runBlocking {
        delegate.initForConnection(savings)
        api.credentialsValid = false

        assertFalse(save("wrong"))

        assertEquals(savingsKey, keyOf(savings))
        assertEquals(2, db.exchangeConnectionDao().getAll().size)
    }

    @Test
    fun `key that can withdraw is saved only after a second confirmation`() {
        delegate.initForConnection(savings)
        api.keyPermissions = ApiKeyPermissions(canTrade = true, canWithdraw = true)

        assertFalse(save(withdrawalKey))
        assertEquals(R.string.credentials_withdrawals_allowed, delegate.state.value.credentialsErrorRes)
        assertEquals(savingsKey, keyOf(savings))

        var saved = false
        delegate.validateAndSaveCredentials { saved = true }
        runBlocking { delegate.state.first { !it.isValidatingCredentials } }
        assertTrue(saved)
        assertEquals(withdrawalKey, keyOf(savings))
    }

    @Test
    fun `the withdrawal warning applies again to a different key`() {
        delegate.initForConnection(savings)
        api.keyPermissions = ApiKeyPermissions(canTrade = true, canWithdraw = true)

        assertFalse(save(withdrawalKey))
        assertFalse(save("another"))

        assertEquals(savingsKey, keyOf(savings))
    }

    @Test
    fun `adding a connection still requires a unique name`() {
        delegate.selectExchange(Exchange.COINMATE)
        runBlocking { delegate.state.first { !it.isLoadingExchangeContext } }
        delegate.setClientId("client")

        assertFalse(save("new"))

        assertEquals(R.string.exchanges_connection_name_required, delegate.state.value.credentialsErrorRes)
    }
}
