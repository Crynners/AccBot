package com.accbot.dca.recording

import androidx.test.platform.app.InstrumentationRegistry
import com.accbot.dca.data.local.CredentialsStore
import com.accbot.dca.data.local.DcaDatabase
import com.accbot.dca.data.local.ExchangeConnectionEntity
import com.accbot.dca.data.local.OnboardingPreferences
import com.accbot.dca.data.local.UserPreferences
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.model.ExchangeCredentials
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * One-time setup test that configures the emulator for the foreground service demo.
 *
 * Run ONCE before ForegroundServiceDemoTest:
 * ```
 * ./gradlew connectedAndroidTest \
 *   -Pandroid.testInstrumentationRunnerArguments.class=com.accbot.dca.recording.EmulatorSetupTest \
 *   -Pandroid.testInstrumentationRunnerArguments.binanceTestnetApiKey=... \
 *   -Pandroid.testInstrumentationRunnerArguments.binanceTestnetApiSecret=...
 * ```
 * Create your own key at https://testnet.binance.vision and never commit it.
 *
 * After running, force-stop the app so it restarts with sandbox mode active:
 * ```
 * adb shell am force-stop com.accbot.dca
 * ```
 */
class EmulatorSetupTest {

    private fun requiredArgument(name: String): String =
        requireNotNull(InstrumentationRegistry.getArguments().getString(name)) {
            "Pass -Pandroid.testInstrumentationRunnerArguments.$name=..."
        }

    @Test
    fun setupEmulatorForDemo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // 1. Cleanup: delete all existing DCA plans and transactions from sandbox DB
        val db = DcaDatabase.getInstance(context, isSandbox = true)
        runBlocking {
            db.dcaPlanDao().deleteAllPlans()
            db.transactionDao().deleteAllTransactions()
        }

        // 2. Mark onboarding as completed
        val onboarding = OnboardingPreferences(context)
        onboarding.setOnboardingCompleted(true)

        // 3. Enable sandbox mode
        val userPrefs = UserPreferences(context)
        userPrefs.setSandboxMode(true)
        userPrefs.setBiometricLockEnabled(false)

        // 4. Save Binance sandbox credentials. CredentialsStore now needs the connection
        // DAO from the sandbox database (separate file from prod).
        val sandboxDb = DcaDatabase.getInstance(context, isSandbox = true)
        val credentialsStore = CredentialsStore(context, sandboxDb.exchangeConnectionDao())
        val credentials = ExchangeCredentials(
            exchange = Exchange.BINANCE,
            apiKey = requiredArgument("binanceTestnetApiKey"),
            apiSecret = requiredArgument("binanceTestnetApiSecret")
        )

        kotlinx.coroutines.runBlocking {
            // Create a default Binance connection then save credentials under it.
            val binanceConnectionId = sandboxDb.exchangeConnectionDao().insert(
                ExchangeConnectionEntity(exchange = Exchange.BINANCE, name = "")
            )
            val saved = credentialsStore.saveCredentials(binanceConnectionId, credentials, isSandbox = true)
            assert(saved) { "Failed to save Binance sandbox credentials" }

            // DCA plan is NOT created here - it will be created via UI in ForegroundServiceDemoTest

            // Verify setup
            val hasCredentials = credentialsStore.hasCredentials(binanceConnectionId, isSandbox = true)
            assert(hasCredentials) { "Binance sandbox credentials not found after save" }
            assert(userPrefs.isSandboxMode()) { "Sandbox mode not enabled" }
            assert(onboarding.isOnboardingCompleted()) { "Onboarding not marked as completed" }
        }
    }
}
