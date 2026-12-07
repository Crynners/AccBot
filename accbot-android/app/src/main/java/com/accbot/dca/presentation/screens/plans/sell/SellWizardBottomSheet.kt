package com.accbot.dca.presentation.screens.plans.sell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.accbot.dca.presentation.components.AmountVisualTransformation
import com.accbot.dca.presentation.components.normalizeDecimalInput
import com.accbot.dca.presentation.components.normalizeSignedDecimalInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.accbot.dca.R
import com.accbot.dca.domain.usecase.SellValidation
import com.accbot.dca.presentation.ui.theme.Error
import com.accbot.dca.presentation.ui.theme.successColor
import com.accbot.dca.presentation.utils.NumberFormatters
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

@Composable
private fun SellValidation.HardError.localizedText(): String = when (this) {
    SellValidation.HardError.AmountMustBePositive ->
        stringResource(R.string.sell_validation_amount_must_be_positive)
    SellValidation.HardError.PriceMustBePositive ->
        stringResource(R.string.sell_validation_price_must_be_positive)
    is SellValidation.HardError.MinOrderTooLow ->
        stringResource(R.string.sell_validation_min_order_too_low, NumberFormatters.fiat(minOrderFiat))
    is SellValidation.HardError.InsufficientInventory ->
        stringResource(R.string.sell_validation_insufficient_inventory, NumberFormatters.crypto(available))
    is SellValidation.HardError.LadderCountOutOfRange ->
        stringResource(R.string.sell_wizard_ladder_error_count_max, max)
    is SellValidation.HardError.LadderLegBelowMin ->
        stringResource(
            R.string.sell_wizard_ladder_error_below_min,
            NumberFormatters.fiat(smallestFiat), "", NumberFormatters.fiat(minOrderFiat)
        )
    SellValidation.HardError.LadderOrderInvalid ->
        stringResource(R.string.sell_wizard_ladder_error_invalid_order)
    SellValidation.HardError.SellsDisabled ->
        stringResource(R.string.sell_validation_sells_disabled)
}

@Composable
private fun LadderError.localizedText(): String = when (this) {
    LadderError.AvgRequired ->
        stringResource(R.string.sell_wizard_ladder_error_avg_required)
    LadderError.AmountMustBePositive ->
        stringResource(R.string.sell_wizard_ladder_error_amount_positive)
    LadderError.CountMin2 ->
        stringResource(R.string.sell_wizard_ladder_error_count_min2)
    is LadderError.CountMaxExceeded ->
        stringResource(R.string.sell_wizard_ladder_error_count_max, max)
    LadderError.ToMustExceedFrom ->
        stringResource(R.string.sell_wizard_ladder_error_to_must_exceed_from)
    LadderError.Insufficient ->
        stringResource(R.string.sell_wizard_ladder_error_insufficient)
    LadderError.InvalidOrder ->
        stringResource(R.string.sell_wizard_ladder_error_invalid_order)
    is LadderError.BelowMin -> stringResource(
        R.string.sell_wizard_ladder_error_below_min,
        NumberFormatters.fiat(smallest), fiat, NumberFormatters.fiat(min)
    )
    is LadderError.NetTargetUnreachable -> when {
        maxNet != null -> stringResource(
            R.string.sell_wizard_ladder_error_net_unreachable_max,
            NumberFormatters.fiat(maxNet), fiat
        )
        minNet != null -> stringResource(
            R.string.sell_wizard_ladder_error_net_unreachable_min,
            NumberFormatters.fiat(minNet), fiat
        )
        else -> stringResource(R.string.sell_wizard_ladder_error_to_must_exceed_from)
    }
}

