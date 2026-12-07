package com.accbot.dca.presentation.screens

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.accbot.dca.data.local.CredentialsStore
import com.accbot.dca.data.local.DcaPlanDao
import com.accbot.dca.data.local.ExchangeBalanceDao
import com.accbot.dca.data.local.ExchangeBalanceEntity
import com.accbot.dca.data.local.ExchangeConnectionDao
import com.accbot.dca.data.local.CryptoFiatHolding
import com.accbot.dca.data.local.TransactionDao
import com.accbot.dca.data.local.UserPreferences
import com.accbot.dca.data.local.WithdrawalThresholdDao
import com.accbot.dca.data.local.toDomain
import com.accbot.dca.domain.model.canBuy
import com.accbot.dca.domain.model.PlanType
import com.accbot.dca.domain.model.TransactionSide
import com.accbot.dca.domain.model.Transaction
import com.accbot.dca.data.remote.CryptoData
import com.accbot.dca.data.remote.FearGreedData
import com.accbot.dca.data.remote.MarketDataService
import com.accbot.dca.domain.model.DcaPlan
import com.accbot.dca.domain.model.DcaStrategy
import com.accbot.dca.domain.model.StrategyMultiplierResult
import com.accbot.dca.domain.usecase.CalculateStrategyMultiplierUseCase
import com.accbot.dca.domain.usecase.CheckManualBuyAllowanceUseCase
import com.accbot.dca.domain.usecase.ManualBuyCheck
import com.accbot.dca.domain.usecase.RefreshSharedPlansUseCase
import com.accbot.dca.domain.share.SharedPlan
import com.accbot.dca.data.local.SharedPlanStore
import com.accbot.dca.exchange.ExchangeApiFactory
import com.accbot.dca.scheduler.DcaAlarmScheduler
import com.accbot.dca.service.DcaForegroundService

import com.accbot.dca.worker.DcaWorker
import com.accbot.dca.presentation.utils.AutomationHealth
import com.accbot.dca.presentation.utils.AutomationHealthChecker
import androidx.compose.runtime.Immutable
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import javax.inject.Inject

@Immutable
data class CryptoHoldingWithPrice(
    val crypto: String,
    val fiat: String,
    val totalCryptoAmount: BigDecimal,
    val totalInvested: BigDecimal,
    val averageBuyPrice: BigDecimal,
    val currentPrice: BigDecimal?,
    val currentValue: BigDecimal?,
    val roiAbsolute: BigDecimal?,
    val roiPercent: BigDecimal?,
    val transactionCount: Int
)

@Immutable
data class DcaPlanWithBalance(
    val plan: DcaPlan,
    val fiatBalance: BigDecimal? = null,
    val remainingExecutions: Int? = null,
    val remainingDays: Double? = null,
    val isLowBalance: Boolean = false,
    val isOverWithdrawalThreshold: Boolean = false,
    val exchangeCryptoBalance: BigDecimal? = null,
    val accumulatedCrypto: BigDecimal? = null,
    /** Crypto held by a SELL_ONLY plan (filled BUYs minus filled SELLs); null for other plans. */
    val heldCrypto: BigDecimal? = null,
    val strategyMultiplier: StrategyMultiplierResult? = null,
    /** Connection name for display (empty if the connection has no custom name). */
    val connectionName: String = ""
)

@Immutable
data class MissedPurchaseInfo(
    val planId: Long,
    val crypto: String,
    val exchangeName: String,
    val missedCount: Int
)

@Immutable
data class NetworkRetryPlan(
    val planId: Long,
    val crypto: String,
    val exchangeName: String,
    val retryCount: Int,
    val nextRetryAt: Instant?
)

@Immutable
data class NetworkRetryInfo(
    val plans: List<NetworkRetryPlan> = emptyList(),
    val dismissed: Boolean = false
)

/** A received read-only plan as shown on the dashboard. */
@Immutable
data class SharedPlanCardInfo(
    val plan: SharedPlan,
    val currentPrice: BigDecimal?,
    /** Null when amounts are hidden. */
    val performancePercent: BigDecimal?,
    val refreshFailed: Boolean,
    val keyRemoved: Boolean
)

