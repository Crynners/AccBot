package com.accbot.dca.presentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.accbot.dca.R
import com.accbot.dca.domain.usecase.ManualEntryMath
import com.accbot.dca.domain.usecase.ManualEntryValues
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object ManualEntryTags {
    const val PRICE = "manual_entry_price"
    const val CRYPTO = "manual_entry_crypto"
    const val FIAT = "manual_entry_fiat"
    const val DATE = "manual_entry_date"
}

/**
 * Inputs of a manual entry. The user fills any two of price / crypto amount / fiat amount;
 * the third (empty own input) is derived and shown read-only.
 */
data class ManualEntryFormState(
    val price: String = "",
    val cryptoAmount: String = "",
    val fiatAmount: String = "",
    val acquiredAtMillis: Long? = null
) {
    enum class Field { PRICE, CRYPTO, FIAT }

    private fun parse(text: String): BigDecimal? =
        text.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

    private fun isPositive(text: String) = (parse(text)?.signum() ?: 0) > 0

    /** The single field with empty input while the other two are positive numbers; otherwise null. */
    fun derivedField(): Field? = when {
        price.isBlank() && isPositive(cryptoAmount) && isPositive(fiatAmount) -> Field.PRICE
        cryptoAmount.isBlank() && isPositive(price) && isPositive(fiatAmount) -> Field.CRYPTO
        fiatAmount.isBlank() && isPositive(price) && isPositive(cryptoAmount) -> Field.FIAT
        else -> null
    }

    /** All three values, completed from exactly two filled inputs; null when not (yet) valid. */
    fun computed(): ManualEntryValues? =
        ManualEntryMath.complete(parse(price), parse(cryptoAmount), parse(fiatAmount))
}

private fun BigDecimal.display(): String = stripTrailingZeros().toPlainString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualEntryFields(
    state: ManualEntryFormState,
    onPriceChange: (String) -> Unit,
    onCryptoChange: (String) -> Unit,
    onFiatChange: (String) -> Unit,
    onDateChange: (Long) -> Unit,
    crypto: String,
    fiat: String,
    modifier: Modifier = Modifier
) {
    val derived = state.derivedField()
    val computed = if (derived != null) state.computed() else null
    var showDatePicker by remember { mutableStateOf(false) }
    val dateFormatter = remember {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    }
    val decimalKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    @Composable
    fun numberField(
        field: ManualEntryFormState.Field,
        value: String,
        label: String,
        tag: String,
        onChange: (String) -> Unit
    ) {
        val isDerived = derived == field
        val shown = if (isDerived) {
            computed?.let {
                when (field) {
                    ManualEntryFormState.Field.PRICE -> it.price
                    ManualEntryFormState.Field.CRYPTO -> it.cryptoAmount
                    ManualEntryFormState.Field.FIAT -> it.fiatAmount
                }.display()
            } ?: ""
        } else value
        OutlinedTextField(
            value = shown,
            onValueChange = { if (!isDerived) onChange(normalizeDecimalInput(it, shown)) },
            visualTransformation = AmountVisualTransformation,
            readOnly = isDerived,
            label = { Text(label) },
            supportingText = if (isDerived) {
                { Text(stringResource(R.string.manual_entry_computed_hint)) }
            } else null,
            singleLine = true,
            keyboardOptions = decimalKeyboard,
            modifier = Modifier.fillMaxWidth().testTag(tag)
        )
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        numberField(
            ManualEntryFormState.Field.PRICE, state.price,
            stringResource(R.string.manual_entry_price, crypto), ManualEntryTags.PRICE, onPriceChange
        )
        numberField(
            ManualEntryFormState.Field.CRYPTO, state.cryptoAmount,
            stringResource(R.string.manual_entry_amount, crypto), ManualEntryTags.CRYPTO, onCryptoChange
        )
        numberField(
            ManualEntryFormState.Field.FIAT, state.fiatAmount,
            stringResource(R.string.manual_entry_paid, fiat), ManualEntryTags.FIAT, onFiatChange
        )

        val dateText = state.acquiredAtMillis?.let { dateFormatter.format(Instant.ofEpochMilli(it)) } ?: ""
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = dateText,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.manual_entry_date)) },
                trailingIcon = { Icon(Icons.Default.CalendarToday, contentDescription = null) },
                supportingText = if (state.acquiredAtMillis == null && state.computed() != null) {
                    { Text(stringResource(R.string.manual_entry_date_required_hint)) }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag(ManualEntryTags.DATE)
            )
            // Overlay catches taps; a read-only text field does not forward clicks.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showDatePicker = true }
            )
        }
    }

    if (showDatePicker) {
        val todayUtcMillis = LocalDate.now().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.acquiredAtMillis?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                    .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            } ?: todayUtcMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtcMillis
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { utc ->
                        val day = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        onDateChange(day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.common_done)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