/**
 * Two-step bottom sheet for placing a limit sell order:
 *  1. INPUT - amount + price with quick-set chips, live validations and summary
 *  2. CONFIRM - read-only summary + warning + submit
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellWizardBottomSheet(
    planId: Long,
    onDismiss: () -> Unit,
    viewModel: SellWizardViewModel = hiltViewModel()
) {
    val sessionId = rememberSaveable(planId) { UUID.randomUUID().toString() }
    LaunchedEffect(planId, sessionId) { viewModel.openSession(planId, sessionId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val dismissWizard: () -> Unit = {
        if (!state.submitting) {
            viewModel.onDismissed()
            onDismiss()
        }
    }

    LaunchedEffect(state.dismissRequested) {
        if (state.dismissRequested) {
            viewModel.consumeDismiss()
            viewModel.onDismissed()
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = dismissWizard,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !state.submitting,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.statusBarsPadding()) {
                when (state.step) {
                    SellWizardViewModel.Step.INPUT -> SellInputStep(state, viewModel, dismissWizard)
                    SellWizardViewModel.Step.CONFIRM -> SellConfirmStep(state, viewModel)
                }
            }
        }
    }

    state.ladderOutcome?.let { outcome ->
        AlertDialog(
            onDismissRequest = viewModel::consumeLadderOutcome,
            title = { Text(stringResource(R.string.sell_wizard_ladder_dialog_title)) },
            text = {
                Text(
                    if (outcome.reason == null) {
                        stringResource(R.string.sell_wizard_ladder_outcome_all, outcome.placed)
                    } else {
                        stringResource(
                            R.string.sell_wizard_ladder_outcome_partial,
                            outcome.placed, outcome.total, outcome.reason
                        )
                    }
                )
            },
            confirmButton = {
                Button(onClick = viewModel::consumeLadderOutcome) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SellInputStep(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel,
    onDismiss: () -> Unit
) {
    val amountError = state.validations.filterIsInstance<SellValidation.HardError>()
        .firstOrNull { it.field == SellValidation.Field.AMOUNT }
    val priceError = state.validations.filterIsInstance<SellValidation.HardError>()
        .firstOrNull { it.field == SellValidation.Field.PRICE }
    val netError = state.validations.filterIsInstance<SellValidation.HardError>()
        .firstOrNull { it.field == SellValidation.Field.NET }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        SellWizardHeader(state, onDismiss)
        if (state.initializing) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return
        }
        UncertainLockSection(state, vm)
        Spacer(Modifier.height(12.dp))
        SellInfoBlock(state)
        // Basic mode is just amount + price. The average buy price only shows up front
        // when AccBot can't compute it (the profit maths needs it); everything else
        // (manual average, net target, sell ladder) lives under "Advanced".
        val avgRequired = state.avgBuyPriceAuto == null || state.inventoryDeficit > BigDecimal.ZERO
        var advancedExpanded by rememberSaveable { mutableStateOf(state.avgBuyPriceManual) }
        if (avgRequired) {
            Spacer(Modifier.height(12.dp))
            AvgBuyField(state, vm)
        }
        Spacer(Modifier.height(16.dp))
        AmountField(state, vm, amountError)
        if (state.ladderEnabled) {
            Spacer(Modifier.height(12.dp))
            LadderControls(state = state, vm = vm)
            Spacer(Modifier.height(16.dp))
            NetField(state, vm, netError)
        } else {
            Spacer(Modifier.height(16.dp))
            PriceField(state, vm, priceError)
            OrderSummary(state)
        }
        Spacer(Modifier.height(12.dp))
        AdvancedHeader(expanded = advancedExpanded, onToggle = { advancedExpanded = !advancedExpanded })
        AnimatedVisibility(visible = advancedExpanded) {
            Column {
                LadderModeRow(state, vm)
                if (!avgRequired) {
                    Spacer(Modifier.height(8.dp))
                    AvgBuyField(state, vm)
                }
                if (!state.ladderEnabled) {
                    Spacer(Modifier.height(12.dp))
                    NetField(state, vm, netError)
                }
            }
        }
        LossBannerSection(state)
        Spacer(Modifier.height(8.dp))
        ValidationsList(state)
        if (state.validationFailed) {
            Text(
                text = stringResource(R.string.sell_wizard_validation_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = vm::proceedToConfirm,
            enabled = state.canProceed,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.sell_wizard_proceed))
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun SellWizardHeader(state: SellWizardViewModel.UiState, onDismiss: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onDismiss) {
            Icon(Icons.Default.Close, contentDescription = null)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.sell_wizard_title, state.crypto, state.fiat),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = state.exchangeName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SellInfoBlock(state: SellWizardViewModel.UiState) {
    InfoRow(
        stringResource(R.string.sell_wizard_spot_price),
        state.spotPrice?.let { "${NumberFormatters.fiat(it)} ${state.fiat}" } ?: "-"
    )
    InfoRow(
        stringResource(R.string.sell_wizard_available),
        "${NumberFormatters.crypto(state.availableToSell)} ${state.crypto}"
    )
    if (state.inventoryDeficit > BigDecimal.ZERO) {
        Spacer(Modifier.height(4.dp))
        WarningBanner(
            stringResource(
                R.string.sell_wizard_inventory_deficit,
                "${NumberFormatters.crypto(state.inventoryDeficit)} ${state.crypto}"
            )
        )
    }
}

@Composable
private fun AvgBuyField(state: SellWizardViewModel.UiState, vm: SellWizardViewModel) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.sell_wizard_avg_buy),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Filled.Info,
                contentDescription = stringResource(R.string.sell_wizard_avg_buy_info_title),
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.sell_wizard_avg_buy_info_title)) },
            text = { Text(stringResource(R.string.sell_wizard_avg_buy_info_text)) },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text(stringResource(android.R.string.ok)) }
            }
        )
    }
    OutlinedTextField(
        value = state.avgBuyPriceInput,
        onValueChange = { vm.setAvgBuyPrice(normalizeDecimalInput(it, state.avgBuyPriceInput)) },
        visualTransformation = AmountVisualTransformation,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.avgBuyPriceManual && state.avgBuyPriceAuto != null) {
                    AssistChip(
                        onClick = vm::resetAvgBuyPrice,
                        label = { Text(stringResource(R.string.sell_wizard_avg_buy_reset)) },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
                Text(
                    text = state.fiat,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        supportingText = {
            Text(
                when {
                    state.avgBuyPriceAuto == null && state.avgBuyPriceInput.isBlank() ->
                        stringResource(R.string.sell_wizard_avg_buy_helper_required)
                    state.avgBuyPriceManual ->
                        stringResource(R.string.sell_wizard_avg_buy_helper_manual)
                    else -> stringResource(
                        R.string.sell_wizard_avg_buy_helper_auto,
                        NumberFormatters.crypto(state.availableToSell),
                        state.crypto
                    )
                }
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
}

@Composable
private fun AmountField(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel,
    amountError: SellValidation.HardError?
) {
    Text(
        stringResource(R.string.sell_wizard_amount),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = state.amountInput,
        onValueChange = { vm.setAmount(normalizeDecimalInput(it, state.amountInput)) },
        visualTransformation = AmountVisualTransformation,
        isError = amountError != null,
        supportingText = {
            val pctText = state.summary?.amountPct
            when {
                amountError != null -> Text(amountError.localizedText(), color = MaterialTheme.colorScheme.error)
                pctText != null -> Text(stringResource(R.string.sell_wizard_amount_pct_hint, formatPct(pctText)))
            }
        },
        trailingIcon = {
            Text(
                text = state.crypto,
                modifier = Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val allLabel = stringResource(R.string.sell_wizard_amount_all)
        listOf(25 to "25 %", 50 to "50 %", 75 to "75 %", 100 to allLabel).forEach { (pct, label) ->
            AssistChip(
                onClick = { vm.setAmountPct(pct) },
                label = { Text(label, maxLines = 1, softWrap = false) }
            )
        }
    }
}

@Composable
private fun AdvancedHeader(expanded: Boolean, onToggle: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.sell_wizard_advanced),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.sell_wizard_advanced_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = stringResource(if (expanded) R.string.common_collapse else R.string.common_expand)
        )
    }
}

@Composable
private fun LadderModeRow(state: SellWizardViewModel.UiState, vm: SellWizardViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { vm.setLadderEnabled(!state.ladderEnabled) }
    ) {
        Checkbox(
            checked = state.ladderEnabled,
            onCheckedChange = vm::setLadderEnabled
        )
        Text(stringResource(R.string.sell_wizard_ladder_enable))
    }
}

@Composable
private fun PriceField(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel,
    priceError: SellValidation.HardError?
) {
    Text(
        stringResource(R.string.sell_wizard_limit_price),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = state.priceInput,
        onValueChange = { vm.setPrice(normalizeDecimalInput(it, state.priceInput)) },
        visualTransformation = AmountVisualTransformation,
        isError = priceError != null,
        supportingText = priceError?.let { err ->
            { Text(err.localizedText(), color = MaterialTheme.colorScheme.error) }
        },
        trailingIcon = {
            Text(
                text = state.fiat,
                modifier = Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AssistChip(
            onClick = vm::setPriceSpot,
            label = { Text(stringResource(R.string.sell_wizard_chip_spot), maxLines = 1, softWrap = false) },
            enabled = state.spotPrice != null
        )
        listOf(10, 25, 50).forEach { pct ->
            AssistChip(
                onClick = { vm.setPriceAvgPlus(pct) },
                label = { Text("+$pct %", maxLines = 1, softWrap = false) },
                enabled = state.avgBuyPrice != null
            )
        }
    }
}

@Composable
private fun NetField(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel,
    netError: SellValidation.HardError?
) {
    Text(
        stringResource(R.string.sell_wizard_net_fiat),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = state.netInput,
        onValueChange = {
            val v = normalizeDecimalInput(it, state.netInput)
            if (state.ladderEnabled) vm.setLadderNetTarget(v) else vm.setNetFiat(v)
        },
        visualTransformation = AmountVisualTransformation,
        isError = !state.ladderEnabled && netError != null,
        supportingText = netError?.takeIf { !state.ladderEnabled }?.let { err ->
            { Text(err.localizedText(), color = MaterialTheme.colorScheme.error) }
        },
        trailingIcon = {
            Text(
                text = state.fiat,
                modifier = Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    // Single-order mode already shows the same profit in the always-visible OrderSummary row.
    if (state.ladderEnabled) run {
        val profit: BigDecimal?
        val pct: BigDecimal?
        run {
            val totalAmount = state.ladderPreview.fold(BigDecimal.ZERO) { acc, o -> acc + o.cryptoAmount }
            val totalNet = LadderGenerator.totalNetProceeds(state.ladderPreview, state.feeRate)
            profit = if (state.ladderPreview.isEmpty()) null else SellProfit.profit(totalAmount, totalNet, state.avgBuyPrice)
            pct = SellProfit.profitPct(totalAmount, profit, state.avgBuyPrice)
        }
        if (profit != null && pct != null) {
            Text(
                stringResource(R.string.sell_wizard_net_profit_line, signedFiat(profit), state.fiat, signedPct(pct)),
                style = MaterialTheme.typography.bodySmall,
                color = profitColor(profit) ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
    if (!state.ladderEnabled) {
        Text(
            stringResource(R.string.sell_wizard_net_preset_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        Row(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val presetEnabled = state.avgBuyPrice != null && state.amountInput.toBigDecimalOrNull() != null
            listOf(0.10 to "+10 %", 0.20 to "+20 %", 0.50 to "+50 %", 1.00 to "+100 %").forEach { (factor, label) ->
                AssistChip(
                    onClick = { vm.applyNetProfitPreset(factor) },
                    label = { Text(label, maxLines = 1, softWrap = false) },
                    enabled = presetEnabled
                )
            }
        }
    }
}

@Composable
private fun OrderSummary(state: SellWizardViewModel.UiState) {
    val s = state.summary ?: return
    Spacer(Modifier.height(16.dp))
    Text(
        stringResource(R.string.sell_wizard_summary),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(4.dp))
    InfoRow(
        stringResource(R.string.sell_wizard_proceeds),
        "${NumberFormatters.fiat(s.proceeds)} ${state.fiat}"
    )
    if (state.feeRate > BigDecimal.ZERO) {
        val feePct = formatLocalePlain(state.feeRate.multiply(BigDecimal(100)), 2)
        InfoRow(
            stringResource(R.string.sell_wizard_summary_fee),
            "-${NumberFormatters.fiat(s.feeAmount)} ${state.fiat} ($feePct %)"
        )
        InfoRow(
            stringResource(R.string.sell_wizard_summary_net_proceeds),
            "${NumberFormatters.fiat(s.netProceeds)} ${state.fiat}"
        )
    }
    if (s.netProfit != null && s.netProfitPct != null) {
        InfoRow(
            label = stringResource(R.string.sell_wizard_summary_net_profit),
            value = "${signedFiat(s.netProfit)} ${state.fiat} (${signedPct(s.netProfitPct)})",
            color = when {
                s.netProfit > BigDecimal.ZERO -> successColor()
                s.netProfit < BigDecimal.ZERO -> Error
                else -> null
            }
        )
        val target = state.targetProfitAmount
        if (target != null && target > BigDecimal.ZERO && s.totalProgress != null && s.targetProgressPct != null) {
            InfoRow(
                stringResource(R.string.sell_wizard_summary_target_progress),
                "${NumberFormatters.fiat(s.totalProgress)} / ${NumberFormatters.fiat(target)} ${state.fiat} (${s.targetProgressPct} %)"
            )
        }
    }
}

@Composable
private fun LossBannerSection(state: SellWizardViewModel.UiState) {
    val loss = state.validations.filterIsInstance<SellValidation.LossWarning>().firstOrNull() ?: return
    Spacer(Modifier.height(8.dp))
    if (state.ladderEnabled) {
        LossBanner(
            stringResource(
                R.string.sell_wizard_ladder_loss_warning,
                loss.affectedCount,
                NumberFormatters.fiat(loss.lossFiat),
                state.fiat
            )
        )
    } else {
        val isPriceBelowAvg = state.priceInput.toBigDecimalOrNull()?.let { p ->
            state.avgBuyPrice?.let { avg -> p < avg }
        } ?: false
        LossBanner(
            stringResource(
                if (isPriceBelowAvg) R.string.sell_wizard_loss_below_buy
                else R.string.sell_wizard_loss_after_fee,
                NumberFormatters.fiat(loss.lossFiat),
                state.fiat
            )
        )
    }
}

/**
 * Generic-tagged hard errors render here; field-tagged errors live under their input.
 * LossWarning is rendered by [LossBannerSection], not in the generic list.
 */
