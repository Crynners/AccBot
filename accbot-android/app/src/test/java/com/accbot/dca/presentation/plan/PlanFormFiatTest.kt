package com.accbot.dca.presentation.plan

import com.accbot.dca.data.remote.MarketDataService
import com.accbot.dca.domain.model.Exchange
import com.accbot.dca.domain.usecase.CalculateMonthlyCostUseCase
import com.accbot.dca.exchange.MinOrderSizeRepository
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Kraken has no NANO/GBP market, so an XNO plan on Kraken must not use GBP. */
@RunWith(RobolectricTestRunner::class)
internal class PlanFormFiatTest {

    // A cancelled scope: the form's price and minimum lookups never start, so nothing goes out.
    private fun delegate(): PlanFormDelegate {
        val client = OkHttpClient()
        return PlanFormDelegate(
            CalculateMonthlyCostUseCase(MarketDataService(client, Gson())),
            MinOrderSizeRepository(client),
            CoroutineScope(Job().apply { cancel() })
        )
    }

    @Test
    fun `Kraken offers no GBP for XNO`() {
        assertEquals(listOf("EUR", "USD"), Exchange.KRAKEN.fiatsFor("XNO"))
        assertEquals(listOf("EUR", "USD", "GBP"), Exchange.KRAKEN.fiatsFor("BTC"))
        assertEquals(Exchange.COINBASE.supportedFiats, Exchange.COINBASE.fiatsFor("XNO"))
    }

    @Test
    fun `switching a GBP plan to XNO moves it to a fiat that works`() {
        val form = delegate()
        form.initFromExchange(Exchange.KRAKEN)
        form.selectFiat("GBP")
        assertEquals("GBP", form.state.value.selectedFiat)

        form.selectCrypto("XNO")

        assertEquals("XNO", form.state.value.selectedCrypto)
        assertEquals("EUR", form.state.value.selectedFiat)
    }

    @Test
    fun `switching to XNO keeps a fiat that works`() {
        val form = delegate()
        form.initFromExchange(Exchange.KRAKEN)
        form.selectFiat("USD")

        form.selectCrypto("XNO")

        assertEquals("USD", form.state.value.selectedFiat)
    }

    @Test
    fun `GBP stays available for other coins`() {
        val form = delegate()
        form.initFromExchange(Exchange.KRAKEN)
        form.selectFiat("GBP")

        form.selectCrypto("ETH")

        assertEquals("GBP", form.state.value.selectedFiat)
    }
}
