package com.example.finguard.engine.dal

import android.content.Context

/** How the device-side lock is presented over a frozen app. */
enum class DalMode {
    /** Visible "Protection Mode" — a FinGuard-branded block screen with the reason. */
    PROTECTION,

    /** Stealth — a generic "no connection" screen with no FinGuard fingerprint. */
    STEALTH
}

/** Snapshot of the current DAL lock. */
data class LockInfo(
    val mode: DalMode,
    val reason: String,
    val source: String,
    val engagedAtMs: Long,
    /** Auto-release time; 0 = until manually released. */
    val expiresAtMs: Long
)

/**
 * Persisted runtime state of the DAL lock (survives process/service restarts).
 *
 * The accessibility service reads [current]/[isActive] to decide whether to block
 * a foregrounded banking/UPI app, and which overlay to show.
 */
object DalState {

    private const val PREFS = "dal_state"
    private const val KEY_LOCKED = "locked"
    private const val KEY_MODE = "mode"
    private const val KEY_REASON = "reason"
    private const val KEY_SOURCE = "source"
    private const val KEY_ENGAGED = "engaged_at"
    private const val KEY_EXPIRES = "expires_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun engage(
        context: Context,
        mode: DalMode,
        reason: String,
        source: String,
        expiresAtMs: Long
    ) {
        prefs(context).edit()
            .putBoolean(KEY_LOCKED, true)
            .putString(KEY_MODE, mode.name)
            .putString(KEY_REASON, reason)
            .putString(KEY_SOURCE, source)
            .putLong(KEY_ENGAGED, System.currentTimeMillis())
            .putLong(KEY_EXPIRES, expiresAtMs)
            .apply()
    }

    fun release(context: Context) {
        prefs(context).edit().putBoolean(KEY_LOCKED, false).apply()
    }

    /** Current lock snapshot, or null if not locked / expired. */
    fun current(context: Context): LockInfo? {
        val p = prefs(context)
        if (!p.getBoolean(KEY_LOCKED, false)) return null
        val expires = p.getLong(KEY_EXPIRES, 0L)
        if (expires in 1 until System.currentTimeMillis()) {
            // Expired — clear lazily and report unlocked.
            release(context)
            return null
        }
        val mode = runCatching { DalMode.valueOf(p.getString(KEY_MODE, DalMode.PROTECTION.name)!!) }
            .getOrDefault(DalMode.PROTECTION)
        return LockInfo(
            mode = mode,
            reason = p.getString(KEY_REASON, "") ?: "",
            source = p.getString(KEY_SOURCE, "") ?: "",
            engagedAtMs = p.getLong(KEY_ENGAGED, 0L),
            expiresAtMs = expires
        )
    }

    fun isActive(context: Context): Boolean = current(context) != null
}
