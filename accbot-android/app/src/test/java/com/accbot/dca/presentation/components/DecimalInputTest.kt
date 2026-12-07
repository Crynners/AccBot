package com.accbot.dca.presentation.components

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalInputTest {

    @Test
    fun normalize() {
        assertEquals("1234.5", normalizeDecimalInput("1 234,5"))
        assertEquals("1234.50", normalizeDecimalInput("1 234.50"))
        assertEquals("1.23", normalizeDecimalInput("1.2.3"))
        assertEquals(".5", normalizeDecimalInput(",5"))
        assertEquals("", normalizeDecimalInput(""))
        assertEquals("60000.50", normalizeDecimalInput("60,000.50"))
        assertEquals("1234.5", normalizeDecimalInput("1.234,5"))
        assertEquals("1234567.89", normalizeDecimalInput("1,234,567.89"))
        assertEquals("12", normalizeDecimalInput("abc12"))
        assertEquals("12", normalizeDecimalInput("١12")) // Arabic-Indic digit dropped
        assertEquals("1234.5", normalizeDecimalInput("1\u00A0234,5"))
        assertEquals("1234.5", normalizeDecimalInput("1\u202F234,5"))
    }

    @Test
    fun formatForDisplay() {
        assertEquals("1 234 567,5", formatDecimalForDisplay("1234567.5", ' ', ','))
        assertEquals("1,000", formatDecimalForDisplay("1000", ',', '.'))
        assertEquals("999", formatDecimalForDisplay("999", ' ', ','))
        assertEquals(",5", formatDecimalForDisplay(".5", ' ', ','))
        assertEquals("", formatDecimalForDisplay("", ' ', ','))
        assertEquals("1 234,", formatDecimalForDisplay("1234.", ' ', ','))
    }

    @Test
    fun offsetMapping() {
        val raw = "1234567.5"
        val t = LocaleDecimalTransformation(' ', ',').filter(AnnotatedString(raw))
        assertEquals("1 234 567,5", t.text.text)
        val m = t.offsetMapping
        assertEquals(0, m.originalToTransformed(0))
        assertEquals(1, m.originalToTransformed(1))
        assertEquals(3, m.originalToTransformed(2))
        assertEquals(11, m.originalToTransformed(9))
        assertEquals(9, m.transformedToOriginal(11))
        assertEquals(1, m.transformedToOriginal(2))
        for (o in 0..raw.length) {
            assertEquals(o, m.transformedToOriginal(m.originalToTransformed(o)))
        }
    }

    @Test
    fun offsetMappingEmptyAndDotOnly() {
        for (raw in listOf("", ".", "12", "1234.")) {
            val t = LocaleDecimalTransformation(' ', ',').filter(AnnotatedString(raw))
            for (o in 0..raw.length) {
                assertEquals(o, t.offsetMapping.transformedToOriginal(t.offsetMapping.originalToTransformed(o)))
            }
            for (x in 0..t.text.length) {
                val o = t.offsetMapping.transformedToOriginal(x)
                assert(o in 0..raw.length)
            }
        }
    }

    @Test
    fun `signed normalization keeps a single leading minus`() {
        assertEquals("-5.2", normalizeSignedDecimalInput("-5,2"))
        assertEquals("-1234.5", normalizeSignedDecimalInput("-1,234.5"))
        assertEquals("-5.2", normalizeSignedDecimalInput("−5.2"))
        assertEquals("52", normalizeSignedDecimalInput("5-2"))
        assertEquals("-1", normalizeSignedDecimalInput("--1"))
        assertEquals("", normalizeSignedDecimalInput(""))
        assertEquals("-", normalizeSignedDecimalInput("-"))
    }
}
