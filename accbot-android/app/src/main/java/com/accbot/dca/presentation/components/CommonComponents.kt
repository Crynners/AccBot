package com.accbot.dca.presentation.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accbot.dca.R
import com.accbot.dca.domain.model.*
import com.accbot.dca.presentation.ui.theme.Error
import com.accbot.dca.presentation.ui.theme.accentColor
import com.accbot.dca.presentation.ui.theme.successColor
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.accbot.dca.presentation.utils.DateFormatters
import com.accbot.dca.presentation.utils.NumberFormatters
import java.math.BigDecimal
import java.time.Instant

// ============================================
// Top App Bar
// ============================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccBotTopAppBar(
    title: String,
    onNavigateBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold
            )
        },
        navigationIcon = {
            if (onNavigateBack != null) {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        )
    )
}

// ============================================
// Plan Card
// ============================================

@Composable
fun PlanCard(
    plan: DcaPlan,
    onClick: () -> Unit,
    onToggle: (() -> Unit)? = null,
    showToggle: Boolean = true
) {
    val successCol = successColor()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CryptoIcon(crypto = plan.crypto)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "${plan.crypto}/${plan.fiat}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${plan.amount} ${plan.fiat} • ${stringResource(plan.frequency.displayNameRes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = plan.exchange.displayName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (showToggle && onToggle != null) {
                Switch(
                    checked = plan.isEnabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = successCol,
                        checkedTrackColor = successCol.copy(alpha = 0.5f)
                    )
                )
            } else {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@DrawableRes
fun getCryptoIconRes(crypto: String): Int? = when (crypto.uppercase()) {
    "BTC" -> R.drawable.ic_crypto_btc
    "ETH" -> R.drawable.ic_crypto_eth
    "BNB" -> R.drawable.ic_crypto_bnb
    "SOL" -> R.drawable.ic_crypto_sol
    "LTC" -> R.drawable.ic_crypto_ltc
    "ADA" -> R.drawable.ic_crypto_ada
    "DOT" -> R.drawable.ic_crypto_dot
    "XNO" -> R.drawable.ic_crypto_xno
    else -> null
}

@DrawableRes
fun getFiatIconRes(fiat: String): Int? = when (fiat.uppercase()) {
    "EUR" -> R.drawable.ic_fiat_eur
    "USD" -> R.drawable.ic_fiat_usd
    "CZK" -> R.drawable.ic_fiat_czk
    "GBP" -> R.drawable.ic_fiat_gbp
    "USDT" -> R.drawable.ic_fiat_usdt
    "USDC" -> R.drawable.ic_fiat_usdc
    else -> null
}

@Composable
fun CryptoIcon(
    crypto: String,
    size: Int = 48
) {
    if (crypto.uppercase() == "BTC") {
        BtcIcon(size = size)
        return
    }
    val iconRes = getCryptoIconRes(crypto)
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (iconRes != null) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = crypto,
                modifier = Modifier.size((size * 0.75f).dp),
                contentScale = ContentScale.Fit
            )
        } else {
            Text(
                text = crypto.take(1),
                fontWeight = FontWeight.Bold,
                fontSize = (size / 2.4).sp,
                color = successColor()
            )
        }
    }
}

@Composable
private fun BtcIcon(size: Int = 48) {
    val iconSize = (size * 0.75f).dp
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(CircleShape)
                .background(Color(0xFFF7931A)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "\u20BF",
                fontWeight = FontWeight.Bold,
                fontSize = (size * 0.75f / 1.8f).sp,
                color = Color.White
            )
        }
    }
}

// ============================================
// Transaction Card
// ============================================

@Composable
fun TransactionCard(
    transaction: Transaction,
    onClick: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier
            ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TransactionStatusIcon(status = transaction.status)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "${NumberFormatters.crypto(transaction.cryptoAmount)} ${transaction.crypto}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${NumberFormatters.fiat(transaction.fiatAmount)} ${transaction.fiat}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = transaction.exchange.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = DateFormatters.transactionDateTime.format(transaction.executedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun TransactionStatusIcon(status: TransactionStatus) {
    val successCol = successColor()
    val accentCol = accentColor()
    val (icon, color) = when (status) {
        TransactionStatus.COMPLETED -> Icons.Default.CheckCircle to successCol
        TransactionStatus.FAILED -> Icons.Default.Error to Error
        TransactionStatus.PENDING -> Icons.Default.Schedule to accentCol
        TransactionStatus.PARTIAL -> Icons.Default.RemoveCircle to Color(0xFFFFA500)
        TransactionStatus.PARTIAL_CANCELLED -> Icons.Default.Cancel to Color(0xFFFFA500)
        TransactionStatus.CANCELLED -> Icons.Default.Cancel to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = status.name,
            tint = color,
            modifier = Modifier.size(20.dp)
        )
    }
}

