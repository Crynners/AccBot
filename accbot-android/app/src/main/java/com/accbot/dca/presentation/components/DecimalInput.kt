package com.accbot.dca.presentation.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Normalizes user input to the raw form kept in UI state: digits and at most one '.'.
 * Whitespace (incl. NBSP / narrow NBSP) and grouping chars are dropped, ',' becomes '.'.
 * If both ',' and '.' are present the last one is the decimal separator.
 */
fun normalizeDecimalInput(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    // When both ',' and '.' occur, the LAST separator is the decimal one and earlier ones are grouping.
    val bothKinds = input.contains(',') && input.contains('.')
    val lastSep = if (bothKinds) input.lastIndexOfAny(charArrayOf(',', '.')) else -1
    for ((i, ch) in input.withIndex()) {
        when {
            ch in '0'..'9' -> sb.append(ch)
            (ch == '.' || ch == ',') && bothKinds -> if (i == lastSep) { sb.append('.'); hasDot = true }
            (ch == '.' || ch == ',') && !hasDot -> { sb.append('.'); hasDot = true }
        }
    }
    return sb.toString()
}

/** Like [normalizeDecimalInput] but keeps one leading '-' (also accepts U+2212 minus). */
fun normalizeSignedDecimalInput(input: String): String {
    val t = input.trim()
    val negative = t.startsWith('-') || t.startsWith('−')
    val body = normalizeDecimalInput(t)
    return if (negative) "-$body" else body
}

/** Groups the integer part by 3 digits and replaces '.' with [decimalSeparator]. */
fun formatDecimalForDisplay(raw: String, groupingSeparator: Char, decimalSeparator: Char): String {
    val dot = raw.indexOf('.')
    val intPart = if (dot >= 0) raw.substring(0, dot) else raw
    val sb = StringBuilder()
    intPart.forEachIndexed { i, c ->
        if (i > 0 && (intPart.length - i) % 3 == 0) sb.append(groupingSeparator)
        sb.append(c)
    }
    if (dot >= 0) sb.append(decimalSeparator).append(raw, dot + 1, raw.length)
    return sb.toString()
}

class LocaleDecimalTransformation(
    private val groupingSeparator: Char = DecimalFormatSymbols.getInstance(Locale.getDefault()).groupingSeparator,
    private val decimalSeparator: Char = DecimalFormatSymbols.getInstance(Locale.getDefault()).decimalSeparator
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val dot = raw.indexOf('.')
        val intLen = if (dot >= 0) dot else raw.length
        // map[o] = transformed offset for original offset o
        val map = IntArray(raw.length + 1)
        var inserted = 0
        for (o in 1..raw.length) {
            // separator sits before digit index o-1 when it is a group boundary
            val i = o - 1
            if (i in 1 until intLen && (intLen - i) % 3 == 0) inserted++
            map[o] = o + inserted
        }
        val transformed = formatDecimalForDisplay(raw, groupingSeparator, decimalSeparator)
        return TransformedText(AnnotatedString(transformed), object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = map[offset.coerceIn(0, raw.length)]

            override fun transformedToOriginal(offset: Int): Int {
                val t = offset.coerceIn(0, transformed.length)
                var o = 0
                while (o < raw.length && map[o + 1] <= t) o++
                return o
            }
        })
    }
}

/** Locale-aware transformation, resolved each time it is read so Locale changes are honored. */
val AmountVisualTransformation: VisualTransformation
    get() = LocaleDecimalTransformation()
