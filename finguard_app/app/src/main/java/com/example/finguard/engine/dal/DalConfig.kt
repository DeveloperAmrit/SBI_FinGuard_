package com.example.finguard.engine.dal

import android.content.Context

/**
 * User-configurable DAL settings, persisted in SharedPreferences and editable
 * from `DalSettingsActivity` (the Guard tab).
 *
 * Covers: the master enable toggle, the linked bank account number (used for the
 * server-side service lock), the emergency gesture, and which apps to freeze.
 */
object DalConfig {

    private const val PREFS = "dal_config"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ACCOUNT = "account_number"
    private const val KEY_GESTURE = "gesture"
    private const val KEY_EXTRA = "extra_locked"       // user-added packages
    private const val KEY_EXCLUDED = "excluded_locked"  // user-removed defaults
    private const val KEY_HEURISTIC = "use_heuristic"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ── Master toggle ────────────────────────────────────────────────────────
    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()

    // ── Linked bank account (for the server-side lock) ───────────────────────
    fun accountNumber(context: Context): String? =
        prefs(context).getString(KEY_ACCOUNT, null)?.takeIf { it.isNotBlank() }

    fun setAccountNumber(context: Context, account: String?) =
        prefs(context).edit().putString(KEY_ACCOUNT, account?.trim()).apply()

    // ── Emergency gesture ────────────────────────────────────────────────────
    fun gesture(context: Context): EmergencyGesture {
        val name = prefs(context).getString(KEY_GESTURE, EmergencyGesture.DEFAULT.name)
        return runCatching { EmergencyGesture.valueOf(name!!) }.getOrDefault(EmergencyGesture.DEFAULT)
    }

    fun setGesture(context: Context, gesture: EmergencyGesture) =
        prefs(context).edit().putString(KEY_GESTURE, gesture.name).apply()

    // ── Locked app set ───────────────────────────────────────────────────────
    fun useHeuristic(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HEURISTIC, true)

    fun setUseHeuristic(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_HEURISTIC, enabled).apply()

    private fun extra(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_EXTRA, emptySet())!!.toSet()

    private fun excluded(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_EXCLUDED, emptySet())!!.toSet()

    fun addLockedPackage(context: Context, pkg: String) {
        prefs(context).edit().putStringSet(KEY_EXTRA, extra(context) + pkg).apply()
    }

    fun removeLockedPackage(context: Context, pkg: String) {
        // Remove from user-added if present, else record as an exclusion of a default.
        val e = extra(context)
        if (e.contains(pkg)) {
            prefs(context).edit().putStringSet(KEY_EXTRA, e - pkg).apply()
        } else {
            prefs(context).edit().putStringSet(KEY_EXCLUDED, excluded(context) + pkg).apply()
        }
    }

    /** The effective set of packages the DAL should freeze. */
    fun lockedPackages(context: Context): Set<String> =
        (LockedApps.DEFAULT_LOCKED + extra(context)) - excluded(context)

    /** True if [pkg] should be blocked during an active lock. */
    fun shouldLock(context: Context, pkg: String): Boolean {
        if (lockedPackages(context).contains(pkg)) return true
        return useHeuristic(context) && LockedApps.looksLikeBankingOrUpi(pkg)
    }
}

/** Supported emergency gestures. Detection notes live in DalAccessibilityService. */
enum class EmergencyGesture(val displayName: String) {
    /** Hold Volume-Down and Volume-Up together (default; reliable via accessibility). */
    VOL_DOWN_UP_HOLD("Volume Down + Volume Up together"),

    /** Press Volume-Down three times quickly. */
    VOL_DOWN_TRIPLE("Volume Down × 3 quickly"),

    /** Press Volume-Up three times quickly. */
    VOL_UP_TRIPLE("Volume Up × 3 quickly"),

    /** Press the power button three times quickly (screen on/off). */
    POWER_TRIPLE("Power button × 3 quickly");

    companion object {
        val DEFAULT = VOL_DOWN_UP_HOLD
    }
}
