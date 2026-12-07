package com.accbot.dca.presentation.screens.plans

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.accbot.dca.R
import com.accbot.dca.domain.model.Transaction
import com.accbot.dca.domain.usecase.ManualEntryValues
import com.accbot.dca.presentation.components.ManualEntryFields
import com.accbot.dca.presentation.components.ManualEntryFormState
import java.math.BigDecimal

/** Add ([entry] null) or edit/delete a manual entry (opening position) of a plan. */
@Composable
fun ManualEntryDialog(
    crypto: String,
    fiat: String,
    entry: Transaction?,
    onSave: (values: ManualEntryValues, acquiredAtMillis: Long, onResult: (String?) -> Unit) -> Unit,
    onDelete: (Transaction) -> Unit,
    onDismiss: () -> Unit
) {
    var state by remember {
        mutableStateOf(
            if (entry == null) {
                ManualEntryFormState(acquiredAtMillis = System.currentTimeMillis())
            } else {
                // Price and amount are the inputs, the paid amount is derived from them.
                ManualEntryFormState(
                    price = entry.price.stripTrailingZeros().toPlainString(),
                    cryptoAmount = entry.cryptoAmount.stripTrailingZeros().toPlainString(),
                    acquiredAtMillis = entry.executedAt.toEpochMilli()
                )
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val values = state.computed()
    val acquiredAt = state.acquiredAtMillis

    if (confirmDelete && entry != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.manual_entry_delete_title)) },
            text = { Text(stringResource(R.string.manual_entry_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(entry)
                    onDismiss()
                }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (entry == null) R.string.manual_entry_add else R.string.manual_entry_edit))
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.manual_entry_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                ManualEntryFields(
                    state = state,
                    onPriceChange = { state = state.copy(price = it); error = null },
                    onCryptoChange = { state = state.copy(cryptoAmount = it); error = null },
                    onFiatChange = { state = state.copy(fiatAmount = it); error = null },
                    onDateChange = { state = state.copy(acquiredAtMillis = it); error = null },
                    crypto = crypto,
                    fiat = fiat
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && values != null && acquiredAt != null && values.price > BigDecimal.ZERO,
                onClick = {
                    if (values == null || acquiredAt == null) return@TextButton
                    saving = true
                    onSave(values, acquiredAt) { message ->
                        saving = false
                        if (message == null) onDismiss() else error = message
                    }
                }
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            Row {
                if (entry != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        }
    )
}
