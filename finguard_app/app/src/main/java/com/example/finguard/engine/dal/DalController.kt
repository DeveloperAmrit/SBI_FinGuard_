package com.example.finguard.engine.dal

import android.content.Context
import com.example.finguard.data.auth.AuthManager
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.data.remote.BankApiClient
import com.example.finguard.data.remote.DalLockRequest
import com.example.finguard.data.remote.DalUnlockRequest
import com.example.finguard.engine.assistant.ActionResult
import com.example.finguard.service.DalAccessibilityService
import com.example.finguard.util.PipelineLogger
import com.example.finguard.worker.DalReleaseWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Dynamic App & Service Locker (DAL) — the real controller.
 *
 * A DAL lock has **two halves**, engaged together:
 *  1. **Device side** — the [DalAccessibilityService] blocks UPI/banking apps with
 *     a full-screen overlay (visible "Protection Mode" or a stealth "network down"
 *     screen). This is instant and works fully offline.
 *  2. **Server side** — a best-effort call to the FinGuard Bank freezes the account's
 *     services so money can't move even if the device overlay is bypassed. This
 *     **fails open**: if the bank is unreachable, the device lock still stands.
 *
 * Two presentation modes ([DalMode]):
 *  - **PROTECTION** — visible; used for general CRITICAL threats (screen-share,
 *    SIM-swap, deepfake, chatbot safety-net). Tells the user why.
 *  - **STEALTH** — fakes a network outage; used for **digital arrest** and the
 *    user's **emergency gesture**, so a coercing scammer never sees FinGuard
 *    intervene. Auto-releases after 24h.
 *
 * The public [emergencyLock]/[releaseLock] API is unchanged so existing callers
 * (the chatbot [com.example.finguard.engine.assistant.AssistantOrchestrator]) keep
 * working; digital-arrest reasons are automatically routed to STEALTH.
 */
object DalController {

    private const val LAYER = "DAL"
    private const val STEALTH_DURATION_HOURS = 24

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ── Public API used across the app ───────────────────────────────────────

    /**
     * Engage an emergency lock because an active scam is in progress (chatbot /
     * ASE / POE non-specific). Digital-arrest reasons route to STEALTH; everything
     * else uses the visible PROTECTION mode.
     */
    fun emergencyLock(context: Context, reason: String): ActionResult {
        val stealth = reason.lowercase().let {
            it.contains("digital_arrest") || it.contains("digital arrest")
        }
        return if (stealth) {
            engage(context, DalMode.STEALTH, reason, source = "CHATBOT", signalType = "DIGITAL_ARREST")
        } else {
            engage(context, DalMode.PROTECTION, reason, source = "CHATBOT", signalType = null)
        }
    }

    /** Release a previously engaged lock (device + server). */
    fun releaseLock(context: Context, source: String = "USER"): ActionResult {
        DalState.release(context)
        DalReleaseWorker.cancel(context)
        DalAccessibilityService.refresh(context)
        callBankUnlock(context, source = source)
        PipelineLogger.info(context, LAYER, "🔓 Protection released (device + bank)", "source=$source")
        return ActionResult(success = true, userMessage = "Protection Mode turned off.")
    }

    /**
     * The active, high-confidence threats that caused (or would re-cause) a lock.
     * Shown to the user in the release-confirmation dialog so they know exactly
     * what they're acknowledging as cleared.
     */
    suspend fun activeThreats(context: Context): List<PatternEntity> =
        AppDatabase.getDatabase(context).patternDao().getHighConfidenceActivePatterns()

    /**
     * Release the lock **because the user has confirmed the threats are cleared.**
     *
     * This is the app-UI removal path: it dismisses the active high-confidence POE
     * patterns (marking them DISMISSED) **before** releasing, so the next reactive
     * POE scan won't immediately re-engage the lock. Returns how many threats were
     * acknowledged/dismissed.
     */
    suspend fun acknowledgeThreatsAndRelease(context: Context, source: String = "USER"): Int {
        val dao = AppDatabase.getDatabase(context).patternDao()
        val active = dao.getHighConfidenceActivePatterns()
        val now = System.currentTimeMillis()
        for (p in active) {
            dao.updatePattern(p.copy(status = "DISMISSED", updatedAt = now))
        }
        releaseLock(context, source)
        PipelineLogger.info(context, LAYER,
            "✅ User confirmed threats cleared — dismissed ${active.size} pattern(s) & released lock")
        return active.size
    }

    /**
     * Trigger the stealth "network-down" lock — the emergency gesture and POE
     * digital-arrest both call this. Auto-releases after 24h.
     */
    fun triggerStealthNetworkDown(context: Context, reason: String, source: String): ActionResult =
        engage(context, DalMode.STEALTH, reason, source, signalType = "DIGITAL_ARREST")