@Composable
private fun ValidationsList(state: SellWizardViewModel.UiState) {
    state.validations.forEach { v ->
        when (v) {
            is SellValidation.HardError -> if (v.field == SellValidation.Field.GENERIC) {
                Text(
                    text = v.localizedText(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            is SellValidation.InstantFillInfo -> InfoBanner(
                if (state.ladderEnabled) {
                    stringResource(
                        R.string.sell_wizard_ladder_instant_fill_warning,
                        v.affectedCount,
                        NumberFormatters.fiat(v.spot),
                        state.fiat
                    )
                } else {
                    stringResource(R.string.sell_wizard_instant_fill_warning, NumberFormatters.fiat(v.spot), state.fiat)
                }
            )
            is SellValidation.FarFromMarketWarning -> WarningBanner(
                if (state.ladderEnabled) {
                    stringResource(R.string.sell_wizard_ladder_far_from_market_warning, v.affectedCount)
                } else {
                    stringResource(R.string.sell_wizard_far_from_market_warning)
                }
            )
            is SellValidation.LossWarning -> { /* shown via LossBanner in summary section */ }
        }
    }
}

@Composable
private fun UncertainLockSection(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel
) {
    val uncertain = state.submissionState as? SellWizardViewModel.SubmissionState.Uncertain ?: return
    Spacer(Modifier.height(8.dp))
    val msg = if (uncertain.isLadder) {
        stringResource(
            R.string.sell_wizard_uncertain_ladder_text,
            uncertain.placedCount,
            uncertain.totalCount,
            uncertain.placedCount + 1,
            uncertain.reason,
            state.exchangeName
        )
    } else {
        stringResource(
            R.string.sell_wizard_uncertain_single_text,
            uncertain.reason,
            state.exchangeName
        )
    }
    LossBanner(msg)
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = vm::resolveUncertainSubmission,
        enabled = !state.resolvingUncertain,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (state.resolvingUncertain) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(stringResource(R.string.sell_wizard_uncertain_resolve_action))
    }
}

@Composable
private fun SellConfirmStep(
    state: SellWizardViewModel.UiState,
    vm: SellWizardViewModel
) {
    val amountBD = state.amountInput.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val priceBD = state.priceInput.toBigDecimalOrNull() ?: BigDecimal.ZERO
    val proceeds = (amountBD * priceBD).setScale(2, RoundingMode.HALF_UP)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::back, enabled = !state.submitting) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text(
                stringResource(R.string.sell_wizard_confirm_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        UncertainLockSection(state, vm)

        Spacer(Modifier.height(12.dp))

        SummaryRow(stringResource(R.string.sell_wizard_confirm_exchange), state.exchangeName)
        SummaryRow(stringResource(R.string.sell_wizard_confirm_plan), state.planName)
        SummaryRow(stringResource(R.string.sell_wizard_confirm_side), stringResource(R.string.sell_wizard_confirm_side_sell))
        if (state.ladderEnabled) {
            SummaryRow(
                stringResource(R.string.sell_wizard_ladder_count),
                "${state.ladderPreview.size}"
            )
            SummaryRow(stringResource(R.string.sell_wizard_confirm_amount), "${NumberFormatters.crypto(amountBD)} ${state.crypto}")
            Spacer(Modifier.height(8.dp))
            LadderPreviewTable(
                preview = state.ladderPreview,
                avg = state.avgBuyPrice,
                feeRate = state.feeRate,
                fiat = state.fiat
            )
        } else {
            SummaryRow(stringResource(R.string.sell_wizard_confirm_amount), "${NumberFormatters.crypto(amountBD)} ${state.crypto}")
            SummaryRow(stringResource(R.string.sell_wizard_confirm_limit_price), "${NumberFormatters.fiat(priceBD)} ${state.fiat}")
            SummaryRow(
                stringResource(R.string.sell_wizard_confirm_proceeds),
                "${NumberFormatters.fiat(state.summary?.netProceeds ?: proceeds)} ${state.fiat}"
            )
            val confirmProfit = state.summary?.netProfit
            val confirmPct = state.summary?.netProfitPct
            SummaryRow(
                stringResource(R.string.sell_wizard_confirm_profit),
                if (confirmProfit != null && confirmPct != null) {
                    "${signedFiat(confirmProfit)} ${state.fiat} (${signedPct(confirmPct)})"
                } else "-",
                valueColor = confirmProfit?.let { profitColor(it) }
            )
        }

        LossBannerSection(state)
        ValidationsList(state)

        Spacer(Modifier.height(16.dp))
        WarningBanner(
            stringResource(R.string.sell_wizard_confirm_warning, state.exchangeName)
        )

        state.submitError?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = vm::back,
                enabled = !state.submitting,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(R.string.sell_wizard_back))
            }
            Button(
                onClick = { vm.submit() },
                enabled = state.canSubmit,
                modifier = Modifier.weight(1f)
            ) {
                val submittingState = state.submissionState as? SellWizardViewModel.SubmissionState.Submitting
                if (state.submitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = LocalContentColor.current
                    )
                    if (submittingState != null && submittingState.totalCount > 1) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(
                                R.string.sell_wizard_submitting_progress,
                                submittingState.placedSoFar,
                                submittingState.totalCount
                            )
                        )
                    }
                } else {
                    Text(stringResource(R.string.sell_wizard_submit))
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }

    if (state.showTimeoutDialog) {
        val uncertain = state.submissionState as? SellWizardViewModel.SubmissionState.Uncertain
        val dialogText = when {
            uncertain != null && uncertain.isLadder -> stringResource(
                R.string.sell_wizard_uncertain_ladder_text,
                uncertain.placedCount,
                uncertain.totalCount,
                uncertain.placedCount + 1,
                uncertain.reason,
                state.exchangeName
            )
            uncertain != null -> stringResource(
                R.string.sell_wizard_uncertain_single_text,
                uncertain.reason,
                state.exchangeName
            )
            else -> stringResource(R.string.sell_wizard_timeout_text)
        }
        AlertDialog(
            onDismissRequest = vm::dismissTimeoutDialog,
            title = { Text(stringResource(R.string.sell_wizard_timeout_title)) },
            text = { Text(dialogText) },
            confirmButton = {
                Button(onClick = vm::resolveUncertainSubmission) {
                    Text(stringResource(R.string.sell_wizard_uncertain_resolve_action))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = vm::dismissTimeoutDialog) {
                    Text(stringResource(R.string.sell_wizard_uncertain_keep_locked))
                }
            }
        )
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor ?: Color.Unspecified
        )
    }
}

