package com.accbot.dca.presentation.components

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class DecimalInputTest {

    private val comma = ','
    private val nbsp = ' '

    @Test
    fun typing() {
        assertEquals("1.5", normalizeDecimalInput("1.5,", "1.5", comma))
        assertEquals("12.", normalizeDecimalInput("12,", "12", comma))
        assertEquals("1.5", normalizeDecimalInput("1.5.", "1.5", comma))
        assertEquals(".5", normalizeDecimalInput(",5", "", comma))
        assertEquals("", normalizeDecimalInput("", "", comma))
        assertEquals("12", normalizeDecimalInput("abc12", "abc1", comma))
        assertEquals("12", normalizeDecimalInput("١12", "١1", comma)) // Arabic-Indic digit dropped
        assertEquals("1.5", normalizeDecimalInput("1.5", "1.", comma))
        assertEquals("1.5", normalizeDecimalInput("1,5", "15", comma)) // separator typed mid-number
        assertEquals("1.", normalizeDecimalInput("1.", "1.5", comma)) // deletion
    }

    @Test
    fun pasteOverSelectionIsNotTyping() {
        // select-all "1000000" + paste "60,000" is shorter than before but still a paste
        assertEquals("60000", normalizeDecimalInput("60,000", "1000000", comma))
        assertEquals("60.000", normalizeDecimalInput("60,000", "1000000", nbsp))
        assertEquals("5", normalizeDecimalInput("5", "1000", comma)) // select-all + type one digit
        assertEquals("-60000", normalizeSignedDecimalInput("-60,000", "", comma))
    }

    @Test
    fun typingEditDetection() {
        assertEquals(true, isTypingEdit("1000", "100"))
        assertEquals(true, isTypingEdit("100", "1000"))
        assertEquals(true, isTypingEdit("1,5", "15"))
        assertEquals(true, isTypingEdit("15", "15"))
        assertEquals(false, isTypingEdit("60,000", "1000000"))
        assertEquals(false, isTypingEdit("5", "1000"))
        assertEquals(false, isTypingEdit("60,000", ""))
    }

    @Test
    fun paste() {
        assertEquals("60000.50", normalizeDecimalInput("60,000.50", "", comma))
        assertEquals("1234.5", normalizeDecimalInput("1.234,5", "", comma))
        assertEquals("1234567.89", normalizeDecimalInput("1,234,567.89", "", comma))
        assertEquals("1234567", normalizeDecimalInput("1,234,567", "", comma))
        assertEquals("1234567", normalizeDecimalInput("1.234.567", "", comma))
        assertEquals("60000", normalizeDecimalInput("60,000", "", comma))
        assertEquals("60.000", normalizeDecimalInput("60,000", "", nbsp))
        assertEquals("12.5", normalizeDecimalInput("12,5", "", comma))
        assertEquals("0.5", normalizeDecimalInput("0.5", "", comma))
        assertEquals("1234.5", normalizeDecimalInput("1 234,5", "", comma))
        assertEquals("1234.5", normalizeDecimalInput("1 234,5", "", comma))
        assertEquals("1234.5", normalizeDecimalInput("1 234,5", "", comma))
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
        assertEquals("-5.", normalizeSignedDecimalInput("-5,", "-5", comma))
        assertEquals("-5.2", normalizeSignedDecimalInput("-5,2", "", comma))
        assertEquals("-1234.5", normalizeSignedDecimalInput("-1,234.5", "", comma))
        assertEquals("-5.2", normalizeSignedDecimalInput("−5.2", "", comma))
        assertEquals("52", normalizeSignedDecimalInput("5-2", "5", comma))
        assertEquals("-1", normalizeSignedDecimalInput("--1", "-", comma))
        assertEquals("", normalizeSignedDecimalInput("", "", comma))
        assertEquals("-", normalizeSignedDecimalInput("-", "", comma))
    }
}
