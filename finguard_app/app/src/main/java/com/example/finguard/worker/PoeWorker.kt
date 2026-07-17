package com.example.finguard.worker

import android.content.Context
import android.util.Log
import androidx.work.*
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.engine.poe.DeviceStateProvider
import com.example.finguard.engine.poe.PoeOrchestrator
import com.example.finguard.engine.dal.DalController
import com.example.finguard.engine.dal.DalState
import com.example.finguard.engine.poe.cloud.CloudEscalationManager
import com.example.finguard.engine.poe.notification.PoeNotificationManager
import com.example.finguard.engine.poe.reporting.HttpCentralReportingClient
import com.example.finguard.util.PipelineLogger
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker for the Pattern Observation Engine (POE).
 *
 * ## Execution Modes
 *
 * ### Reactive Mode (after ASE L6 completes)
 * Enqueued by [PolicyEngineWorker] after ASE pipeline finishes processing
 * a message. Runs only urgent + medium patterns (Tier 1 + Tier 2) for speed.
 * Typical runtime: <200ms.
 *
 * ### Periodic Mode (every 6 hours)
 * Scheduled as a [PeriodicWorkRequest] during app initialization.
 * Runs ALL 20 patterns including slow-burn ones (romance, task scams).
 * Typical runtime: <500ms.
 *
 * ## Pipeline
 * ```
 * PoeWorker.doWork()
 *   ├─ DeviceStateProvider.capture()     → DeviceState snapshot
 *   ├─ PoeOrchestrator.runReactive()     → detect patterns (on-device)
 *   │       or .runPeriodicFullScan()
 *   ├─ PoeNotificationManager.notify()   → alert user (if new patterns)
 *   └─ CloudEscalationManager.process()  → escalate borderline matches
 * ```
 */
class PoeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "PoeWorker"
        private const val LAYER = "POE"
        private const val KEY_MODE = "poe_mode"
        private const val MODE_REACTIVE = "reactive"
        private const val MODE_PERIODIC = "periodic"
        private const val UNIQUE_PERIODIC_WORK = "poe_periodic_scan"
        private const val UNIQUE_REACTIVE_WORK = "poe_reactive_scan"

        /**
         * Enqueue a one-shot reactive POE scan.
         * Called by [PolicyEngineWorker] after ASE L6 completes.
         */
        fun enqueueReactive(context: Context) {
            val request = OneTimeWorkRequestBuilder<PoeWorker>()
                .setInputData(workDataOf(KEY_MODE to MODE_REACTIVE))
                .addTag("poe_reactive")
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    UNIQUE_REACTIVE_WORK,
                    ExistingWorkPolicy.REPLACE,  // Replace any pending reactive scan
                    request
                )

            Log.d(TAG, "Enqueued reactive POE scan")
        }

        /**
         * Schedule the periodic POE full scan (every 6 hours).
         * Called once during app initialization (e.g., in Application.onCreate).
         */
        fun schedulePeriodicScan(context: Context) {
            val request = PeriodicWorkRequestBuilder<PoeWorker>(
                6, TimeUnit.HOURS,
                30, TimeUnit.MINUTES  // flex interval
            )
                .setInputData(workDataOf(KEY_MODE to MODE_PERIODIC))
                .addTag("poe_periodic")
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)  // Don't drain battery
                        .build()
                )
                .build()

            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC_WORK,
                    ExistingPeriodicWorkPolicy.KEEP,  // Don't replace if already scheduled
                    request
                )

            Log.i(TAG, "Scheduled periodic POE scan (every 6 hours)")
        }
    }

    override suspend fun doWork(): Result {
        val mode = inputData.getString(KEY_MODE) ?: MODE_REACTIVE

        PipelineLogger.info(applicationContext, LAYER,
            "▶ PoeWorker started in $mode mode")

        return try {
            val db = AppDatabase.getDatabase(applicationContext)
            val commDao = db.communicationDao()
            val patternDao = db.patternDao()

            // Capture current device state
            val deviceState = DeviceStateProvider.capture(applicationContext)

            // Run the appropriate POE scan
            val newPatternCount = when (mode) {
                MODE_REACTIVE -> PoeOrchestrator.runReactive(
                    context = applicationContext,
                    commDao = commDao,
                    patternDao = patternDao,
                    deviceState = deviceState
                )
                MODE_PERIODIC -> PoeOrchestrator.runPeriodicFullScan(
                    context = applicationContext,
                    commDao = commDao,
                    patternDao = patternDao,
                    deviceState = deviceState
                )
                else -> 0
            }

            // Notify user of new detections
            if (newPatternCount > 0) {
                PipelineLogger.warn(applicationContext, LAYER,
                    "🔔 $newPatternCount new pattern(s) detected — sending notifications")

                val activePatterns = patternDao.getPatternsNeedingCloudAnalysis()
                PoeNotificationManager.notifyNewPatterns(applicationContext, patternDao)

                // Process cloud escalation for borderline matches
                CloudEscalationManager.processEscalationQueue(applicationContext, patternDao)

                // ── DAL trigger ──────────────────────────────────────────────
                // High-confidence CRITICAL patterns engage the Dynamic App & Service
                // Locker. DIGITAL_ARREST uses the STEALTH "network-down" fake (so a
                // coercing scammer sees a fake outage, not a FinGuard block); other
                // CRITICAL patterns use the visible Protection Mode. Skip if a lock
                // is already active to avoid re-engaging on every reactive scan.
                if (!DalState.isActive(applicationContext)) {
                    val critical = patternDao.getHighConfidenceActivePatterns()
                        .filter { it.severity == "CRITICAL" }
                    val digitalArrest = critical.firstOrNull { it.patternType == "DIGITAL_ARREST" }
                    when {
                        digitalArrest != null -> DalController.triggerStealthNetworkDown(
                            applicationContext, reason = "poe_digital_arrest", source = "POE"
                        )
                        critical.isNotEmpty() -> DalController.engageForSignal(
                            applicationContext,
                            signalType = critical.first().patternType,
                            source = "POE",
                            reason = "poe_${critical.first().patternType.lowercase()}"
                        )
                    }
                }
            }

            // ── Community reporting ──────────────────────────────────────────
            // Push any CONFIRMED-but-unreported patterns to the Central Server as
            // ANONYMISED metadata (SHA-256 sender hashes + relative time window —
            // see HttpCentralReportingClient). Fail-open: a failed report leaves
            // reportedToCentral=false so the next scan retries it.
            try {
                val unreported = patternDao.getUnreportedConfirmedPatterns()
                if (unreported.isNotEmpty()) {
                    val reportingClient = HttpCentralReportingClient(applicationContext)
                    var reported = 0
                    for (p in unreported) {
                        if (reportingClient.reportConfirmedPattern(p)) {
                            patternDao.updatePattern(
                                p.copy(reportedToCentral = true, updatedAt = System.currentTimeMillis())
                            )
                            reported++
                        }
                    }
                    if (reported > 0) {
                        PipelineLogger.info(applicationContext, LAYER,
                            "📡 Reported $reported confirmed pattern(s) to Central Server")
                    }
                }
            } catch (e: Exception) {
                PipelineLogger.error(applicationContext, LAYER,
                    "Community pattern reporting failed", e.message)
            }

            PipelineLogger.info(applicationContext, LAYER,
                "✅ PoeWorker $mode complete — $newPatternCount new pattern(s)")

            Result.success()
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, LAYER,
                "❌ PoeWorker $mode failed: ${e.message}")
            Log.e(TAG, "PoeWorker failed", e)
            Result.retry()
        }
    }
}
