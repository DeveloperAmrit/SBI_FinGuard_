package com.example.finguard.util

import android.content.Context
import android.util.Log
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.PipelineLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Structured logger for the ASE pipeline.
 *
 * Writes every event to:
 *   1. Android logcat (immediate, always available in adb logcat)
 *   2. Room [pipeline_logs] table (persisted, observed by AseLogsActivity)
 *
 * Usage from any worker or service:
 * ```kotlin
 * PipelineLogger.info(context, PipelineLogger.L2, "Processed 3 messages")
 * PipelineLogger.warn(context, PipelineLogger.L3, "Offline — skipping API", "senderId=+919876543210")
 * PipelineLogger.error(context, PipelineLogger.L4, "MALICIOUS URL", "url=bit.ly/xyz")
 * ```
 *
 * All DB writes are fire-and-forget on [Dispatchers.IO] via [SupervisorJob] —
 * a DB failure never crashes the calling worker.
 */
object PipelineLogger {

    // ── Layer constants ──────────────────────────────────────────────────
    const val CAPTURE  = "CAPTURE"
    const val L2       = "L2_FILTER"
    const val L3       = "L3_IDENTITY"
    const val L4       = "L4_URL"
    const val L5       = "L5_POLICY"   // Deterministic policy engine
    const val L6       = "L6_AI"       // On-device AI model (MobileBERT / Gemini Nano)
    /** @deprecated Use [L5] or [L6] individually. Kept for legacy call sites. */
    const val L5L6     = "L5_POLICY"
    const val SYSTEM   = "SYSTEM"

    // ── Level constants ──────────────────────────────────────────────────
    const val DEBUG = "DEBUG"
    const val INFO  = "INFO"
    const val WARN  = "WARN"
    const val ERROR = "ERROR"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // ── Public logging API ───────────────────────────────────────────────

    fun debug(ctx: Context, layer: String, msg: String, meta: String? = null) =
        log(ctx, layer, DEBUG, msg, meta)

    fun info(ctx: Context, layer: String, msg: String, meta: String? = null) =
        log(ctx, layer, INFO, msg, meta)

    fun warn(ctx: Context, layer: String, msg: String, meta: String? = null) =
        log(ctx, layer, WARN, msg, meta)

    fun error(ctx: Context, layer: String, msg: String, meta: String? = null) =
        log(ctx, layer, ERROR, msg, meta)

    // ── Internal ─────────────────────────────────────────────────────────

    private fun log(ctx: Context, layer: String, level: String, msg: String, meta: String?) {
        // 1. Logcat (synchronous — zero overhead)
        val tag = "ASE/$layer"
        val full = if (meta != null) "$msg | $meta" else msg
        when (level) {
            DEBUG -> Log.d(tag, full)
            INFO  -> Log.i(tag, full)
            WARN  -> Log.w(tag, full)
            ERROR -> Log.e(tag, full)
        }

        // 2. Room DB (async, fire-and-forget)
        scope.launch {
            try {
                val dao = AppDatabase.getDatabase(ctx).pipelineLogDao()
                dao.insert(
                    PipelineLogEntity(
                        layer    = layer,
                        level    = level,
                        message  = msg,
                        metadata = meta
                    )
                )
                // Keep table lean after every 50th write (prune old beyond 500)
                val count = dao.count()
                if (count % 50 == 0) dao.pruneOldEntries()
            } catch (_: Exception) {
                // Silently ignore — logging must never crash the pipeline
            }
        }
    }
}
