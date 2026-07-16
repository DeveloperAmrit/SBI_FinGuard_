package com.example.finguard.util

import android.content.Context
import android.util.Log
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.UheLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Structured logger for the UHE (User Health Engine) pipeline.
 *
 * Mirrors [PipelineLogger] but writes to the **separate** `uhe_logs` table so
 * the UHE monitor never mixes with the ASE pipeline stream.
 *
 * Writes every event to:
 *   1. Android logcat (tag `UHE/<stage>`)
 *   2. Room `uhe_logs` table (persisted, observed by `UheLogsActivity`)
 *
 * ## Privacy contract
 * UHE is privacy-first: **raw user text must never be passed to this logger.**
 * Only structured signals (entity/intent/emotion labels, confidences, scores,
 * severity) belong in [msg]/[meta]. Callers may include a coarse character
 * count, but never the message content itself.
 *
 * All DB writes are fire-and-forget on [Dispatchers.IO]; a DB failure never
 * crashes the engine.
 */
object UheLogger {

    // ── Stage constants (also used as UI filter keys) ────────────────────────
    const val CAPTURE      = "CAPTURE"        // Layer 1 — text received
    const val L3_ENTITY    = "L3_ENTITY"      // Layer 3 — rule-based entity extraction
    const val L3_SITUATION = "L3_SITUATION"   // Layer 3 — intent/emotion (ML/rules) + fusion
    const val L4_POLICY    = "L4_POLICY"      // Layer 4 — vulnerability scoring
    const val SYSTEM       = "SYSTEM"

    // ── Level constants ──────────────────────────────────────────────────────
    const val DEBUG = "DEBUG"
    const val INFO  = "INFO"
    const val WARN  = "WARN"
    const val ERROR = "ERROR"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun debug(ctx: Context, stage: String, msg: String, meta: String? = null) = log(ctx, stage, DEBUG, msg, meta)
    fun info(ctx: Context, stage: String, msg: String, meta: String? = null)  = log(ctx, stage, INFO, msg, meta)
    fun warn(ctx: Context, stage: String, msg: String, meta: String? = null)  = log(ctx, stage, WARN, msg, meta)
    fun error(ctx: Context, stage: String, msg: String, meta: String? = null) = log(ctx, stage, ERROR, msg, meta)

    /** Log at an explicit [level] (used when the level is computed at runtime). */
    fun log(ctx: Context, stage: String, level: String, msg: String, meta: String? = null) {
        val tag = "UHE/$stage"
        val full = if (meta != null) "$msg | $meta" else msg
        when (level) {
            DEBUG -> Log.d(tag, full)
            WARN  -> Log.w(tag, full)
            ERROR -> Log.e(tag, full)
            else  -> Log.i(tag, full)
        }
        scope.launch {
            try {
                val dao = AppDatabase.getDatabase(ctx).uheLogDao()
                dao.insert(UheLogEntity(stage = stage, level = level, message = msg, metadata = meta))
                val count = dao.count()
                if (count % 50 == 0) dao.pruneOldEntries()
            } catch (_: Exception) {
                // logging must never crash the engine
            }
        }
    }
}