@Composable
internal fun InfoRow(
    label: String,
    value: String,
    color: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = color ?: LocalContentColor.current,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
internal fun InfoBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun LadderControls(state: SellWizardViewModel.UiState, vm: SellWizardViewModel) {
    val avg = state.avgBuyPrice
    Spacer(Modifier.height(12.dp))

    // Range mode toggle
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            SellWizardViewModel.LadderRangeMode.PROFIT_PCT to stringResource(R.string.sell_wizard_ladder_range_profit),
            SellWizardViewModel.LadderRangeMode.PRICE to stringResource(R.string.sell_wizard_ladder_range_price)
        ).forEach { (mode, label) ->
            com.accbot.dca.presentation.components.SelectableChip(
                text = label,
                selected = state.ladderRangeMode == mode,
                onClick = { vm.setLadderRangeMode(mode) }
            )
        }
    }

    // From / To
    Spacer(Modifier.height(8.dp))
    val rangeTransform = if (state.ladderRangeMode == SellWizardViewModel.LadderRangeMode.PRICE)
        AmountVisualTransformation else VisualTransformation.None
    val rangeError = state.ladderHardError != null
    val normalizeRange: (String, String) -> String =
        if (state.ladderRangeMode == SellWizardViewModel.LadderRangeMode.PRICE) { i, p -> normalizeDecimalInput(i, p) }
        else { i, p -> normalizeSignedDecimalInput(i, p) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.ladderFromInput,
            onValueChange = { vm.setLadderFrom(normalizeRange(it, state.ladderFromInput)) },
            label = { Text(stringResource(R.string.sell_wizard_ladder_from)) },
            visualTransformation = rangeTransform,
            isError = rangeError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        OutlinedTextField(
            value = state.ladderToInput,
            onValueChange = { vm.setLadderTo(normalizeRange(it, state.ladderToInput)) },
            label = { Text(stringResource(R.string.sell_wizard_ladder_to)) },
            visualTransformation = rangeTransform,
            isError = rangeError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
            singleLine = true
        )
    }
    state.ladderHardError?.let { err ->
        Text(
            err.localizedText(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, start = 16.dp)
        )
    }

    // Count
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = state.ladderCountInput,
        onValueChange = { vm.setLadderCount(it.filter { c -> c in '0'..'9' }) },
        label = { Text(stringResource(R.string.sell_wizard_ladder_count)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )

    // Amount mode toggle
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            LadderGenerator.AmountMode.EQUAL_CRYPTO to stringResource(R.string.sell_wizard_ladder_amount_equal_crypto),
            LadderGenerator.AmountMode.EQUAL_FIAT to stringResource(R.string.sell_wizard_ladder_amount_equal_fiat)
        ).forEach { (mode, label) ->
            com.accbot.dca.presentation.components.SelectableChip(
                text = label,
                selected = state.ladderAmountMode == mode,
                onClick = { vm.setLadderAmountMode(mode) }
            )
        }
    }

    if (state.ladderPreview.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        LadderPreviewTable(
            preview = state.ladderPreview,
            avg = avg,
            feeRate = state.feeRate,
            fiat = state.fiat
        )
    }
}

