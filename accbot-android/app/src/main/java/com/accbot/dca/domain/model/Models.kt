package com.accbot.dca.domain.model

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.accbot.dca.R
import com.google.gson.annotations.SerializedName
import java.math.BigDecimal
import java.time.Instant

/**
 * Sandbox support levels for exchanges
 */
enum class SandboxSupport {
    FULL,           // Supported spot testnet (Binance)
    PAPER_TRADING,  // Paper trading mode (Bitfinex)
    FUTURES_ONLY,   // Only futures demo available (Kraken)
    NONE            // No supported spot sandbox
}

/**
 * Supported cryptocurrency exchanges
 */
enum class Exchange(
    val displayName: String,
    @DrawableRes val logoRes: Int,
    val supportedFiats: List<String>,
    val supportedCryptos: List<String>,
    val minOrderSize: Map<String, BigDecimal>,
    val sandboxSupport: SandboxSupport
) {
    COINMATE(
        displayName = "Coinmate",
        logoRes = R.drawable.ic_exchange_coinmate,
        supportedFiats = listOf("EUR", "CZK"),
        supportedCryptos = listOf("BTC", "ETH", "LTC"),
        minOrderSize = mapOf("EUR" to BigDecimal("2"), "CZK" to BigDecimal("50")),
        sandboxSupport = SandboxSupport.NONE
    ),
    BINANCE(
        displayName = "Binance",
        logoRes = R.drawable.ic_exchange_binance,
        supportedFiats = listOf("EUR", "USDC"),
        supportedCryptos = listOf("BTC", "ETH", "BNB", "SOL", "ADA", "DOT"),
        minOrderSize = mapOf("EUR" to BigDecimal("5"), "USDC" to BigDecimal("5")),
        sandboxSupport = SandboxSupport.FULL
    ),
    KRAKEN(
        displayName = "Kraken",
        logoRes = R.drawable.ic_exchange_kraken,
        supportedFiats = listOf("EUR", "USD", "GBP"),
        supportedCryptos = listOf("BTC", "ETH", "SOL", "DOT", "XNO"),
        minOrderSize = mapOf("EUR" to BigDecimal("10"), "USD" to BigDecimal("10")),
        sandboxSupport = SandboxSupport.FUTURES_ONLY
    ),
    KUCOIN(
        displayName = "KuCoin",
        logoRes = R.drawable.ic_exchange_kucoin,
        supportedFiats = listOf("USDT"),
        supportedCryptos = listOf("BTC", "ETH", "SOL", "ADA"),
        minOrderSize = mapOf("USDT" to BigDecimal("10")),
        sandboxSupport = SandboxSupport.NONE
    ),
    BITFINEX(
        displayName = "Bitfinex",
        logoRes = R.drawable.ic_exchange_bitfinex,
        supportedFiats = listOf("USD", "EUR"),
        supportedCryptos = listOf("BTC", "ETH"),
        minOrderSize = mapOf("USD" to BigDecimal("25"), "EUR" to BigDecimal("25")),
        sandboxSupport = SandboxSupport.PAPER_TRADING
    ),
    HUOBI(
        displayName = "Huobi",
        logoRes = R.drawable.ic_exchange_huobi,
        supportedFiats = listOf("USDT"),
        supportedCryptos = listOf("BTC", "ETH", "SOL"),
        minOrderSize = mapOf("USDT" to BigDecimal("10")),
        sandboxSupport = SandboxSupport.NONE
    ),
    COINBASE(
        displayName = "Coinbase",
        logoRes = R.drawable.ic_exchange_coinbase,
        supportedFiats = listOf("EUR", "USD", "GBP"),
        supportedCryptos = listOf("BTC", "ETH", "SOL", "ADA"),
        minOrderSize = mapOf("EUR" to BigDecimal("1"), "USD" to BigDecimal("1")),
        sandboxSupport = SandboxSupport.NONE
    );

    /**
     * The fiats a plan for [crypto] can use on this exchange: [supportedFiats] without the
     * ones the exchange has no market for with that coin.
     */
    fun fiatsFor(crypto: String): List<String> =
        supportedFiats - unsupportedFiats[this]?.get(crypto).orEmpty()

    /** [current] if a plan for [crypto] can use it here, otherwise the first fiat that works. */
    fun fiatFor(crypto: String, current: String): String {
        val fiats = fiatsFor(crypto)
        return if (current in fiats) current else fiats.firstOrNull() ?: current
    }

    companion object {
        // Fiats an exchange lists but has no market for with a given coin.
        // Kraken has no NANO/GBP pair, so a GBP plan for XNO would fail on every purchase.
        private val unsupportedFiats: Map<Exchange, Map<String, Set<String>>> by lazy {
            mapOf(KRAKEN to mapOf("XNO" to setOf("GBP")))
        }

        /** Binance LOT_SIZE step sizes per crypto (from /api/v3/exchangeInfo). */
        val binanceLotStepSize = mapOf(
            "BTC" to "0.00001",
            "ETH" to "0.0001",
            "BNB" to "0.001",
            "SOL" to "0.001",
            "ADA" to "0.1",
            "DOT" to "0.01"
        )
    }
}

