package com.accbot.dca.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class ManualEntryMathTest {
    private fun d(s: String) = BigDecimal(s)

    @Test
    fun `computes fiat from price and crypto`() {
        val r = ManualEntryMath.complete(d("2000000"), d("0.5"), null)
        assertNotNull(r)
        assertEquals(0, d("1000000").compareTo(r!!.fiatAmount))
    }

    @Test
    fun `computes crypto from price and fiat`() {
        val r = ManualEntryMath.complete(d("2000000"), null, d("1000"))
        assertEquals("0.00050000", r!!.cryptoAmount.toPlainString())
    }

    @Test
    fun `computes price from crypto and fiat`() {
        val r = ManualEntryMath.complete(null, d("0.5"), d("1000000"))
        assertEquals(0, d("2000000").compareTo(r!!.price))
        assertEquals(8, r.price.scale())
    }

    @Test
    fun `crypto rounds half down and price half up`() {
        assertEquals("0.33333333", ManualEntryMath.complete(d("3"), null, d("1"))!!.cryptoAmount.toPlainString())
        // tie: fiat 1, price 200000000 -> 0.000000005 -> HALF_DOWN = 0.00000000
        assertEquals("0.00000000", ManualEntryMath.complete(d("200000000"), null, d("1"))!!.cryptoAmount.toPlainString())
        // price tie: 1 / 16 crypto... fiat 1 crypto 3 -> 0.33333333 ; fiat 0.000000005? use crypto 2, fiat 0.000000001 -> 0.0000000005 -> HALF_UP 0.00000001
        assertEquals("0.00000001", ManualEntryMath.complete(null, d("2"), d("0.00000001"))!!.price.toPlainString())
    }

    @Test
    fun `all three or fewer than two give null`() {
        assertNull(ManualEntryMath.complete(d("1"), d("1"), d("1")))
        assertNull(ManualEntryMath.complete(d("1"), null, null))
        assertNull(ManualEntryMath.complete(null, null, null))
    }

    @Test
    fun `zero or negative give null`() {
        assertNull(ManualEntryMath.complete(d("0"), d("1"), null))
        assertNull(ManualEntryMath.complete(d("-1"), d("1"), null))
        assertNull(ManualEntryMath.complete(null, d("1"), d("-5")))
        assertNull(ManualEntryMath.complete(d("1"), null, d("0")))
    }
}
