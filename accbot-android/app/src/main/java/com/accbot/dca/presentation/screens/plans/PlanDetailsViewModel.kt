package com.accbot.dca.presentation.screens.plans

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.accbot.dca.data.local.*
import com.accbot.dca.data.remote.MarketDataService
import com.accbot.dca.domain.model.canBuy
import com.accbot.dca.domain.model.DcaPlan
import com.accbot.dca.domain.model.PlanPnL
import com.accbot.dca.domain.model.Transaction
import com.accbot.dca.scheduler.DcaAlarmScheduler
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.usecase.ApiImportProgress
import com.accbot.dca.domain.usecase.ImportRange
import com.accbot.dca.domain.usecase.defaultImportRange
import com.accbot.dca.domain.usecase.ApiImportResultState
import com.accbot.dca.domain.usecase.CalculatePlanPnLUseCase
import com.accbot.dca.domain.usecase.CancelSellOrderUseCase
import com.accbot.dca.domain.usecase.CheckManualBuyAllowanceUseCase
import com.accbot.dca.domain.usecase.ManualBuyCheck
import com.accbot.dca.domain.usecase.AddManualEntryUseCase
import com.accbot.dca.domain.usecase.DeleteManualEntryUseCase
import com.accbot.dca.domain.usecase.ManualEntryError
import com.accbot.dca.domain.usecase.ManualEntryException
import com.accbot.dca.domain.usecase.ManualEntryValues
import com.accbot.dca.domain.usecase.UpdateManualEntryUseCase
import com.accbot.dca.domain.usecase.ImportTradeHistoryUseCase
import com.accbot.dca.domain.usecase.ResolvePendingTransactionsUseCase
import com.accbot.dca.domain.usecase.SellAvailability
import com.accbot.dca.domain.usecase.sellAvailability
import com.accbot.dca.exchange.ExchangeApiFactory
import com.accbot.dca.presentation.utils.NumberFormatters
import com.accbot.dca.R
import com.accbot.dca.worker.DcaWorker
import com.accbot.dca.presentation.utils.TimeUtils
import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.util.UUID
import java.math.RoundingMode
import java.time.Instant
import javax.inject.Inject

@Immutable
data class PlanDetailsUiState(
    val plan: DcaPlan? = null,
    val transactions: List<Transaction> = emptyList(),
    val totalInvested: BigDecimal = BigDecimal.ZERO,
    val totalCrypto: BigDecimal = BigDecimal.ZERO,
    val averagePrice: BigDecimal = BigDecimal.ZERO,
    val transactionCount: Int = 0,
    val timeUntilNextExecution: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
    val currentPrice: BigDecimal? = null,
    val currentValue: BigDecimal? = null,
    val roiAbsolute: BigDecimal? = null,
    val roiPercent: BigDecimal? = null,
    val fiatBalance: BigDecimal? = null,
    val cryptoBalance: BigDecimal? = null,
    val remainingExecutions: Int? = null,
    val remainingDays: Int? = null,
    val isPriceLoading: Boolean = false,
    val isBalanceLoading: Boolean = false,
    val isApiImporting: Boolean = false,
    val apiImportProgress: String = "",
    val apiImportResult: ApiImportResultState? = null,
    val showImportDialog: Boolean = false,
    val importRange: ImportRange = ImportRange.AllHistory,
    /** Latest recorded purchase of the plan, offered as the default import start. */
    val importLastPurchaseMillis: Long? = null,
    /** Number of OTHER plans on the same connection. When > 0, import dialog shows a warning. */
    val otherPlansOnSameConnection: Int = 0,
    /**
     * When non-null, indicates a plan-delete attempt was blocked because the plan still has
     * the given number of open sell orders. UI should show a blocking dialog explaining the
     * user must cancel them first.
     */
    val deleteBlockedOpenOrders: Boolean = false,
    /** Non-null while the "Buy now" dialog is open; carries the 24h check that picks its variant. */
    val buyNowConfirm: ManualBuyCheck? = null
)

