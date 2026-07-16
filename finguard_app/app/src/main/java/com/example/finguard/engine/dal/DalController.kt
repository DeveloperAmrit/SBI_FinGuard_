package com.example.finguard.engine.dal

import android.content.Context
import com.example.finguard.engine.assistant.ActionResult
import com.example.finguard.util.PipelineLogger

/**
 * Dynamic App Locker (DAL) — entry point.
 *
 * ⚠️ **PLACEHOLDER.** The real DAL (freeze financial apps / show a full-screen
 * block when an active high-risk threat is detected) is not built yet — see
 * `documentation/docs/09_status_and_roadmap.md`. This object exists so the rest
 * of the app (assistant, POE, ASE) can already *call* DAL through a stable API.
 * When the real engine lands, implement the bodies here and nothing upstream
 * needs to change.
 *
 * Intended real behavior (future):
 *  - Bring up a blocking overlay / lock screen over UPI & banking apps.
 *  - Requires a foreground service + overlay (SYSTEM_ALERT_WINDOW) or an
 *    AccessibilityService, plus a user-facing "emergency freeze" button.
 */
object DalController {

    private const val LAYER = "DAL"

    /**
     * Engage an emergency lock because an active scam is in progress.
     *
     * @param reason short machine reason (e.g. "digital_arrest_in_progress")
     * @return an [ActionResult] describing what (would have) happened.
     */
    fun emergencyLock(context: Context, reason: String): ActionResult {
        // TODO(DAL): replace with real lockdown (overlay + freeze financial apps).
        PipelineLogger.warn(
            context, LAYER,
            "🔒 [PLACEHOLDER] Emergency lock requested",
            "reason=$reason — real DAL not yet implemented; no apps were actually frozen"
        )
        return ActionResult(
            success = true,
            userMessage = "Protection Mode engaged: access to banking and UPI apps " +
                "has been temporarily paused to keep your money safe (reason: $reason)."
        )
    }

    /** Release a previously engaged lock. Placeholder. */
    fun releaseLock(context: Context): ActionResult {
        PipelineLogger.info(context, LAYER, "🔓 [PLACEHOLDER] Lock released")
        return ActionResult(success = true, userMessage = "Protection Mode turned off.")
    }
}