private fun formatLocalePlain(v: BigDecimal, digits: Int): String {
    val nf = java.text.NumberFormat.getNumberInstance(java.util.Locale.getDefault()).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return nf.format(v.setScale(digits, RoundingMode.HALF_UP))
}

private fun formatPct(pct: BigDecimal): String {
    val nf = java.text.NumberFormat.getNumberInstance(java.util.Locale.getDefault()).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 1
    }
    return nf.format(pct.abs())
}

/** "+1 234,00" / "-5,00" - sign is always explicit, never "+-". */
private fun signedFiat(v: BigDecimal): String =
    (if (v.signum() < 0) "-" else "+") + NumberFormatters.fiat(v.abs())

private fun signedFiatWhole(v: BigDecimal): String =
    if (v.setScale(0, RoundingMode.HALF_UP).signum() == 0) NumberFormatters.fiatWhole(BigDecimal.ZERO)
    else (if (v.signum() < 0) "-" else "+") + NumberFormatters.fiatWhole(v.abs())

private fun signedPct(v: BigDecimal): String =
    (if (v.signum() < 0) "-" else "+") + formatPct(v) + " %"

@Composable
private fun profitColor(v: BigDecimal): Color? = when {
    v.signum() > 0 -> successColor()
    v.signum() < 0 -> Error
    else -> null
}