@HiltViewModel
class PlanDetailsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: DcaDatabase,
    private val dcaPlanDao: DcaPlanDao,
    private val transactionDao: TransactionDao,
    private val marketDataService: MarketDataService,
    private val exchangeApiFactory: ExchangeApiFactory,
    private val credentialsStore: CredentialsStore,
    private val userPreferences: UserPreferences,
    private val importTradeHistoryUseCase: ImportTradeHistoryUseCase,
    private val calculatePlanPnLUseCase: CalculatePlanPnLUseCase,
    private val cancelSellOrderUseCase: CancelSellOrderUseCase,
    private val resolvePendingTransactionsUseCase: ResolvePendingTransactionsUseCase,
    private val checkManualBuyAllowance: CheckManualBuyAllowanceUseCase,
    private val addManualEntryUseCase: AddManualEntryUseCase,
    private val updateManualEntryUseCase: UpdateManualEntryUseCase,
    private val deleteManualEntryUseCase: DeleteManualEntryUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlanDetailsUiState())
    val uiState: StateFlow<PlanDetailsUiState> = _uiState.asStateFlow()

    private val _planPnL = MutableStateFlow<PlanPnL?>(null)
    val planPnL: StateFlow<PlanPnL?> = _planPnL.asStateFlow()

    private val _openSells = MutableStateFlow<List<Transaction>>(emptyList())
    val openSells: StateFlow<List<Transaction>> = _openSells.asStateFlow()

    private val _manualEntries = MutableStateFlow<List<Transaction>>(emptyList())
    val manualEntries: StateFlow<List<Transaction>> = _manualEntries.asStateFlow()

    private data class SellPrereq(
        val allowSells: Boolean,
        val tradingEnabled: Boolean,
        val hasCredentials: Boolean,
        val supportsLimitSell: Boolean
    )

    private val _sellPrereq = MutableStateFlow<SellPrereq?>(null)
    private var loadedPlan: DcaPlan? = null

    /** null = plan does not allow sells (no Sell button); otherwise availability or the reason it is blocked. */
    val sellAvailability: StateFlow<SellAvailability?> =
        combine(_sellPrereq, _planPnL) { prereq, pnl ->
            prereq?.let {
                sellAvailability(
                    allowSells = it.allowSells,
                    tradingEnabled = it.tradingEnabled,
                    hasCredentials = it.hasCredentials,
                    supportsLimitSell = it.supportsLimitSell,
                    held = pnl?.currentCryptoHeld ?: BigDecimal.ZERO
                )
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private var planId: Long = 0
    private var transactionCollectionJob: Job? = null
    private var openSellsJob: Job? = null
    private var manualEntriesJob: Job? = null
    private var priceJob: Job? = null
    private var balanceJob: Job? = null

    fun loadPlan(planId: Long) {
        this.planId = planId
        transactionCollectionJob?.cancel()
        openSellsJob?.cancel()
        manualEntriesJob?.cancel()

        manualEntriesJob = viewModelScope.launch {
            transactionDao.observeManualEntriesForPlan(planId).collect { entities ->
                _manualEntries.value = entities.map { it.toDomain() }
            }
        }

        // Observe open sells for the plan independently of the main transactions flow.
        openSellsJob = viewModelScope.launch {
            transactionDao.observeOpenSellsForPlan(planId).collect { entities ->
                _openSells.value = entities.map { it.toDomain() }
            }
        }

        transactionCollectionJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            try {
                // Load plan
                val planEntity = dcaPlanDao.getPlanById(planId)
                if (planEntity == null) {
                    _uiState.update { it.copy(isLoading = false, error = "Plan not found") }
                    return@launch
                }

                val plan = planEntity.toDomain()

                // Sell prerequisites: plan opt-in + master switch + credentials + exchange capability.
                loadedPlan = plan
                _sellPrereq.value = computeSellPrereq(plan)

                // Check how many OTHER plans share the same connection (for import warning)
                val totalPlansOnConnection = dcaPlanDao.countPlansByConnection(planEntity.connectionId)
                val otherPlans = (totalPlansOnConnection - 1).coerceAtLeast(0)

                // Load transactions for this plan
                transactionDao.getTransactionsByPlan(planId).collect { transactionEntities ->
                    val transactions = transactionEntities.map { it.toDomain() }

                    // Calculate statistics
                    val completedTransactions = transactions.filter {
                        it.side == TransactionSide.BUY && it.status.hasFilledPortion
                    }
                    val totalInvested = completedTransactions.sumOf { it.fiatAmount }
                    val totalCrypto = completedTransactions.sumOf { it.cryptoAmount }
                    val averagePrice = if (totalCrypto > BigDecimal.ZERO) {
                        totalInvested.divide(totalCrypto, 2, RoundingMode.HALF_UP)
                    } else {
                        BigDecimal.ZERO
                    }

                    // Calculate time until next execution (only when plan is enabled)
                    val timeUntilNext = if (plan.isEnabled) {
                        TimeUtils.formatTimeUntil(plan.nextExecutionAt, context)
                    } else {
                        context.getString(R.string.dashboard_plan_paused)
                    }

                    _uiState.update { state ->
                        state.copy(
                            plan = plan,
                            transactions = transactions,
                            totalInvested = totalInvested,
                            totalCrypto = totalCrypto,
                            averagePrice = averagePrice,
                            transactionCount = completedTransactions.size,
                            timeUntilNextExecution = timeUntilNext,
                            isLoading = false,
                            otherPlansOnSameConnection = otherPlans
                        )
                    }

                    // Fetch price and balance after initial load (cancel previous)
                    priceJob?.cancel()
                    priceJob = fetchCurrentPrice(plan, totalCrypto, totalInvested)
                    balanceJob?.cancel()
                    balanceJob = fetchFiatBalance(plan)

                    // Recompute PnL whenever transactions change (uses last known spot price).
                    recomputePnL(planId, _uiState.value.currentPrice)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to load plan"
                    )
                }
            }
        }
    }

    private fun fetchCurrentPrice(plan: DcaPlan, totalCrypto: BigDecimal, totalInvested: BigDecimal): Job {
        return viewModelScope.launch {
            _uiState.update { it.copy(isPriceLoading = true) }
            try {
                val price = marketDataService.getCachedPrice(plan.crypto, plan.fiat)
                if (price != null && totalCrypto > BigDecimal.ZERO) {
                    val currentValue = totalCrypto.multiply(price).setScale(2, RoundingMode.HALF_UP)
                    val (roiAbsolute, roiPercent) = NumberFormatters.roiValues(totalInvested, currentValue)
                        ?: (BigDecimal.ZERO to BigDecimal.ZERO)
                    _uiState.update { it.copy(
                        currentPrice = price,
                        currentValue = currentValue,
                        roiAbsolute = roiAbsolute,
                        roiPercent = roiPercent,
                        isPriceLoading = false
                    ) }
                } else {
                    _uiState.update { it.copy(
                        currentPrice = price,
                        isPriceLoading = false
                    ) }
                }
                // Refresh PnL with the (possibly new) spot price.
                recomputePnL(plan.id, price)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch price: ${e.message}")
                _uiState.update { it.copy(isPriceLoading = false) }
            }
        }
    }

    private suspend fun recomputePnL(planId: Long, spot: BigDecimal?) {
        try {
            _planPnL.value = calculatePlanPnLUseCase(planId, spot)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to compute PnL: ${e.message}")
        }
    }

    private suspend fun computeSellPrereq(plan: DcaPlan): SellPrereq {
        val trading = userPreferences.isTradingEnabled()
        return try {
            val credentials = credentialsStore.getCredentials(
                plan.connectionId,
                userPreferences.isSandboxMode()
            )
            if (credentials == null) {
                SellPrereq(plan.allowSells, trading, hasCredentials = false, supportsLimitSell = false)
            } else {
                SellPrereq(plan.allowSells, trading, true, exchangeApiFactory.create(credentials).supportsLimitSell)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to check limit-sell support: ${e.message}")
            SellPrereq(plan.allowSells, trading, hasCredentials = true, supportsLimitSell = false)
        }
    }

    /** Turns on the global trading switch (action of the "trading disabled" sell dialog). */
    fun enableTrading() {
        userPreferences.setTradingEnabled(true)
        val plan = loadedPlan ?: return
        viewModelScope.launch { _sellPrereq.value = computeSellPrereq(plan) }
    }

    /**
     * Pull-to-refresh on plan-detail. Polls the exchange for fill status of any
     * pending sell (or pending buy) orders for this plan; the underlying Flow
     * collectors then push the updated rows back to the UI automatically.
     */
    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            try {
                resolvePendingTransactionsUseCase()
            } catch (e: Exception) {
                Log.w(TAG, "Pull-to-refresh failed", e)
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun cancelSell(txId: Long) {
        viewModelScope.launch {
            val result = cancelSellOrderUseCase(txId)
            if (result.isFailure) {
                _snackbar.emit(
                    "Zrušení příkazu selhalo: ${result.exceptionOrNull()?.message ?: "neznámá chyba"}"
                )
            }
        }
    }

    /**
     * Cancel every open (PENDING/PARTIAL) sell order on the current plan. Iterates
     * sequentially to avoid hammering the exchange. Reports a single aggregate snackbar
     * (success count / failure count) once done.
     */
    fun cancelAllOpenSells() {
        viewModelScope.launch {
            val open = _openSells.value
            if (open.isEmpty()) return@launch
            var ok = 0
            var failed = 0
            for (tx in open) {
                val r = cancelSellOrderUseCase(tx.id)
                if (r.isSuccess) ok++ else failed++
            }
            val msg = when {
                failed == 0 -> "Zrušeno $ok příkazů"
                ok == 0 -> "Zrušení selhalo u všech ${open.size} příkazů"
                else -> "Zrušeno $ok z ${open.size} příkazů ($failed selhalo)"
            }
            _snackbar.emit(msg)
        }
    }

    private fun fetchFiatBalance(plan: DcaPlan): Job {
        return viewModelScope.launch {
            _uiState.update { it.copy(isBalanceLoading = true) }
            try {
                val isSandbox = userPreferences.isSandboxMode()
                val credentials = credentialsStore.getCredentials(plan.connectionId, isSandbox)
                if (credentials != null) {
                    val api = exchangeApiFactory.create(credentials)
                    val balance = withTimeoutOrNull(10_000) { api.getBalance(plan.fiat) }
                    val cryptoBalance = withTimeoutOrNull(10_000) { api.getBalance(plan.crypto) }
                    if (balance != null && plan.amount > BigDecimal.ZERO) {
                        val remainingExec = balance.divide(plan.amount, 0, RoundingMode.DOWN).toInt()
                        val effectiveInterval = if (plan.cronExpression != null) {
                            com.accbot.dca.domain.util.CronUtils.getIntervalMinutesEstimate(plan.cronExpression) ?: 1440L
                        } else {
                            plan.frequency.intervalMinutes
                        }
                        val remainingDays = (remainingExec.toLong() * effectiveInterval / 1440.0).toInt()
                        _uiState.update { it.copy(
                            fiatBalance = balance,
                            cryptoBalance = cryptoBalance,
                            remainingExecutions = remainingExec,
                            remainingDays = remainingDays,
                            isBalanceLoading = false
                        ) }
                    } else {
                        _uiState.update { it.copy(
                            cryptoBalance = cryptoBalance,
                            isBalanceLoading = false
                        ) }
                    }
                } else {
                    _uiState.update { it.copy(isBalanceLoading = false) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch balance: ${e.message}")
                _uiState.update { it.copy(isBalanceLoading = false) }
            }
        }
    }

    fun renamePlan(newName: String) {
        viewModelScope.launch {
            dcaPlanDao.renamePlan(planId, newName)
            val updatedPlan = dcaPlanDao.getPlanById(planId)?.toDomain()
            _uiState.update { it.copy(plan = updatedPlan) }
        }
    }

    fun togglePlanEnabled() {
        viewModelScope.launch {
            val plan = _uiState.value.plan ?: return@launch
            dcaPlanDao.setEnabled(plan.id, !plan.isEnabled)

            // Reload plan
            val updatedPlan = dcaPlanDao.getPlanById(plan.id)?.toDomain()
            _uiState.update { it.copy(plan = updatedPlan) }
        }
    }

    /** Computes the 24h check and opens the "Buy now" dialog (plain or over-limit variant). */
    fun requestBuyNow() {
        val plan = _uiState.value.plan ?: return
        if (!plan.isEnabled || !plan.canBuy()) return
        viewModelScope.launch {
            val check = checkManualBuyAllowance(plan.id)
            _uiState.update { it.copy(buyNowConfirm = check) }
        }
    }

    /**
     * Adds ([transactionId] null) or updates a manual entry. [onDone] gets null on success or a
     * user-readable error message.
     */
    fun saveManualEntry(
        transactionId: Long?,
        values: ManualEntryValues,
        acquiredAtMillis: Long,
        onDone: (String?) -> Unit
    ) {
        viewModelScope.launch {
            val acquiredAt = Instant.ofEpochMilli(acquiredAtMillis)
            val result = if (transactionId == null) {
                addManualEntryUseCase(planId, values, acquiredAt).map { }
            } else {
                updateManualEntryUseCase(transactionId, values, acquiredAt).map { }
            }
            onDone(result.exceptionOrNull()?.let(::manualEntryErrorMessage))
        }
    }

    fun deleteManualEntry(transactionId: Long) {
        viewModelScope.launch {
            deleteManualEntryUseCase(transactionId).exceptionOrNull()?.let {
                Log.e(TAG, "Failed to delete manual entry $transactionId", it)
                _snackbar.emit(context.getString(R.string.manual_entry_error_generic))
            }
        }
    }

    private fun manualEntryErrorMessage(error: Throwable): String {
        val res = when ((error as? ManualEntryException)?.error) {
            ManualEntryError.NotTwoValues -> R.string.manual_entry_error_not_two_values
            ManualEntryError.NotPositive -> R.string.manual_entry_error_not_positive
            ManualEntryError.FutureDate -> R.string.manual_entry_error_future_date
            ManualEntryError.PlanNotFound -> R.string.manual_entry_error_plan_not_found
            null -> R.string.manual_entry_error_generic
        }
        return context.getString(res)
    }

    fun dismissBuyNow() {
        _uiState.update { it.copy(buyNowConfirm = null) }
    }

    /**
     * One extra purchase right now. Above the safety limit the user has just confirmed, so a
     * fresh one-shot token lets exactly this buy through the worker's circuit breaker.
     */
    fun confirmBuyNow() {
        val plan = _uiState.value.plan ?: return
        val check = _uiState.value.buyNowConfirm
        _uiState.update { it.copy(buyNowConfirm = null) }
        if (!plan.isEnabled || !plan.canBuy()) return
        if (check?.needsConfirmation == true) {
            DcaWorker.runPlan(context, plan.id, confirmToken = UUID.randomUUID().toString())
        } else {
            DcaWorker.runPlan(context, plan.id)
        }
        _snackbar.tryEmit(context.getString(R.string.dashboard_dca_triggered))
    }

    fun deleteAllTransactions(onDeleted: (Int) -> Unit) {
        viewModelScope.launch {
            onDeleted(transactionDao.deleteClosedTransactionsByPlanId(planId))
        }
    }

    fun deletePlan(onDeleted: () -> Unit) {
        viewModelScope.launch {
            try {
                val openCount = database.withTransaction {
                    val count = transactionDao.countOpenTransactionsForPlan(planId)
                    if (count == 0) {
                        transactionDao.deleteTransactionsByPlanId(planId)
                        dcaPlanDao.deletePlanById(planId)
                    }
                    count
                }
                if (openCount > 0) {
                    _uiState.update { it.copy(deleteBlockedOpenOrders = true) }
                    return@launch
                }
                DcaAlarmScheduler.scheduleNextAlarm(context)
                onDeleted()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to delete plan") }
            }
        }
    }

    fun dismissDeleteBlockedDialog() {
        _uiState.update { it.copy(deleteBlockedOpenOrders = false) }
    }

    fun showImportDialog() {
        val plan = _uiState.value.plan ?: return
        viewModelScope.launch {
            val lastPurchase = importTradeHistoryUseCase.lastPurchaseAt(plan.id)
            val range = defaultImportRange(transactionDao.getTransactionsByPlanSync(plan.id))
            _uiState.update {
                it.copy(
                    showImportDialog = true,
                    importLastPurchaseMillis = lastPurchase?.toEpochMilli(),
                    importRange = range
                )
            }
        }
    }

    fun dismissImportDialog() {
        _uiState.update { it.copy(showImportDialog = false) }
    }

    fun setImportRange(range: ImportRange) {
        _uiState.update { it.copy(importRange = range) }
    }

    fun confirmImport() {
        val plan = _uiState.value.plan ?: return
        val range = _uiState.value.importRange
        _uiState.update { it.copy(showImportDialog = false) }
        viewModelScope.launch {
            importViaApi(importTradeHistoryUseCase.sinceDateFor(range, plan.id))
        }
    }

    fun importViaApi(sinceDate: Instant? = null) {
        val plan = _uiState.value.plan ?: return
        if (_uiState.value.isApiImporting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isApiImporting = true, apiImportProgress = "", apiImportResult = null) }

            try {
                val isSandbox = userPreferences.isSandboxMode()
                val credentials = credentialsStore.getCredentials(plan.connectionId, isSandbox)
                if (credentials == null) {
                    _uiState.update { it.copy(
                        isApiImporting = false,
                        apiImportResult = ApiImportResultState.Error("No credentials found for ${plan.exchange.displayName}")
                    ) }
                    return@launch
                }

                val api = exchangeApiFactory.create(credentials)

                importTradeHistoryUseCase.importFromApi(
                    api = api,
                    planId = plan.id,
                    crypto = plan.crypto,
                    fiat = plan.fiat,
                    exchange = plan.exchange,
                    sinceDate = sinceDate
                ).collect { progress ->
                    when (progress) {
                        is ApiImportProgress.Fetching -> {
                            _uiState.update { it.copy(
                                apiImportProgress = context.getString(
                                    com.accbot.dca.R.string.import_api_fetching, progress.page
                                )
                            ) }
                        }
                        is ApiImportProgress.Deduplicating -> {
                            _uiState.update { it.copy(
                                apiImportProgress = context.getString(com.accbot.dca.R.string.import_api_deduplicating)
                            ) }
                        }
                        is ApiImportProgress.Importing -> {
                            _uiState.update { it.copy(
                                apiImportProgress = context.getString(
                                    com.accbot.dca.R.string.import_api_importing, progress.newCount
                                )
                            ) }
                        }
                        is ApiImportProgress.Complete -> {
                            _uiState.update { it.copy(
                                isApiImporting = false,
                                apiImportProgress = "",
                                apiImportResult = ApiImportResultState.Success(progress.imported, progress.skipped)
                            ) }
                        }
                        is ApiImportProgress.Error -> {
                            _uiState.update { it.copy(
                                isApiImporting = false,
                                apiImportProgress = "",
                                apiImportResult = ApiImportResultState.Error(progress.message)
                            ) }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "API import failed", e)
                _uiState.update { it.copy(
                    isApiImporting = false,
                    apiImportProgress = "",
                    apiImportResult = ApiImportResultState.Error(e.message ?: "Import failed")
                ) }
            }
        }
    }

    fun dismissImportResult() {
        _uiState.update { it.copy(apiImportResult = null) }
    }

    companion object {
        private const val TAG = "PlanDetailsViewModel"
    }
}
