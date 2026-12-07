package com.accbot.dca.data.local

import android.content.Context
import android.content.SharedPreferences
import java.time.Duration
import java.time.Instant

/**
 * Remembers one-time confirmation tokens of manual "Buy now" runs above the safety limit, so a
 * replayed WorkManager job (process death, retry) can never place a second buy for the same
 * confirmation. Stored in plain SharedPreferences, excluded from backup (see backup rules):
 * a restored token list must never block or unblock buys on another device.
 */
class ManualBuyTokenStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Returns true only the first time [token] is seen within [TOKEN_TTL]. The token is
     * persisted synchronously before returning true, so the caller may send the order only
     * after this call. Records older than [TOKEN_TTL] are dropped. A failed write returns
     * false (no buy) rather than risking a second buy.
     */
    fun consume(token: String, now: Instant = Instant.now()): Boolean = synchronized(LOCK) {
        if (token.isBlank()) return false
        val cutoff = now.minus(TOKEN_TTL).toEpochMilli()
        val editor = prefs.edit()
        for ((key, value) in prefs.all) {
            if ((value as? Long ?: Long.MIN_VALUE) < cutoff) editor.remove(key)
        }
        val seenAt = prefs.getLong(token, Long.MIN_VALUE)
        if (seenAt >= cutoff) {
            editor.commit()
            return false
        }
        editor.putLong(token, now.toEpochMilli())
        editor.commit()
    }

    companion object {
        const val PREFS_NAME = "accbot_manual_buy_tokens"
        /** WorkManager replays arrive within minutes; a day is a wide margin. */
        val TOKEN_TTL: Duration = Duration.ofHours(24)
        private val LOCK = Any()
    }
}
