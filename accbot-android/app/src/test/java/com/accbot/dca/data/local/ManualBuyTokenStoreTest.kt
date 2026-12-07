package com.accbot.dca.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ManualBuyTokenStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val t0: Instant = Instant.parse("2026-12-07T10:00:00Z")

    @Test
    fun `a token is accepted only the first time`() {
        val store = ManualBuyTokenStore(context)
        assertTrue(store.consume("a", t0))
        assertFalse(store.consume("a", t0.plus(Duration.ofHours(1))))
    }

    @Test
    fun `consumed tokens survive a new store instance (process death before replay)`() {
        assertTrue(ManualBuyTokenStore(context).consume("a", t0))
        assertFalse(ManualBuyTokenStore(context).consume("a", t0.plus(Duration.ofMinutes(5))))
    }

    @Test
    fun `records older than 24 hours are pruned`() {
        val store = ManualBuyTokenStore(context)
        assertTrue(store.consume("b", t0))
        assertTrue(store.consume("b", t0.plus(Duration.ofHours(25))))
    }

    @Test
    fun `different tokens are independent`() {
        val store = ManualBuyTokenStore(context)
        assertTrue(store.consume("a", t0))
        assertTrue(store.consume("c", t0))
        assertFalse(store.consume("c", t0))
    }
}
