package com.accbot.dca.presentation.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.accbot.dca.R
import com.accbot.dca.presentation.utils.writeSharedExport
import com.accbot.dca.presentation.utils.FriendlyErrors
import com.accbot.dca.data.local.TransactionEntity
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.TransactionStatus
import com.accbot.dca.presentation.components.AccBotTopAppBar
import com.accbot.dca.presentation.components.EmptyState
import com.accbot.dca.presentation.components.SelectableChip
import com.accbot.dca.presentation.components.WarningOrange
import com.accbot.dca.presentation.ui.theme.Error
import com.accbot.dca.presentation.ui.theme.accentColor
import com.accbot.dca.presentation.ui.theme.successColor
import com.accbot.dca.presentation.utils.DateFormatters
import com.accbot.dca.presentation.utils.NumberFormatters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onNavigateBack: () -> Unit,
    onNavigateToTransactionDetails: ((Long) -> Unit)? = null,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSortMenu by remember { mutableStateOf(false) }
    var transactionToDelete by remember { mutableStateOf<TransactionEntity?>(null) }

    // Handle export data - write to file and share (UI layer handles Context)
    LaunchedEffect(uiState.exportData) {
        uiState.exportData?.let { exportData ->
            try {
                val uri = writeSharedExport(context, exportData.fileName, exportData.content)

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.history_export_transactions)))
                Toast.makeText(context, context.getString(R.string.history_export_started), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: context.getString(R.string.history_export_failed), Toast.LENGTH_SHORT).show()
            }
            viewModel.clearExportState()
        }
    }

    // Show toast on export error
    LaunchedEffect(uiState.exportError) {
        uiState.exportError?.let { error ->
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            viewModel.clearExportState()
        }
    }

    // Filter bottom sheet
    if (uiState.showFilterSheet) {
        FilterBottomSheet(
            currentFilter = uiState.filter,
            availableCryptos = uiState.availableCryptos,
            availableExchanges = uiState.availableExchanges,
            availablePlans = uiState.availablePlans,
            onApplyFilter = { filter ->
                viewModel.setFilter(filter)
                viewModel.hideFilterSheet()
            },
            onClearFilter = {
                viewModel.clearFilter()
                viewModel.hideFilterSheet()
            },
            onDismiss = { viewModel.hideFilterSheet() }
        )
    }

    // Delete transaction confirmation dialog
    transactionToDelete?.let { transaction ->
        AlertDialog(
            onDismissRequest = { transactionToDelete = null },
            title = { Text(stringResource(R.string.history_delete_confirm_title)) },
            text = { Text(stringResource(R.string.history_delete_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteTransaction(transaction)
                        transactionToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.common_delete), color = Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { transactionToDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    val hasActiveFilter = uiState.filter.crypto != null ||
            uiState.filter.exchange != null ||
            uiState.filter.status != null ||
            uiState.filter.planId != null ||
            uiState.filter.dateFrom != null ||
            uiState.filter.dateTo != null
    var showSearchBar by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            AccBotTopAppBar(
                title = stringResource(R.string.history_title),
                onNavigateBack = onNavigateBack,
                actions = {
                    // Search button
                    IconButton(onClick = {
                        showSearchBar = !showSearchBar
                        if (!showSearchBar) viewModel.setSearchQuery("")
                    }) {
                        Icon(
                            if (showSearchBar) Icons.Default.SearchOff else Icons.Default.Search,
                            contentDescription = stringResource(R.string.history_search)
                        )
                    }
                    // Sort button
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Default.SwapVert, contentDescription = stringResource(R.string.history_sort))
                        }
                        SortDropdownMenu(
                            expanded = showSortMenu,
                            currentSort = uiState.sortOption,
                            onSortSelected = { option ->
                                viewModel.setSortOption(option)
                                showSortMenu = false
                            },
                            onDismiss = { showSortMenu = false }
                        )
                    }
                    // Filter button
                    IconButton(onClick = { viewModel.toggleFilterSheet() }) {
                        BadgedBox(
                            badge = {
                                if (hasActiveFilter) {
                                    Badge { Text("!") }
                                }
                            }
                        ) {
                            Icon(Icons.Default.FilterList, contentDescription = stringResource(R.string.history_filter))
                        }
                    }
                    // Export button
                    IconButton(
                        onClick = { viewModel.exportToCsv() },
                        enabled = !uiState.isExporting && uiState.transactions.isNotEmpty()
                    ) {
                        if (uiState.isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.FileDownload, contentDescription = stringResource(R.string.history_export_csv))
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Search bar
            if (showSearchBar) {
                OutlinedTextField(
                    value = uiState.filter.searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = { Text(stringResource(R.string.history_search)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.filter.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.common_clear))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            // Side filter chips (Vse / Nakupy / Prodeje / Pending)
            SideFilterChipsRow(
                selected = uiState.filter.sideFilter,
                onSelect = { viewModel.setSideFilter(it) }
            )

            // Active filter chips
            if (hasActiveFilter) {
                ActiveFilterChips(
                    filter = uiState.filter,
                    availablePlans = uiState.availablePlans,
                    onUpdateFilter = { viewModel.setFilter(it) },
                    onClearFilter = { viewModel.clearFilter() }
                )
            }

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (uiState.transactions.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = if (hasActiveFilter) Icons.Default.SearchOff else Icons.Default.History,
                        title = if (hasActiveFilter) stringResource(R.string.history_empty_filtered_title) else stringResource(R.string.history_empty_title),
                        description = if (hasActiveFilter) stringResource(R.string.history_empty_filtered_description) else stringResource(R.string.history_empty_description)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item { Spacer(modifier = Modifier.height(8.dp)) }

                    items(
                        items = uiState.transactions,
                        key = { it.id }
                    ) { transaction ->
                        SwipeableTransactionCard(
                            transaction = transaction,
                            onClick = {
                                onNavigateToTransactionDetails?.invoke(transaction.id)
                            },
                            onDelete = {
                                transactionToDelete = transaction
                            }
                        )
                    }

                    item {
                        Text(
                            text = stringResource(R.string.history_transactions_count, uiState.transactions.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SortDropdownMenu(
    expanded: Boolean,
    currentSort: SortOption,
    onSortSelected: (SortOption) -> Unit,
    onDismiss: () -> Unit
) {
    val sortLabels = mapOf(
        SortOption.DATE_NEWEST to stringResource(R.string.history_sort_date_newest),
        SortOption.DATE_OLDEST to stringResource(R.string.history_sort_date_oldest),
        SortOption.AMOUNT_HIGHEST to stringResource(R.string.history_sort_amount_highest),
        SortOption.AMOUNT_LOWEST to stringResource(R.string.history_sort_amount_lowest),
        SortOption.PRICE_HIGHEST to stringResource(R.string.history_sort_price_highest),
        SortOption.PRICE_LOWEST to stringResource(R.string.history_sort_price_lowest)
    )

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        sortLabels.forEach { (option, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = { onSortSelected(option) },
                leadingIcon = if (option == currentSort) {
                    { Icon(Icons.Default.Check, contentDescription = null, tint = accentColor()) }
                } else null
            )
        }
    }
}

@Composable
private fun ActiveFilterChips(
    filter: HistoryFilter,
    availablePlans: List<HistoryPlanOption>,
    onUpdateFilter: (HistoryFilter) -> Unit,
    onClearFilter: () -> Unit
) {
    val dateFormatter = DateFormatters.shortDate

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        filter.planId?.let { planId ->
            item {
                val label = availablePlans.firstOrNull { it.id == planId }?.label
                    ?: stringResource(R.string.history_filter_plan)
                SelectableChip(
                    text = label,
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(planId = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        filter.crypto?.let { crypto ->
            item {
                SelectableChip(
                    text = crypto,
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(crypto = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        filter.exchange?.let { exchange ->
            item {
                SelectableChip(
                    text = exchange,
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(exchange = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        filter.status?.let { status ->
            item {
                SelectableChip(
                    text = status.name,
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(status = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        filter.dateFrom?.let { from ->
            item {
                SelectableChip(
                    text = "${stringResource(R.string.history_filter_date_from)}: ${dateFormatter.format(Instant.ofEpochMilli(from))}",
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(dateFrom = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        filter.dateTo?.let { to ->
            item {
                SelectableChip(
                    text = "${stringResource(R.string.history_filter_date_to)}: ${dateFormatter.format(Instant.ofEpochMilli(to))}",
                    selected = true,
                    onClick = { onUpdateFilter(filter.copy(dateTo = null)) },
                    trailingIcon = {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_remove), modifier = Modifier.size(16.dp))
                    }
                )
            }
        }
        item {
            TextButton(onClick = onClearFilter) {
                Text(stringResource(R.string.history_clear_all), color = accentColor())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTransactionCard(
    transaction: TransactionEntity,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onDelete()
                false // Return false to snap the card back; dialog handles confirmation
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            val color by animateColorAsState(
                when (dismissState.targetValue) {
                    SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.errorContainer
                    else -> Color.Transparent
                },
                label = "swipe-bg"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(color),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.common_delete),
                    modifier = Modifier.padding(end = 16.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        },
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = transaction.status != TransactionStatus.PENDING &&
            transaction.status != TransactionStatus.PARTIAL
    ) {
        TransactionCard(
            transaction = transaction,
            onClick = onClick
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterBottomSheet(
    currentFilter: HistoryFilter,
    availableCryptos: List<String>,
    availableExchanges: List<String>,
    availablePlans: List<HistoryPlanOption>,
    onApplyFilter: (HistoryFilter) -> Unit,
    onClearFilter: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCrypto by rememberSaveable { mutableStateOf(currentFilter.crypto) }
    var selectedExchange by rememberSaveable { mutableStateOf(currentFilter.exchange) }
    var selectedStatus by rememberSaveable { mutableStateOf(currentFilter.status) }
    var selectedPlanId by rememberSaveable { mutableStateOf(currentFilter.planId) }
    var selectedDateFrom by rememberSaveable { mutableStateOf(currentFilter.dateFrom) }
    var selectedDateTo by rememberSaveable { mutableStateOf(currentFilter.dateTo) }
    var showDateFromPicker by rememberSaveable { mutableStateOf(false) }
    var showDateToPicker by rememberSaveable { mutableStateOf(false) }

    val dateFormatter = DateFormatters.shortDate

    // Date From picker dialog
    if (showDateFromPicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateFrom)
        DatePickerDialog(
            onDismissRequest = { showDateFromPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    selectedDateFrom = datePickerState.selectedDateMillis
                    showDateFromPicker = false
                }) {
                    Text(stringResource(R.string.common_apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateFromPicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Date To picker dialog
    if (showDateToPicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateTo)
        DatePickerDialog(
            onDismissRequest = { showDateToPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    selectedDateTo = datePickerState.selectedDateMillis
                    showDateToPicker = false
                }) {
                    Text(stringResource(R.string.common_apply))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateToPicker = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.history_filter_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Crypto filter
            if (availableCryptos.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.history_filter_crypto),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        SelectableChip(
                            text = stringResource(R.string.common_all),
                            selected = selectedCrypto == null,
                            onClick = { selectedCrypto = null }
                        )
                    }
                    items(availableCryptos, key = { it }) { crypto ->
                        SelectableChip(
                            text = crypto,
                            selected = selectedCrypto == crypto,
                            onClick = { selectedCrypto = crypto }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Plan filter
            if (availablePlans.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.history_filter_plan),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        SelectableChip(
                            text = stringResource(R.string.common_all),
                            selected = selectedPlanId == null,
                            onClick = { selectedPlanId = null }
                        )
                    }
                    items(availablePlans, key = { it.id }) { plan ->
                        SelectableChip(
                            text = plan.label,
                            selected = selectedPlanId == plan.id,
                            onClick = { selectedPlanId = plan.id }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Exchange filter
            if (availableExchanges.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.history_filter_exchange),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        SelectableChip(
                            text = stringResource(R.string.common_all),
                            selected = selectedExchange == null,
                            onClick = { selectedExchange = null }
                        )
                    }
                    items(availableExchanges, key = { it }) { exchange ->
                        SelectableChip(
                            text = exchange,
                            selected = selectedExchange == exchange,
                            onClick = { selectedExchange = exchange }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Status filter
            Text(
                text = stringResource(R.string.history_filter_status),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    SelectableChip(
                        text = stringResource(R.string.common_all),
                        selected = selectedStatus == null,
                        onClick = { selectedStatus = null }
                    )
                }
                items(TransactionStatus.entries, key = { it.name }) { status ->
                    SelectableChip(
                        text = status.name,
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = status }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Date Range filter
            Text(
                text = stringResource(R.string.history_filter_date_range),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showDateFromPicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = selectedDateFrom?.let { dateFormatter.format(Instant.ofEpochMilli(it)) }
                            ?: stringResource(R.string.history_filter_date_from),
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = { showDateToPicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = selectedDateTo?.let { dateFormatter.format(Instant.ofEpochMilli(it)) }
                            ?: stringResource(R.string.history_filter_date_to),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onClearFilter,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_clear))
                }
                Button(
                    onClick = {
                        onApplyFilter(
                            currentFilter.copy(
                                crypto = selectedCrypto,
                                exchange = selectedExchange,
                                status = selectedStatus,
                                planId = selectedPlanId,
                                dateFrom = selectedDateFrom,
                                dateTo = selectedDateTo
                            )
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.common_apply))
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SideFilterChipsRow(
    selected: HistorySideFilter,
    onSelect: (HistorySideFilter) -> Unit
) {
    val entries = listOf(
        HistorySideFilter.ALL to stringResource(R.string.history_side_all),
        HistorySideFilter.BUYS to stringResource(R.string.history_side_buys),
        HistorySideFilter.SELLS to stringResource(R.string.history_side_sells),
        HistorySideFilter.PENDING to stringResource(R.string.history_side_pending)
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        entries.forEach { (side, label) ->
            FilterChip(
                selected = selected == side,
                onClick = { onSelect(side) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
internal fun TransactionCard(
    transaction: TransactionEntity,
    onClick: () -> Unit
) {
    val dateFormatter = DateFormatters.transactionDateTime
    val isSell = transaction.side == TransactionSide.SELL

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Direction badge: green ArrowDownward for BUY, red ArrowUpward for SELL.
                    Icon(
                        imageVector = if (isSell) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                        contentDescription = stringResource(
                            if (isSell) R.string.history_side_sell_label else R.string.history_side_buy_label
                        ),
                        tint = if (isSell) Error else successColor(),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = when (transaction.status) {
                            TransactionStatus.COMPLETED -> Icons.Default.CheckCircle
                            TransactionStatus.FAILED -> Icons.Default.Error
                            TransactionStatus.PENDING -> Icons.Default.Schedule
                            TransactionStatus.PARTIAL -> Icons.Default.Warning
                            TransactionStatus.PARTIAL_CANCELLED -> Icons.Default.Cancel
                            TransactionStatus.CANCELLED -> Icons.Default.Cancel
                        },
                        contentDescription = null,
                        tint = when (transaction.status) {
                            TransactionStatus.COMPLETED -> successColor()
                            TransactionStatus.FAILED -> Error
                            TransactionStatus.PARTIAL, TransactionStatus.PARTIAL_CANCELLED -> WarningOrange
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${transaction.crypto}/${transaction.fiat}",
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = dateFormatter.format(transaction.executedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = transaction.exchange.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (transaction.isManualEntry) {
                    Text(
                        text = stringResource(R.string.transaction_manual_entry_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (transaction.status == TransactionStatus.FAILED && transaction.errorMessage != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = FriendlyErrors.shortText(LocalContext.current, transaction.errorMessage),
                        style = MaterialTheme.typography.bodySmall,
                        color = Error,
                        maxLines = 1
                    )
                }

                if (transaction.warningMessage != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = transaction.warningMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningOrange,
                        maxLines = 1
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                // Amount signs: BUY = +crypto/-fiat, SELL = -crypto/+fiat.
                // Only show filled crypto for COMPLETED, PARTIAL, and PARTIAL_CANCELLED (in-flight PENDING has 0).
                val showCryptoLine = transaction.status == TransactionStatus.COMPLETED ||
                    ((transaction.status == TransactionStatus.PARTIAL ||
                        transaction.status == TransactionStatus.PARTIAL_CANCELLED) &&
                        transaction.cryptoAmount.signum() > 0)
                if (showCryptoLine) {
                    val cryptoSign = if (isSell) "-" else "+"
                    Text(
                        text = "$cryptoSign${NumberFormatters.crypto(transaction.cryptoAmount)}",
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSell) Error else successColor()
                    )
                    Text(
                        text = transaction.crypto,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                val fiatSign = if (isSell) "+" else "-"
                Text(
                    text = "$fiatSign${NumberFormatters.fiat(transaction.fiatAmount)} ${transaction.fiat}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSell) successColor() else MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Chevron to indicate clickable
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