@Immutable
data class DashboardUiState(
    val holdings: List<CryptoHoldingWithPrice> = emptyList(),
    val activePlans: List<DcaPlanWithBalance> = emptyList(),
    val isLoading: Boolean = false,
    val isPriceLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isSandboxMode: Boolean = false,
    val runNowTriggered: Boolean = false,
    val showRunNowSheet: Boolean = false,
    /** Plans above the 24h safety limit awaiting one summary confirmation: (plan label, check). */
    val runNowConfirm: List<Pair<String, ManualBuyCheck>> = emptyList(),
    val fearGreedData: FearGreedData? = null,
    val athDataByCrypto: Map<String, CryptoData> = emptyMap(),
    val isMarketDataLoading: Boolean = false,
    val showMarketPulse: Boolean = true,
    val isMarketPulseExpanded: Boolean = true,
    val networkRetryInfo: NetworkRetryInfo = NetworkRetryInfo(),
    val missedPurchases: List<MissedPurchaseInfo> = emptyList(),
    /** Latest filled purchase per plan id, shown on each plan card. */
    val lastPurchaseByPlan: Map<Long, Transaction> = emptyMap(),
    /** Purchases with an unknown outcome, oldest first. Each blocks its plan until reviewed. */
    val purchasesAwaitingReview: List<Transaction> = emptyList(),
    /** Info notice; hidden for the rest of the app session once dismissed. */
    val sandboxNoticeDismissed: Boolean = false,
    val automationHealth: AutomationHealth = AutomationHealth(),
    /** Problems the user chose to ignore; the warning returns only for a new one. */
    val dismissedAutomationIssues: Set<String> = emptySet(),
    val firstPlanGuideDismissed: Boolean = true,
    /** False until the purchase overview first loads, so the first-plan guide can't flash. */
    val purchaseOverviewLoaded: Boolean = false,
    /**
     * Open SELL orders grouped by plan id. Empty when trading is off or no
     * pending sells exist; the dashboard renders one card per non-empty group.
     */
    val openSellsByPlan: Map<Long, List<Transaction>> = emptyMap(),
    /** Read-only shared plans of the current environment; never part of own totals. */
    val sharedPlans: List<SharedPlanCardInfo> = emptyList()
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val application: Application,
    private val dcaPlanDao: DcaPlanDao,
    private val transactionDao: TransactionDao,
    private val userPreferences: UserPreferences,
    private val marketDataService: MarketDataService,
    private val exchangeApiFactory: ExchangeApiFactory,
    private val credentialsStore: CredentialsStore,
    private val exchangeBalanceDao: ExchangeBalanceDao,
    private val withdrawalThresholdDao: WithdrawalThresholdDao,
    private val exchangeConnectionDao: ExchangeConnectionDao,
    private val calculateStrategyMultiplier: CalculateStrategyMultiplierUseCase,
    private val refreshSharedPlans: RefreshSharedPlansUseCase,
    private val sharedPlanStore: SharedPlanStore,
    private val checkManualBuyAllowance: CheckManualBuyAllowanceUseCase
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "DashboardViewModel"
        private const val STALENESS_THRESHOLD_MS = 5 * 60 * 1000L // 5 minutes
        /** Longer than one purchase request may take (45 s timeout) plus bookkeeping. */
        private const val IN_FLIGHT_GRACE_MS = 2 * 60 * 1000L

        /** Cards follow the store, prices and the environment, so a switch re-filters. */
        internal fun sharedPlanCardsFlow(
            plans: Flow<List<SharedPlan>?>,
            prices: Flow<Map<String, BigDecimal>>,
            isSandbox: Flow<Boolean>
        ): Flow<List<SharedPlanCardInfo>> = combine(plans, prices, isSandbox) { p, pr, sandbox ->
            sharedPlanCards(p.orEmpty(), sandbox, pr)
        }

        /** Shared plans of [isSandbox] environment by name; [prices] are keyed "CRYPTO/FIAT". */
        internal fun sharedPlanCards(
            plans: List<SharedPlan>,
            isSandbox: Boolean,
            prices: Map<String, BigDecimal>
        ): List<SharedPlanCardInfo> = plans
            .filter { it.isSandbox == isSandbox }
            .sortedBy { it.displayName.lowercase() }
            .map { plan ->
                val price = prices["${plan.crypto}/${plan.fiat}"]
                SharedPlanCardInfo(
                    plan = plan,
                    currentPrice = price,
                    performancePercent = if (plan.includesAmounts) plan.summary.performancePercent(price) else null,
                    refreshFailed = plan.refreshFailed,
                    // Stored with the plan, so the notice survives an app restart.
                    keyRemoved = plan.keyRevoked && !plan.liveUpdates
                )
            }
    }

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var lastServiceRunning: Boolean? = null
    private var loadDataJob: Job? = null
    private var refreshPricesJob: Job? = null
    private var lastLoadedAt: Long = 0
    private var lastMarketDataFetchedAt: Long = 0

    /**
     * Serializes plan-reorder writes. Without this, rapid drags could enqueue two
     * concurrent `updateAllDisplayOrders` calls with different snapshots of the list
     * and Room's writer thread might commit them out of order, leaving the persisted
     * order inconsistent with the user's final gesture.
     */
    private val reorderMutex = Mutex()

    private val sharedSandbox = MutableStateFlow(userPreferences.processSandboxMode)
    private val sharedPrices = MutableStateFlow<Map<String, BigDecimal>>(emptyMap())

    private var pendingWithoutOrderId: List<Transaction> = emptyList()
    private var reviewRecheckJob: Job? = null

    init {
        loadData()
        observeOpenSells()
        observeSharedPlans()
        viewModelScope.launch {
            combine(
                transactionDao.observeLatestConfirmedPurchasePerPlan(),
                transactionDao.observePurchasesAwaitingReviewList()
            ) { last, pending ->
                last.map { it.toDomain() }.associateBy { it.planId } to pending.map { it.toDomain() }
            }.collect { (last, pending) ->
                // Once any purchase went through, the first-plan guide has done its job.
                if (last.isNotEmpty() && !userPreferences.isFirstPlanGuideDismissed()) {
                    userPreferences.setFirstPlanGuideDismissed(true)
                }
                _uiState.update {
                    it.copy(
                        lastPurchaseByPlan = last,
                        purchaseOverviewLoaded = true,
                        firstPlanGuideDismissed = it.firstPlanGuideDismissed || last.isNotEmpty()
                    )
                }
                pendingWithoutOrderId = pending
                publishPurchasesAwaitingReview()
            }
        }
        refreshAutomationHealth()
    }

    /**
     * A purchase that is being sent right now also has no order ID yet. Only a pending
     * purchase older than [IN_FLIGHT_GRACE_MS] is really waiting for the user, so younger
     * ones are held back and re-checked when they cross that age.
     */
    private fun publishPurchasesAwaitingReview() {
        val now = System.currentTimeMillis()
        val (settled, inFlight) = pendingWithoutOrderId.partition {
            now - it.executedAt.toEpochMilli() >= IN_FLIGHT_GRACE_MS
        }
        _uiState.update { it.copy(purchasesAwaitingReview = settled) }
        reviewRecheckJob?.cancel()
        val youngest = inFlight.minOfOrNull { it.executedAt.toEpochMilli() } ?: return
        reviewRecheckJob = viewModelScope.launch {
            kotlinx.coroutines.delay((youngest + IN_FLIGHT_GRACE_MS - now).coerceAtLeast(1_000L))
            publishPurchasesAwaitingReview()
        }
    }

    /**
     * Continuously observe open (PENDING / PARTIAL) SELL orders so the dashboard
     * "Open sells" cards update reactively when an order fills, the user cancels,
     * or a new sell wizard submits a fresh order. Only emits when global trading
     * is enabled - avoids surfacing the cards for users who haven't opted in.
     */
    private fun observeOpenSells() {
        if (!userPreferences.isTradingEnabled()) return
        viewModelScope.launch {
            transactionDao.observeAllOpenSells().collect { entities ->
                val grouped = entities.map { it.toDomain() }.groupBy { it.planId }
                _uiState.update { it.copy(openSellsByPlan = grouped) }
            }
        }
    }

    private fun observeSharedPlans() {
        viewModelScope.launch {
            try {
                sharedPlanStore.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Loading shared plans failed", e)
            }
        }
        viewModelScope.launch {
            sharedPlanStore.plans.filterNotNull().collectLatest { loadSharedPrices(it) }
        }
        viewModelScope.launch {
            sharedPlanCardsFlow(sharedPlanStore.plans, sharedPrices, sharedSandbox).collect { cards -> _uiState.update { it.copy(sharedPlans = cards) } }
        }
    }

    private suspend fun loadSharedPrices(plans: List<SharedPlan>) {
        val prices = mutableMapOf<String, BigDecimal>()
        plans.filter { it.isSandbox == userPreferences.processSandboxMode }
            .map { it.crypto to it.fiat }.distinct()
            .forEach { (crypto, fiat) ->
                try {
                    marketDataService.getCachedPrice(crypto, fiat)?.let { prices["$crypto/$fiat"] = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // No price: the card just shows no performance.
                }
            }
        sharedPrices.value = prices
    }

    /** Environment switched in settings: re-filter shared plans and fetch prices for the new one. */
    private fun updateSharedEnvironment() {
        val now = userPreferences.processSandboxMode
        if (sharedSandbox.value == now) return
        sharedSandbox.value = now
        viewModelScope.launch { loadSharedPrices(sharedPlanStore.plans.value.orEmpty()) }
    }

    private fun loadData() {
        updateSharedEnvironment()
        loadDataJob?.cancel()
        loadDataJob = viewModelScope.launch {
            val isSandbox = userPreferences.isSandboxMode()
            val showMarketPulse = userPreferences.isMarketPulseEnabled()
            val isMarketPulseExpanded = userPreferences.isMarketPulseExpanded()
            _uiState.update {
                it.copy(
                    isLoading = true,
                    isSandboxMode = isSandbox,
                    showMarketPulse = showMarketPulse,
                    isMarketPulseExpanded = isMarketPulseExpanded
                )
            }

            combine(
                // Skip emits that only differ by displayOrder: after a drag-reorder the
                // DAO Flow re-emits with identical content but a new ordering. Without
                // this guard, collectLatest would cancel in-flight balance/price fetches
                // on every swap and restart them from scratch (API spam + UI flicker).
                dcaPlanDao.getAllPlans().distinctUntilChanged { old, new ->
                    val oldById = old.associateBy { it.id }
                    val newById = new.associateBy { it.id }
                    oldById.keys == newById.keys &&
                        oldById.all { (id, entity) ->
                            val other = newById.getValue(id)
                            entity.copy(displayOrder = 0) == other.copy(displayOrder = 0)
                        }
                },
                transactionDao.getHoldingsByPairFlow(),
                // Fold connections into the combine so we don't do per-emit DB lookups
                // for connection names. Re-emits naturally when the user renames a
                // connection on the Exchange Management screen.
                exchangeConnectionDao.getAllFlow()
            ) { planEntities, dbHoldings, connections ->
                Triple(planEntities, dbHoldings, connections)
            }.collectLatest { (planEntities, dbHoldings, connections) ->
                refreshPricesJob?.cancel()
                val plans = planEntities.map { it.toDomain() }

                val holdings = mapHoldings(dbHoldings)

                val hasEnabledPlans = plans.any { it.isEnabled }
                ensureServiceState(hasEnabledPlans)
                if (hasEnabledPlans) {
                    launch { DcaAlarmScheduler.scheduleNextAlarm(application) }
                }

                val connectionNames: Map<Long, String> = connections.associate { it.id to it.name }

                val plansWithBalance = plans.map { plan ->
                    val accumulated = if (plan.targetAmount != null) {
                        try {
                            BigDecimal(transactionDao.getAccumulatedCryptoByPlan(plan.id))
                        } catch (_: Exception) { null }
                    } else null
                    val held = if (plan.planType == PlanType.SELL_ONLY) {
                        try { heldCryptoOf(plan.id) } catch (_: Exception) { null }
                    } else null
                    DcaPlanWithBalance(
                        plan = plan,
                        accumulatedCrypto = accumulated,
                        heldCrypto = held,
                        connectionName = connectionNames[plan.connectionId] ?: ""
                    )
                }

                // Merge existing prices into fresh holdings to avoid KPI flash
                val existingPrices = _uiState.value.holdings.associateBy(
                    { "${it.crypto}/${it.fiat}" },
                    { it }
                )
                val mergedHoldings = holdings.map { h ->
                    val key = "${h.crypto}/${h.fiat}"
                    val existing = existingPrices[key]
                    if (existing?.currentPrice != null) {
                        h.copy(
                            currentPrice = existing.currentPrice,
                            currentValue = existing.currentValue,
                            roiAbsolute = existing.roiAbsolute,
                            roiPercent = existing.roiPercent
                        )
                    } else h
                }

                // Check missed purchases from plans
                val missedPurchases = planEntities
                    .filter { it.missedPurchaseCount > 0 && it.canBuy() }
                    .map {
                        MissedPurchaseInfo(
                            planId = it.id,
                            crypto = it.crypto,
                            exchangeName = it.exchange.displayName,
                            missedCount = it.missedPurchaseCount
                        )
                    }

                // Check network retry state from plans
                val retryPlans = planEntities
                    .filter { it.networkRetryCount > 0 }
                    .map {
                        NetworkRetryPlan(
                            planId = it.id,
                            crypto = it.crypto,
                            exchangeName = it.exchange.displayName,
                            retryCount = it.networkRetryCount,
                            nextRetryAt = it.nextNetworkRetryAt
                        )
                    }

                _uiState.update { state ->
                    state.copy(
                        activePlans = plansWithBalance,
                        holdings = mergedHoldings,
                        isLoading = false,
                        missedPurchases = missedPurchases,
                        networkRetryInfo = if (retryPlans.isNotEmpty()) {
                            NetworkRetryInfo(plans = retryPlans, dismissed = false)
                        } else {
                            NetworkRetryInfo()
                        }
                    )
                }

                // collectLatest cancels previous block on new emission,
                // so these child coroutines are automatically cancelled
                // Fetch market indicators first (sequentially) to warm CryptoDataCache,
                // so fetchPricesForHoldings gets cache hits via getCachedPrice
                if (showMarketPulse) {
                    launch { fetchMarketIndicators(plans) }
                }
                launch { fetchPricesForHoldings(mergedHoldings) }
                launch { fetchBalancesForPlans(plans, isSandbox) }
                lastLoadedAt = System.currentTimeMillis()
            }
        }
    }

    private fun mapHoldings(dbHoldings: List<CryptoFiatHolding>): List<CryptoHoldingWithPrice> {
        return try {
            dbHoldings.map { holding ->
                val totalCrypto = try { BigDecimal(holding.totalCrypto) } catch (_: Exception) { BigDecimal.ZERO }
                val totalFiat = try { BigDecimal(holding.totalFiat) } catch (_: Exception) { BigDecimal.ZERO }
                val avgPrice = if (totalCrypto > BigDecimal.ZERO) {
                    totalFiat.divide(totalCrypto, 2, RoundingMode.HALF_UP)
                } else BigDecimal.ZERO

                CryptoHoldingWithPrice(
                    crypto = holding.crypto,
                    fiat = holding.fiat,
                    totalCryptoAmount = totalCrypto,
                    totalInvested = totalFiat,
                    averageBuyPrice = avgPrice,
                    currentPrice = null,
                    currentValue = null,
                    roiAbsolute = null,
                    roiPercent = null,
                    transactionCount = holding.transactionCount
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error mapping holdings", e)
            emptyList()
        }
    }

    private suspend fun fetchPricesForHoldings(
        holdings: List<CryptoHoldingWithPrice>,
        manageLoadingState: Boolean = true
    ) {
        if (holdings.isEmpty()) return
        if (manageLoadingState) _uiState.update { it.copy(isPriceLoading = true) }
        val updatedHoldings = holdings.map { holding ->
            try {
                val price = marketDataService.getCachedPrice(holding.crypto, holding.fiat)
                if (price != null) {
                    val currentValue = holding.totalCryptoAmount.multiply(price)
                    val roiAbsolute = currentValue.subtract(holding.totalInvested)
                    val roiPercent = if (holding.totalInvested > BigDecimal.ZERO) {
                        roiAbsolute.divide(holding.totalInvested, 4, RoundingMode.HALF_UP)
                            .multiply(BigDecimal(100))
                            .setScale(2, RoundingMode.HALF_UP)
                    } else null
                    holding.copy(
                        currentPrice = price,
                        currentValue = currentValue.setScale(2, RoundingMode.HALF_UP),
                        roiAbsolute = roiAbsolute.setScale(2, RoundingMode.HALF_UP),
                        roiPercent = roiPercent
                    )
                } else holding
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching price for ${holding.crypto}/${holding.fiat}", e)
                holding
            }
        }
        coroutineContext.ensureActive()
        if (manageLoadingState) {
            _uiState.update { it.copy(holdings = updatedHoldings, isPriceLoading = false) }
        } else {
            _uiState.update { it.copy(holdings = updatedHoldings) }
        }
    }

    private suspend fun heldCryptoOf(planId: Long): BigDecimal {
        val filled = transactionDao.getTransactionsByPlanSync(planId).filter { it.status.hasFilledPortion }
        return filled.filter { it.side == TransactionSide.BUY }.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.cryptoAmount } -
            filled.filter { it.side == TransactionSide.SELL }.fold(BigDecimal.ZERO) { acc, tx -> acc + tx.cryptoAmount }
    }

    private suspend fun fetchBalancesForPlans(plans: List<DcaPlan>, isSandbox: Boolean) {
        val enabledPlans = plans.filter { it.isEnabled }
        if (enabledPlans.isEmpty()) return

        val thresholdDays = userPreferences.getLowBalanceThresholdDays()
        val existingAccumulated = _uiState.value.activePlans.associate { it.plan.id to it.accumulatedCrypto }
        val existingHeld = _uiState.value.activePlans.associate { it.plan.id to it.heldCrypto }

        // Group by connection+fiat to avoid duplicate API calls. Each connection (envelope)
        // has independent balances even if two connections target the same exchange.
        val balanceCache = mutableMapOf<String, BigDecimal?>()

        val plansWithBalance = plans.map { plan ->
            if (!plan.isEnabled) return@map DcaPlanWithBalance(plan = plan, accumulatedCrypto = existingAccumulated[plan.id], heldCrypto = existingHeld[plan.id])

            val balanceKey = "${plan.connectionId}_${plan.fiat}"
            val balance = balanceCache.getOrPut(balanceKey) {
                try {
                    val credentials = credentialsStore.getCredentials(plan.connectionId, isSandbox)
                        ?: return@getOrPut null
                    val api = exchangeApiFactory.create(credentials)
                    val fetchedBalance = withTimeoutOrNull(10_000) {
                        api.getBalance(plan.fiat)
                    }
                    // Cache in DB per (connectionId, currency)
                    if (fetchedBalance != null) {
                        exchangeBalanceDao.insertBalance(
                            ExchangeBalanceEntity(
                                connectionId = plan.connectionId,
                                currency = plan.fiat,
                                exchange = plan.exchange,
                                balance = fetchedBalance,
                                lastUpdated = Instant.now()
                            )
                        )
                    }
                    fetchedBalance
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching balance for connection=${plan.connectionId}/${plan.fiat}", e)
                    // Try cached balance from DB
                    try {
                        exchangeBalanceDao.getBalance(plan.connectionId, plan.fiat)?.balance
                    } catch (_: Exception) { null }
                }
            }

            // Check withdrawal threshold using live crypto balance from exchange
            val withdrawalThreshold = try {
                withdrawalThresholdDao.getThresholdAmount(plan.connectionId, plan.crypto)
            } catch (_: Exception) { null }
            val cryptoBalanceKey = "${plan.connectionId}_${plan.crypto}"
            val exchangeCryptoBalance = balanceCache.getOrPut(cryptoBalanceKey) {
                try {
                    val creds = credentialsStore.getCredentials(plan.connectionId, isSandbox)
                        ?: return@getOrPut null
                    val api = exchangeApiFactory.create(creds)
                    withTimeoutOrNull(10_000) { api.getBalance(plan.crypto) }
                } catch (_: Exception) { null }
            }
            val isOverThreshold = withdrawalThreshold != null
                && exchangeCryptoBalance != null
                && exchangeCryptoBalance >= withdrawalThreshold

            if (balance != null && plan.amount > BigDecimal.ZERO) {
                val remainingExec = balance.divide(plan.amount, 0, RoundingMode.DOWN).toInt()
                val effectiveInterval = if (plan.cronExpression != null) {
                    com.accbot.dca.domain.util.CronUtils.getIntervalMinutesEstimate(plan.cronExpression) ?: 1440L
                } else {
                    plan.frequency.intervalMinutes
                }
                val remainingMinutes = remainingExec.toLong() * effectiveInterval
                val remainingDaysVal = remainingMinutes / 1440.0
                DcaPlanWithBalance(
                    plan = plan,
                    fiatBalance = balance,
                    remainingExecutions = remainingExec,
                    remainingDays = remainingDaysVal,
                    isLowBalance = remainingDaysVal < thresholdDays,
                    isOverWithdrawalThreshold = isOverThreshold,
                    exchangeCryptoBalance = exchangeCryptoBalance,
                    accumulatedCrypto = existingAccumulated[plan.id],
                    heldCrypto = existingHeld[plan.id]
                )
            } else {
                DcaPlanWithBalance(
                    plan = plan,
                    isOverWithdrawalThreshold = isOverThreshold,
                    exchangeCryptoBalance = exchangeCryptoBalance,
                    accumulatedCrypto = existingAccumulated[plan.id],
                    heldCrypto = existingHeld[plan.id]
                )
            }
        }

        // Guard: only update if the plan set hasn't changed (prevents stale
        // data from a cancelled collectLatest block overwriting fresh data)
        coroutineContext.ensureActive()
        _uiState.update { current ->
            val currentIds = current.activePlans.map { it.plan.id }.toSet()
            val fetchedIds = plansWithBalance.map { it.plan.id }.toSet()
            if (currentIds == fetchedIds) current.copy(activePlans = plansWithBalance) else current
        }
    }

    private suspend fun fetchMarketIndicators(plans: List<DcaPlan>, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastMarketDataFetchedAt < STALENESS_THRESHOLD_MS) return
        _uiState.update { it.copy(isMarketDataLoading = true) }
        try {
            // Fetch Fear & Greed index
            val fearGreed = try {
                marketDataService.getCachedFearGreedIndex()
            } catch (e: Exception) {
                Log.e(TAG, "Error fetching Fear & Greed index", e)
                null
            }

            // Fetch ATH data for each unique crypto/fiat pair
            val uniquePairs = plans.map { it.crypto to it.fiat }.distinct()
            val athData = mutableMapOf<String, CryptoData>()
            for ((crypto, fiat) in uniquePairs) {
                try {
                    val data = marketDataService.getCachedCryptoData(crypto, fiat)
                    if (data != null) {
                        athData[crypto] = data
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error fetching ATH data for $crypto/$fiat", e)
                }
            }

            coroutineContext.ensureActive()
            lastMarketDataFetchedAt = System.currentTimeMillis()
            val currentCryptos = plans.map { it.crypto }.toSet()
            _uiState.update { it.copy(
                fearGreedData = fearGreed ?: it.fearGreedData,
                athDataByCrypto = if (athData.isNotEmpty()) athData
                    else it.athDataByCrypto.filterKeys { k -> k in currentCryptos },
                isMarketDataLoading = false
            ) }

            // Calculate strategy multipliers for non-Classic plans
            val nonClassicPlans = plans.filter { it.strategy !is DcaStrategy.Classic }
            if (nonClassicPlans.isNotEmpty()) {
                val multipliers = mutableMapOf<Long, StrategyMultiplierResult>()
                for (plan in nonClassicPlans) {
                    try {
                        val result = calculateStrategyMultiplier(plan.strategy, plan.crypto, plan.fiat)
                        multipliers[plan.id] = result
                    } catch (e: Exception) {
                        Log.e(TAG, "Error calculating multiplier for plan ${plan.id}", e)
                    }
                }

                coroutineContext.ensureActive()
                _uiState.update { current ->
                    current.copy(
                        activePlans = current.activePlans.map { pwb ->
                            val mult = multipliers[pwb.plan.id]
                            if (mult != null) pwb.copy(strategyMultiplier = mult) else pwb
                        }
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching market indicators", e)
            _uiState.update { it.copy(isMarketDataLoading = false) }
        }
    }

    fun refreshIfStale() {
        refreshPreferences()
        refreshAutomationHealth()
        if (System.currentTimeMillis() - lastLoadedAt > STALENESS_THRESHOLD_MS) {
            marketDataService.invalidateCache()
            loadData()
        }
    }

    fun refreshPreferences() {
        updateSharedEnvironment()
        val wasEnabled = _uiState.value.showMarketPulse
        val nowEnabled = userPreferences.isMarketPulseEnabled()
        _uiState.update {
            it.copy(
                showMarketPulse = nowEnabled,
                isMarketPulseExpanded = userPreferences.isMarketPulseExpanded()
            )
        }
        if (!wasEnabled && nowEnabled) {
            viewModelScope.launch {
                fetchMarketIndicators(_uiState.value.activePlans.map { it.plan }, force = true)
            }
        }
    }

    fun toggleMarketPulseExpanded() {
        val newValue = !_uiState.value.isMarketPulseExpanded
        userPreferences.setMarketPulseExpanded(newValue)
        _uiState.update { it.copy(isMarketPulseExpanded = newValue) }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, isPriceLoading = true) }
            marketDataService.invalidateCache()
            lastMarketDataFetchedAt = 0
            refreshPricesJob?.cancel()
            try {
                val state = _uiState.value
                val plans = state.activePlans.map { it.plan }
                coroutineScope {
                    launch { loadData() }
                    launch { fetchPricesForHoldings(state.holdings, manageLoadingState = false) }
                    launch {
                        try {
                            refreshSharedPlans.refreshAll(userPreferences.processSandboxMode)
                            loadSharedPrices(sharedPlanStore.plans.value.orEmpty())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Shared plan refresh failed", e)
                        }
                    }
                    if (state.showMarketPulse) {
                        launch { fetchMarketIndicators(plans, force = true) }
                    }
                }
            } finally {
                kotlinx.coroutines.delay(1000)
                _uiState.update { it.copy(isRefreshing = false, isPriceLoading = false) }
            }
        }
    }

    private fun ensureServiceState(shouldRun: Boolean) {
        if (shouldRun == lastServiceRunning) return
        lastServiceRunning = shouldRun

        if (shouldRun) {
            DcaForegroundService.start(application)
            DcaWorker.schedule(application)
        } else {
            DcaForegroundService.stop(application)
            DcaWorker.cancel(application)
            DcaAlarmScheduler.cancelAlarm(application)
        }
    }

    fun togglePlan(planId: Long) {
        viewModelScope.launch {
            val plan = dcaPlanDao.getPlanById(planId) ?: return@launch
            dcaPlanDao.setEnabled(planId, !plan.isEnabled)
            DcaAlarmScheduler.scheduleNextAlarm(application)
        }
    }

    /**
     * Move a plan from [fromIndex] to [toIndex] in the dashboard display order.
     * Re-assigns sequential displayOrder values (0, 1, 2, ...) to all plans.
     *
     * Persistence is serialized through [reorderMutex] so rapid drags can't commit
     * their snapshots out of order. The optimistic UI update still happens
     * synchronously so the list feels responsive even while a previous write is
     * still draining.
     */
    fun reorderPlans(fromIndex: Int, toIndex: Int) {
        val plans = _uiState.value.activePlans.toMutableList()
        if (fromIndex !in plans.indices || toIndex !in plans.indices) return
        if (fromIndex == toIndex) return
        val moved = plans.removeAt(fromIndex)
        plans.add(toIndex, moved)
        // Update UI immediately for responsive feel
        _uiState.update { it.copy(activePlans = plans) }
        // Persist new order (serialized)
        val planOrders = plans.mapIndexed { index, pwb -> pwb.plan.id to index }
        viewModelScope.launch {
            reorderMutex.withLock {
                dcaPlanDao.updateAllDisplayOrders(planOrders)
            }
        }
    }

    fun runDcaNow() {
        DcaWorker.runNow(application)
        _uiState.update { it.copy(runNowTriggered = true) }
    }

    fun showRunNowSheet() {
        _uiState.update { it.copy(showRunNowSheet = true) }
    }

    fun hideRunNowSheet() {
        _uiState.update { it.copy(showRunNowSheet = false) }
    }

    /** Selection waiting for the over-limit confirmation, and which of it needs a token. */
    private var pendingRunPlanIds: List<Long> = emptyList()
    private var pendingOverLimitIds: Set<Long> = emptySet()

    fun runSelectedPlans(planIds: List<Long>) {
        hideRunNowSheet()
        if (planIds.isEmpty()) return
        viewModelScope.launch {
            val planIds = planIds.filter { id ->
                _uiState.value.activePlans.firstOrNull { it.plan.id == id }?.plan?.canBuy() != false
            }
            if (planIds.isEmpty()) return@launch
            val checks = planIds.associateWith { checkManualBuyAllowance(it) }
            val over = checks.filterValues { it.needsConfirmation }
            if (over.isEmpty()) {
                dispatchRun(planIds, emptySet())
                return@launch
            }
            val plansById = _uiState.value.activePlans.associateBy { it.plan.id }
            pendingRunPlanIds = planIds
            pendingOverLimitIds = over.keys
            _uiState.update {
                it.copy(
                    runNowConfirm = over.map { (id, check) ->
                        val plan = plansById[id]?.plan
                        val label = plan?.name?.takeIf { n -> n.isNotBlank() }
                            ?: plan?.let { p -> "${p.crypto}/${p.fiat}" }
                            ?: id.toString()
                        label to check
                    }
                )
            }
        }
    }

    fun confirmRunSelected() {
        val ids = pendingRunPlanIds
        val over = pendingOverLimitIds
        pendingRunPlanIds = emptyList()
        pendingOverLimitIds = emptySet()
        _uiState.update { it.copy(runNowConfirm = emptyList()) }
        if (ids.isNotEmpty()) dispatchRun(ids, over)
    }

    fun dismissRunSelectedConfirm() {
        pendingRunPlanIds = emptyList()
        pendingOverLimitIds = emptySet()
        _uiState.update { it.copy(runNowConfirm = emptyList()) }
    }

    /** Plans in [overLimitIds] were confirmed by the user and get a one-shot token each. */
    private fun dispatchRun(planIds: List<Long>, overLimitIds: Set<Long>) {
        val allEnabled = _uiState.value.activePlans
            .filter { it.plan.isEnabled && it.plan.canBuy() }
            .map { it.plan.id }
        if (overLimitIds.isEmpty() && planIds.toSet() == allEnabled.toSet()) {
            DcaWorker.runNow(application)
        } else {
            planIds.forEach {
                val token = if (it in overLimitIds) java.util.UUID.randomUUID().toString() else null
                DcaWorker.runPlan(application, it, confirmToken = token)
            }
        }
        _uiState.update { it.copy(runNowTriggered = true) }
    }

    fun clearRunNowTriggered() {
        _uiState.update { it.copy(runNowTriggered = false) }
    }

    fun runRetryPlans() {
        val plans = _uiState.value.networkRetryInfo.plans
        if (plans.isEmpty()) return
        _uiState.update {
            it.copy(
                networkRetryInfo = NetworkRetryInfo(dismissed = true),
                runNowTriggered = true
            )
        }
        viewModelScope.launch {
            plans.forEach { dcaPlanDao.resetNetworkRetry(it.planId) }
            plans.forEach { DcaWorker.runPlan(application, it.planId) }
        }
    }

    fun executeMissedPurchases(planId: Long, count: Int) {
        _uiState.update {
            it.copy(
                runNowTriggered = true,
                missedPurchases = it.missedPurchases.filter { m -> m.planId != planId }
            )
        }
        // missedPurchaseCount is NOT reset here - the worker consumes it as a persisted
        // checkpoint (one decrement per completed catch-up buy), so a worker replayed
        // after process death resumes instead of re-buying from the start.
        DcaWorker.runMissedPurchases(application, planId, count)
    }

    fun dismissMissedPurchases(planId: Long) {
        _uiState.update {
            it.copy(missedPurchases = it.missedPurchases.filter { m -> m.planId != planId })
        }
        viewModelScope.launch {
            dcaPlanDao.resetMissedPurchaseCount(planId)
        }
    }

    /** Re-checks battery / alarm / notification permissions (they change outside the app). */
    fun refreshAutomationHealth() {
        _uiState.update {
            it.copy(
                automationHealth = AutomationHealthChecker.check(application),
                dismissedAutomationIssues = userPreferences.getDismissedAutomationIssues(),
                firstPlanGuideDismissed = userPreferences.isFirstPlanGuideDismissed()
            )
        }
    }

    fun dismissAutomationWarning() {
        val keys = _uiState.value.automationHealth.issues.map { it.key }.toSet()
        userPreferences.setDismissedAutomationIssues(keys)
        _uiState.update { it.copy(dismissedAutomationIssues = keys) }
    }

    fun dismissSandboxNotice() {
        _uiState.update { it.copy(sandboxNoticeDismissed = true) }
    }

    fun dismissFirstPlanGuide() {
        userPreferences.setFirstPlanGuideDismissed(true)
        _uiState.update { it.copy(firstPlanGuideDismissed = true) }
    }

    fun dismissRetryBanner() {
        val plans = _uiState.value.networkRetryInfo.plans
        _uiState.update { it.copy(networkRetryInfo = NetworkRetryInfo(dismissed = true)) }
        viewModelScope.launch {
            plans.forEach { dcaPlanDao.resetNetworkRetry(it.planId) }
        }
    }
}