/**
 * Check if exchange supports full sandbox mode
 */
fun Exchange.supportsSandbox(): Boolean = sandboxSupport == SandboxSupport.FULL

/**
 * Check if exchange supports API-based transaction history import
 */
val Exchange.supportsApiImport: Boolean get() = this in setOf(Exchange.COINMATE, Exchange.BINANCE, Exchange.KRAKEN, Exchange.COINBASE)

/**
 * Whether this exchange has been fully tested and is considered stable.
 */
val Exchange.isStable: Boolean get() = this in setOf(Exchange.COINMATE, Exchange.BINANCE)

/**
 * Get list of available exchanges based on sandbox mode.
 * In sandbox mode, only exchanges with full sandbox support are returned.
 * This is a cached list to avoid recreating on each call.
 */
object ExchangeFilter {
    private val sandboxExchanges: List<Exchange> by lazy {
        Exchange.entries.filter { it.supportsSandbox() }
    }

    private val allExchanges: List<Exchange> by lazy {
        Exchange.entries.filter { it != Exchange.BITFINEX && it != Exchange.HUOBI }
    }

    fun getAvailableExchanges(isSandboxMode: Boolean): List<Exchange> =
        if (isSandboxMode) sandboxExchanges else allExchanges
}

/**
 * DCA purchase frequency options
 */
enum class DcaFrequency(
    @StringRes val displayNameRes: Int,
    val intervalMinutes: Long
) {
    EVERY_15_MIN(R.string.frequency_every_15_min, 15),
    HOURLY(R.string.frequency_hourly, 60),
    EVERY_4_HOURS(R.string.frequency_every_4_hours, 240),
    EVERY_8_HOURS(R.string.frequency_every_8_hours, 480),
    DAILY(R.string.frequency_daily, 1440),
    WEEKLY(R.string.frequency_weekly, 10080),
    CUSTOM(R.string.frequency_custom, 1440)
}

/**
 * DCA Plan configuration - stored locally only
 */
data class DcaPlan(
    val id: Long = 0,
    val exchange: Exchange,
    /** FK to ExchangeConnectionEntity.id - every plan belongs to one connection. */
    val connectionId: Long,
    /** Optional custom label. Empty = UI shows "BTC/EUR" as default title. */
    val name: String = "",
    val crypto: String,
    val fiat: String,
    val amount: BigDecimal,           // Base amount (strategy may modify)
    val frequency: DcaFrequency,
    val cronExpression: String? = null,
    val strategy: DcaStrategy = DcaStrategy.Classic,
    val isEnabled: Boolean = true,
    val withdrawalEnabled: Boolean = false,
    val withdrawalAddress: String? = null,
    val createdAt: Instant = Instant.now(),
    val lastExecutedAt: Instant? = null,
    val nextExecutionAt: Instant? = null,
    val targetAmount: BigDecimal? = null,
    /** Order for Dashboard display. Lower values shown first. */
    val displayOrder: Int = 0,
    /**
     * Opt-in per-plan toggle for sell extension.
     */
    val allowSells: Boolean = false,
    /**
     * Optional profit goal in [fiat]. Null when user didn't specify a target.
     */
    val targetProfitAmount: BigDecimal? = null,
    /** DCA (scheduled buys) or SELL_ONLY (never buys). */
    val planType: PlanType = PlanType.DCA
)

/**
 * API credentials - encrypted and stored locally only.
 *
 * Fields are annotated with @SerializedName so Gson deserialization survives R8 field
 * renaming. Without this, a release build could silently return null fields and every
 * DCA purchase would fail with a cryptic "no credentials" error.
 */
data class ExchangeCredentials(
    @SerializedName("exchange") val exchange: Exchange,
    @SerializedName("apiKey") val apiKey: String,
    @SerializedName("apiSecret") val apiSecret: String,
    @SerializedName("passphrase") val passphrase: String? = null, // Some exchanges require this (KuCoin, Coinbase)
    @SerializedName("clientId") val clientId: String? = null    // Coinmate requires separate Client ID
)

/**
 * Purchase transaction record
 */