    /** Route a POE/ASE signal type to the right mode and engage. */
    fun engageForSignal(context: Context, signalType: String, source: String, reason: String): ActionResult {
        val mode = if (signalType.equals("DIGITAL_ARREST", ignoreCase = true))
            DalMode.STEALTH else DalMode.PROTECTION
        return engage(context, mode, reason, source, signalType)
    }

    // ── Core engage ──────────────────────────────────────────────────────────

    private fun engage(
        context: Context,
        mode: DalMode,
        reason: String,
        source: String,
        signalType: String?
    ): ActionResult {
        if (!DalConfig.isEnabled(context)) {
            PipelineLogger.warn(context, LAYER, "DAL disabled by user — lock request ignored", "reason=$reason")
            return ActionResult(success = false, userMessage = "Protection is currently turned off in settings.")
        }

        val durationHours = if (mode == DalMode.STEALTH) STEALTH_DURATION_HOURS else 0
        val expiresAt = if (durationHours > 0)
            System.currentTimeMillis() + durationHours * 3_600_000L else 0L

        // 1) Device side — instant, offline.
        DalState.engage(context, mode, reason, source, expiresAt)
        DalAccessibilityService.refresh(context)
        DalReleaseWorker.schedule(context, durationHours)

        val accessibilityOn = DalAccessibilityService.isEnabled(context)
        if (!accessibilityOn) {
            PipelineLogger.warn(context, LAYER,
                "⚠️ Accessibility not enabled — device app-lock inactive (bank freeze still applies)")
        }

        // 2) Server side — best-effort, fail open.
        callBankLock(context, mode, source, signalType, reason, durationHours)

        PipelineLogger.warn(context, LAYER,
            "🔒 DAL engaged [${mode.name}] source=$source",
            "reason=$reason | accessibility=$accessibilityOn | " +
                (if (durationHours > 0) "auto-release in ${durationHours}h" else "until released"))

        val msg = when (mode) {
            DalMode.STEALTH ->
                "Emergency protection engaged. Your banking & UPI apps will show a " +
                    "network error to anyone trying to pay — for the next 24 hours or until you turn it off."
            DalMode.PROTECTION ->
                "Protection Mode engaged: access to banking and UPI apps has been paused " +
                    "to keep your money safe (reason: $reason)."
        }
        return ActionResult(success = true, userMessage = msg)
    }

    // ── Bank calls (best-effort, fail open) ──────────────────────────────────

    /** The account to freeze: the Guard-tab value, falling back to the signed-in user. */
    private fun dalAccount(context: Context): String? =
        DalConfig.accountNumber(context) ?: AuthManager.accountNumber(context)

    private fun callBankLock(
        context: Context,
        mode: DalMode,
        source: String,
        signalType: String?,
        reason: String,
        durationHours: Int
    ) {
        val account = dalAccount(context)
        if (account.isNullOrBlank()) {
            PipelineLogger.info(context, LAYER, "No linked bank account — skipping server freeze")
            return
        }
        if (BankApiClient.serviceKey.isBlank()) {
            PipelineLogger.warn(context, LAYER, "DAL_SERVICE_KEY not set — skipping server freeze")
            return
        }
        // Map device presentation mode → bank lock mode (PROTECTION == visible HARD).
        val bankMode = if (mode == DalMode.STEALTH) "STEALTH" else "HARD"
        scope.launch {
            try {
                val resp = BankApiClient.bankApi.lock(
                    BankApiClient.serviceKey,
                    DalLockRequest(
                        accountNumber = account,
                        services = listOf("ALL"),
                        source = source,
                        signalType = signalType,
                        reason = reason,
                        mode = bankMode,
                        durationHours = if (durationHours > 0) durationHours else null
                    )
                )
                if (resp.isSuccessful && resp.body()?.ok == true) {
                    PipelineLogger.info(context, LAYER, "🏦 Bank services frozen",
                        "account=****${account.takeLast(4)} | mode=${mode.name}")
                } else {
                    PipelineLogger.warn(context, LAYER, "Bank freeze not applied",
                        "http=${resp.code()} err=${resp.body()?.error?.code}")
                }
            } catch (e: Exception) {
                // Fail open: device lock already active; bank freeze is best-effort.
                PipelineLogger.warn(context, LAYER, "Bank freeze call failed (fail-open)", e.message)
            }
        }
    }

    private fun callBankUnlock(context: Context, source: String) {
        val account = dalAccount(context) ?: return
        if (BankApiClient.serviceKey.isBlank()) return
        scope.launch {
            try {
                BankApiClient.bankApi.unlock(
                    BankApiClient.serviceKey,
                    DalUnlockRequest(accountNumber = account, source = source, reason = "DAL released")
                )
                PipelineLogger.info(context, LAYER, "🏦 Bank services released")
            } catch (e: Exception) {
                PipelineLogger.warn(context, LAYER, "Bank unlock call failed", e.message)
            }
        }
    }
}
