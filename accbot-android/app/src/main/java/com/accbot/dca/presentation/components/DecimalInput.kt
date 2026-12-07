package com.accbot.dca.presentation.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Normalizes user input to the raw form kept in UI state: digits and at most one '.'.
 * Whitespace (incl. NBSP / narrow NBSP) is dropped and everything except ASCII digits, ',' and '.' is ignored.
 *
 * [previous] is the field's current raw value and tells typing from pasting:
 * - typing (exactly one char inserted, or a contiguous range deleted): every ',' is a '.', the first '.'
 *   is the decimal point, later ones are dropped (so a stray ',' typed into "1.5" never turns it into "15.").
 * - anything else (paste, paste over a selection, autofill): separators are parsed smartly,
 *   see [parsePastedDecimal].
 */
fun normalizeDecimalInput(input: String, previous: String = ""): String =
    normalizeDecimalInput(input, previous, localeGroupingSeparator())

internal fun normalizeDecimalInput(input: String, previous: String, groupingSeparator: Char): String {
    val cleaned = input.filter { it in '0'..'9' || it == ',' || it == '.' }
    return if (isTypingEdit(input, previous)) parseTypedDecimal(cleaned)
    else parsePastedDecimal(cleaned, groupingSeparator)
}

/**
 * True when [input] is [previous] with exactly one char inserted, or with one contiguous range deleted
 * (or unchanged). A replaced selection (e.g. select-all + paste) is not typing, even if it is shorter.
 */
internal fun isTypingEdit(input: String, previous: String): Boolean {
    if (input == previous) return true
    val prefix = input.commonPrefixWith(previous).length
    return when {
        input.length == previous.length + 1 ->
            input.removeRange(prefix, prefix + 1) == previous
        input.length < previous.length ->
            previous.removeRange(prefix, prefix + (previous.length - input.length)) == input
        else -> false
    }
}

private fun localeGroupingSeparator(): Char =
    DecimalFormatSymbols.getInstance(Locale.getDefault()).groupingSeparator

private fun parseTypedDecimal(cleaned: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for (ch in cleaned) {
        when {
            ch in '0'..'9' -> sb.append(ch)
            !hasDot -> { sb.append('.'); hasDot = true }
        }
    }
    return sb.toString()
}

/** [cleaned] holds only digits, ',' and '.'. */
private fun parsePastedDecimal(cleaned: String, groupingSeparator: Char): String {
    val lastComma = cleaned.lastIndexOf(',')
    val lastDot = cleaned.lastIndexOf('.')
    val decimalIdx = when {
        lastComma < 0 && lastDot < 0 -> -1
        // both kinds: the last-occurring separator is the decimal point
        lastComma >= 0 && lastDot >= 0 -> maxOf(lastComma, lastDot)
        else -> {
            val sepChar = if (lastComma >= 0) ',' else '.'
            val idx = if (lastComma >= 0) lastComma else lastDot
            val count = cleaned.count { it == sepChar }
            val digitsAfter = cleaned.length - idx - 1
            when {
                count >= 2 -> -1 // repeated single kind: grouping
                digitsAfter == 3 && sepChar == groupingSeparator -> -1
                else -> idx
            }
        }
    }
    val sb = StringBuilder()
    for ((i, ch) in cleaned.withIndex()) {
        if (ch in '0'..'9') sb.append(ch) else if (i == decimalIdx) sb.append('.')
    }
    return sb.toString()
}

/** Like [normalizeDecimalInput] but keeps one leading '-' (also accepts U+2212 minus). */
fun normalizeSignedDecimalInput(input: String, previous: String = ""): String =
    normalizeSignedDecimalInput(input, previous, localeGroupingSeparator())

internal fun normalizeSignedDecimalInput(input: String, previous: String, groupingSeparator: Char): String {
    val t = input.trim()
    val negative = t.startsWith('-') || t.startsWith('−')
    val body = normalizeDecimalInput(t, previous, groupingSeparator)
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