data class Transaction(
    val id: Long = 0,
    val planId: Long,
    val exchange: Exchange,
    /** Optional connection reference; null for legacy or post-deletion. */
    val connectionId: Long? = null,
    val crypto: String,
    val fiat: String,
    val fiatAmount: BigDecimal,
    val cryptoAmount: BigDecimal,
    val price: BigDecimal,
    val fee: BigDecimal,
    val feeAsset: String = "",
    val status: TransactionStatus,
    val exchangeOrderId: String? = null,
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val executedAt: Instant = Instant.now(),
    /**
     * BUY for DCA purchases (default), SELL for limit sell orders.
     */
    val side: TransactionSide = TransactionSide.BUY,
    /**
     * Requested limit price for SELL orders; null for market BUYs.
     */
    val limitPrice: BigDecimal? = null,
    /**
     * Original requested crypto amount for SELL orders (fixed across lifecycle).
     * [cryptoAmount] tracks filled amount progressively. Null for BUYs.
     */
    val requestedCryptoAmount: BigDecimal? = null,
    /** What initiated this purchase. Only SCHEDULED buys count toward the safety breaker. */
    val trigger: PurchaseTrigger = PurchaseTrigger.SCHEDULED,
    /** True for transactions the user entered by hand. */
    val isManualEntry: Boolean = false
)

enum class TransactionStatus {
    PENDING,
    COMPLETED,
    FAILED,
    PARTIAL,
    /** Terminal partial fill: the order was cancelled, expired, or rejected after
     * some fills had already executed. Unlike [PARTIAL], no unfilled remainder stays
     * open on the exchange and its reservation is released. */
    PARTIAL_CANCELLED,
    /** User or exchange-side cancellation with no fills. Distinct from FAILED (which
     * means the exchange rejected the order outright). */
    CANCELLED;

    /** True while the order is still open on the exchange (reserves unfilled remainder). */
    val isOpen: Boolean
        get() = this == PENDING || this == PARTIAL

    /** True when the transaction has executed fills that count toward holdings, PnL, and proceeds. */
    val hasFilledPortion: Boolean
        get() = this == COMPLETED || this == PARTIAL || this == PARTIAL_CANCELLED

    /** True when the order is finalized and will receive no further fills on the exchange. */
    val isTerminal: Boolean
        get() = !isOpen
}

/**
 * Direction of a transaction - BUY for DCA purchases, SELL for user-initiated limit sell orders.
 */
enum class TransactionSide { BUY, SELL }

/**
 * Withdrawal record
 */
data class Withdrawal(
    val id: Long = 0,
    val planId: Long,
    val exchange: Exchange,
    val crypto: String,
    val amount: BigDecimal,
    val address: String,
    val txHash: String? = null,
    val fee: BigDecimal,
    val status: WithdrawalStatus,
    val errorMessage: String? = null,
    val createdAt: Instant = Instant.now()
)

enum class WithdrawalStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED
}

/**
 * Portfolio statistics - calculated locally
 */
data class PortfolioStats(
    val totalInvestedFiat: Map<String, BigDecimal>,
    val totalCryptoHoldings: Map<String, BigDecimal>,
    val totalTransactions: Int,
    val averageBuyPrice: Map<String, BigDecimal>,
    val lastUpdated: Instant
)

/**
 * DCA execution result
 */
sealed class DcaResult {
    data class Success(
        val transaction: Transaction
    ) : DcaResult()

    data class Error(
        val message: String,
        val retryable: Boolean = true,
        val confirmedRejection: Boolean = false
    ) : DcaResult()
}

/**
 * In-app notification for display in the Notifications tab
 */
data class AppNotification(
    val id: Long,
    val type: com.accbot.dca.data.local.NotificationType,
    val title: String,
    val message: String,
    val planId: Long? = null,
    val crypto: String? = null,
    val exchange: Exchange? = null,
    val connectionId: Long? = null,
    val isRead: Boolean,
    val isArchived: Boolean = false,
    val createdAt: Instant
)

/**
 * Withdrawal threshold configuration - per (crypto, connection) pair.
 *
 * `exchange` is denormalized from the parent connection so UI can group/display by exchange
 * without joining; it is filled in at the ViewModel layer when loading thresholds.
 * `connectionName` may be empty if the connection has no custom name.
 */
data class WithdrawalThreshold(
    val crypto: String,
    val connectionId: Long,
    val exchange: Exchange,
    val connectionName: String,
    val thresholdAmount: BigDecimal
)

/**
 * A single historical trade from an exchange API
 */
data class HistoricalTrade(
    val orderId: String,
    val timestamp: Instant,
    val crypto: String,
    val fiat: String,
    val cryptoAmount: BigDecimal,
    val fiatAmount: BigDecimal,
    val price: BigDecimal,
    val fee: BigDecimal,
    val feeAsset: String,
    val side: String  // "BUY" or "SELL"
)

/**
 * A page of trade history results
 */
data class TradeHistoryPage(
    val trades: List<HistoricalTrade>,
    val hasMore: Boolean
)