// ============================================
// Exchange Card
// ============================================

@Composable
fun ExchangeCard(
    exchange: Exchange,
    isConnected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null
) {
    val successCol = successColor()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExchangeAvatar(
                    exchange = exchange,
                    size = 48.dp,
                    isConnected = isConnected
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = exchange.displayName,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isConnected) stringResource(R.string.common_connected) else stringResource(R.string.common_not_connected),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isConnected) successCol else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (isConnected && onRemove != null) {
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.common_remove),
                        tint = Error
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ============================================
// Stat Card
// ============================================

@Composable
fun StatCard(
    title: String,
    value: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val accentCol = accentColor()
    val successCol = successColor()
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentCol,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = successCol
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ============================================
// State Components
// ============================================

@Composable
fun EmptyState(
    icon: ImageVector = Icons.Default.Inbox,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun LoadingState(
    message: String = stringResource(R.string.common_loading)
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            color = accentColor()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Error,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = Error
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.common_error_title),
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.common_retry))
            }
        }
    }
}

// ============================================
// Section Header
// ============================================

@Composable
fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        if (action != null && onAction != null) {
            FilledTonalIconButton(
                onClick = onAction,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = accentColor().copy(alpha = 0.15f),
                    contentColor = accentColor()
                )
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = action,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ============================================
// Chip Group (crypto/fiat selection with icons)
// ============================================

@Composable
fun ChipGroup(
    options: List<String>,
    selectedOption: String,
    onOptionSelected: (String) -> Unit,
    iconResolver: ((String) -> Int?)? = null
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        options.forEach { option ->
            val iconRes = iconResolver?.invoke(option)
            SelectableChip(
                text = option,
                selected = option == selectedOption,
                onClick = { onOptionSelected(option) },
                leadingIcon = if (iconRes != null) {
                    {
                        Image(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                } else null
            )
        }
    }
}

// ============================================
// Frequency Dropdown
// ============================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrequencyDropdown(
    selectedFrequency: DcaFrequency,
    onFrequencySelected: (DcaFrequency) -> Unit,
    frequencies: List<DcaFrequency> = DcaFrequency.entries.toList()
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = stringResource(selectedFrequency.displayNameRes),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(),
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            frequencies.forEach { frequency ->
                DropdownMenuItem(
                    text = { Text(stringResource(frequency.displayNameRes)) },
                    onClick = {
                        onFrequencySelected(frequency)
                        expanded = false
                    },
                    leadingIcon = if (frequency == selectedFrequency) {
                        { Icon(Icons.Default.Check, contentDescription = null, tint = successColor()) }
                    } else null
                )
            }
        }
    }
}

// ============================================
// Section Title
// ============================================

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    )
}

// ============================================
// Amount Input with Presets
// ============================================

/**
 * Amount input field with quick preset chips.
 * Used in both AddPlanScreen and onboarding FirstPlanScreen.
 */
@Composable
fun AmountInputWithPresets(
    amount: String,
    onAmountChange: (String) -> Unit,
    fiat: String,
    minOrderSize: BigDecimal?,
    amountBelowMinimum: Boolean
) {
    val quickAmounts = remember(minOrderSize) {
        val allAmounts = listOf("5", "10", "25", "50", "100")
        if (minOrderSize != null) allAmounts.filter { it.toBigDecimal() >= minOrderSize }
        else allAmounts
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            quickAmounts.forEach { preset ->
                SelectableChip(
                    text = "$preset $fiat",
                    selected = amount == preset,
                    onClick = { onAmountChange(preset) }
                )
            }
        }

        OutlinedTextField(
            value = amount,
            onValueChange = { onAmountChange(normalizeDecimalInput(it, amount)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.common_amount)) },
            suffix = { Text(fiat) },
            visualTransformation = AmountVisualTransformation,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            isError = amountBelowMinimum,
            supportingText = minOrderSize?.let { min ->
                {
                    Text(
                        text = stringResource(R.string.min_order_size, min.stripTrailingZeros().toPlainString(), fiat),
                        color = if (amountBelowMinimum) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}