@Composable
private fun LadderPreviewTable(
    preview: List<com.accbot.dca.domain.usecase.LadderOrder>,
    avg: BigDecimal?,
    feeRate: BigDecimal,
    fiat: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("#", modifier = Modifier.weight(0.3f), maxLines = 1, style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.sell_wizard_amount), modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.sell_wizard_limit_price), modifier = Modifier.weight(1.6f), style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.sell_wizard_ladder_table_profit), modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.sell_wizard_ladder_table_net), modifier = Modifier.weight(1.6f), style = MaterialTheme.typography.labelSmall)
        }
        androidx.compose.material3.HorizontalDivider()
        var totalNet = BigDecimal.ZERO
        var totalAmount = BigDecimal.ZERO
        preview.forEachIndexed { i, o ->
            val net = SellProfit.net(o.cryptoAmount, o.limitPrice, feeRate)
            val profit = SellProfit.profit(o.cryptoAmount, net, avg)
            val pct = SellProfit.profitPct(o.cryptoAmount, profit, avg)
            totalNet += net
            totalAmount += o.cryptoAmount
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text("${i + 1}", modifier = Modifier.weight(0.3f), maxLines = 1, style = MaterialTheme.typography.bodySmall)
                Text(NumberFormatters.crypto(o.cryptoAmount), modifier = Modifier.weight(1.4f), style = MaterialTheme.typography.bodySmall)
                Text(NumberFormatters.fiat(o.limitPrice), modifier = Modifier.weight(1.6f), style = MaterialTheme.typography.bodySmall)
                Column(modifier = Modifier.weight(1.4f)) {
                    if (profit != null && pct != null) {
                        val c = profitColor(profit.setScale(0, RoundingMode.HALF_UP)) ?: Color.Unspecified
                        Text(signedFiatWhole(profit), maxLines = 1, style = MaterialTheme.typography.bodySmall, color = c)
                        Text(signedPct(pct), maxLines = 1, style = MaterialTheme.typography.labelSmall, color = c)
                    } else {
                        Text("-", maxLines = 1, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(NumberFormatters.fiat(net), modifier = Modifier.weight(1.6f), style = MaterialTheme.typography.bodySmall)
            }
        }
        androidx.compose.material3.HorizontalDivider()
        val totalNetR = LadderGenerator.totalNetProceeds(preview, feeRate) // same total as the net field
        val totalProfit = SellProfit.profit(totalAmount, totalNetR, avg)
        val totalPct = SellProfit.profitPct(totalAmount, totalProfit, avg)
        if (totalProfit != null && totalPct != null) {
            Text(
                stringResource(
                    R.string.sell_wizard_ladder_total_with_profit,
                    NumberFormatters.fiat(totalNetR),
                    signedFiat(totalProfit),
                    fiat,
                    signedPct(totalPct)
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = profitColor(totalProfit) ?: Color.Unspecified,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else {
            Text(
                "${stringResource(R.string.sell_wizard_ladder_preview_total)}: ${NumberFormatters.fiat(totalNetR)} $fiat",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
internal fun LossBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
internal fun WarningBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}
