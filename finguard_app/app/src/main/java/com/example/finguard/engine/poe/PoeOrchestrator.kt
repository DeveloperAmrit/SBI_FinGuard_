package com.example.finguard.engine.poe

import android.content.Context
import android.util.Log
import com.example.finguard.data.local.dao.CommunicationDao
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.util.PipelineLogger

/**
 * POE Orchestrator — the main entry point for Pattern Observation Engine.
 *
 * ## Pipeline Flow
 * ```
 * 1. CorrelationGraphBuilder.build()     → PatternContext
 * 2. PatternMatcher.matchPatterns()      → List<PatternEntity> (raw matches)
 * 3. PoeScorer.adjustConfidence()        → Adjusted confidence
 * 4. Route: alert / escalate / queue     → Notification or cloud queue
 * ```
 *
 * ## Execution Modes
 * - **Reactive**: Called after ASE L6 completes. Runs urgent + medium patterns only.
 * - **Periodic**: Called by PeriodicWorkRequest every 6 hours. Runs ALL patterns.
 *
 * ## Thread Safety
 * All methods are suspending functions called from WorkManager's coroutine scope.
 * No shared mutable state — each run builds a fresh [PatternContext].
 */
object PoeOrchestrator {

    private const val TAG = "PoeOrchestrator"

    /**
     * Run the POE pipeline in reactive mode (after ASE completion).
     * Only evaluates urgent + medium patterns for speed.
     *
     * @param context Android context (for logging)
     * @param commDao DAO for captured_communications
     * @param patternDao DAO for detected_patterns + sender_profiles
     * @param deviceState Current device state
     * @return Number of new patterns detected
     */
    suspend fun runReactive(
        context: Context,
        commDao: CommunicationDao,
        patternDao: PatternDao,
        deviceState: DeviceState = DeviceState()
    ): Int {
        PipelineLogger.info(context, LAYER_POE,
            "▶ POE reactive scan started — evaluating urgent + medium patterns")

        return runInternal(
            context = context,
            commDao = commDao,
            patternDao = patternDao,
            patterns = PatternRegistry.reactivePatterns,
            deviceState = deviceState,
            mode = "reactive"
        )
    }

    /**
     * Run the POE pipeline in periodic mode (every 6 hours).
     * Evaluates ALL patterns including slow-burn ones.
     *
     * @param context Android context (for logging)
     * @param commDao DAO for captured_communications
     * @param patternDao DAO for detected_patterns + sender_profiles
     * @param deviceState Current device state
     * @return Number of new patterns detected
     */
    suspend fun runPeriodicFullScan(
        context: Context,
        commDao: CommunicationDao,
        patternDao: PatternDao,
        deviceState: DeviceState = DeviceState()
    ): Int {
        PipelineLogger.info(context, LAYER_POE,
            "▶ POE periodic full scan started — evaluating ALL ${PatternRegistry.allPatterns.size} patterns")

        return runInternal(
            context = context,
            commDao = commDao,
            patternDao = patternDao,
            patterns = PatternRegistry.allPatterns,
            deviceState = deviceState,
            mode = "periodic"
        )
    }

    /**
     * Internal pipeline execution — shared by both reactive and periodic modes.
     */
    private suspend fun runInternal(
        context: Context,
        commDao: CommunicationDao,
        patternDao: PatternDao,
        patterns: List<FraudPattern>,
        deviceState: DeviceState,
        mode: String
    ): Int {
        // ── Step 1: Build the correlation graph ─────────────────────────
        val patternContext = CorrelationGraphBuilder.build(
            commDao = commDao,
            patternDao = patternDao,
            deviceState = deviceState
        )

        // Skip if no flagged data to correlate
        val totalFlagged = patternContext.suspiciousMessages.size +
                patternContext.fraudMessages.size +
                patternContext.historicallySuspicious.size

        if (totalFlagged == 0) {
            PipelineLogger.debug(context, LAYER_POE,
                "⏩ No flagged messages to correlate — skipping POE $mode scan")
            return 0
        }

        PipelineLogger.debug(context, LAYER_POE,
            "📊 Correlation graph: ${patternContext.recentMessages.size} recent, " +
                    "$totalFlagged flagged, ${patternContext.senderProfiles.size} sender profiles")

        // ── Step 2: Match patterns ──────────────────────────────────────
        val rawMatches = PatternMatcher.matchPatterns(
            patterns = patterns,
            context = patternContext,
            patternDao = patternDao
        )

        if (rawMatches.isEmpty()) {
            PipelineLogger.info(context, LAYER_POE,
                "✅ POE $mode scan complete — no new patterns detected " +
                        "(${patterns.size} patterns evaluated)")
            return 0
        }

        // ── Step 3: Log detections ──────────────────────────────────────
        for (pattern in rawMatches) {
            val confidencePercent = (pattern.confidence * 100).toInt()
            PipelineLogger.warn(context, LAYER_POE,
                "🔍 Pattern detected: ${pattern.patternType} " +
                        "| severity=${pattern.severity} | confidence=$confidencePercent%",
                "id=${pattern.id.take(8)} | senders=${pattern.involvedSenderIds} " +
                        "| msgs=${pattern.involvedMessageIds}")
        }

        PipelineLogger.info(context, LAYER_POE,
            "✅ POE $mode scan complete — ${rawMatches.size} NEW pattern(s) detected")

        // ── Step 4: Housekeeping ────────────────────────────────────────
        // Prune dismissed patterns older than 30 days
        val pruneBeforeMs = System.currentTimeMillis() - TemporalWindow.DAYS_30
        patternDao.pruneOldDismissedPatterns(pruneBeforeMs)

        // Prune inactive sender profiles older than 60 days
        val pruneSendersBeforeMs = System.currentTimeMillis() - (60L * 24 * 60 * 60 * 1000)
        patternDao.pruneInactiveSenderProfiles(pruneSendersBeforeMs)

        return rawMatches.size
    }

    // ── Logging layer constant ──────────────────────────────────────────
    private const val LAYER_POE = "POE"
}
