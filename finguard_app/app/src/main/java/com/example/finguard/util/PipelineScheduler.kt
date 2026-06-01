package com.example.finguard.util

import android.content.Context
import android.util.Log
import androidx.work.*
import com.example.finguard.worker.*
import java.util.concurrent.TimeUnit

/**
 * Central scheduler for the ASE pipeline WorkManager chain.
 *
 * ## Design rules
 *
 * 1. **One instance per layer** — `ExistingWorkPolicy.KEEP` means only one
 *    worker per layer runs at a time. Concurrent SMS + Call both insert into
 *    DB first; the single running worker picks up ALL pending rows in a loop.
 *
 * 2. **Exponential back-off on retry** — every worker uses `BackoffPolicy.EXPONENTIAL`
 *    starting at 30 s, capped by WorkManager at ~5 min. This means a transient
 *    crash (OOM, DB lock) auto-recovers without user intervention.
 *
 * 3. **Single source of truth** — all unique work names and backoff values
 *    live here. Workers call `PipelineScheduler.enqueueLayerN(context)`.
 */
object PipelineScheduler {

    // ── Unique work names (one per layer) ────────────────────────────────
    const val WORK_L2_FILTER    = "ase_layer2_filter"
    const val WORK_L3_IDENTITY  = "ase_layer3_identity"
    const val WORK_L4_URL       = "ase_layer4_url_scanner"
    const val WORK_L5L6_POLICY  = "ase_layer5_6_policy"

    private const val BACKOFF_DELAY_SECONDS = 30L
    private const val TAG = "PipelineScheduler"

    // ── Layer 2: ASE Filter ───────────────────────────────────────────────

    /**
     * Enqueues the ASE Filter worker (Layer 2).
     *
     * Called by every data-capture path (SMS, Call, Notification).
     * Safe to call concurrently — KEEP policy ensures only one runs at a time.
     * Incoming data is already in the DB so no messages are lost.
     */
    fun enqueueLayer2(context: Context) {
        val request = OneTimeWorkRequestBuilder<AseFilterWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_L2_FILTER, ExistingWorkPolicy.KEEP, request)

        Log.d(TAG, "Layer 2 (AseFilterWorker) enqueued — policy=KEEP")
    }

    // ── Layer 3: Identity Identifier ─────────────────────────────────────

    /**
     * Enqueues the Identity worker (Layer 3). Called by AseFilterWorker on success.
     * No network constraint: contact lookup is local; Central API is best-effort with offline skip.
     */
    fun enqueueLayer3(context: Context) {
        val request = OneTimeWorkRequestBuilder<IdentityWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_L3_IDENTITY, ExistingWorkPolicy.KEEP, request)

        Log.d(TAG, "Layer 3 (IdentityWorker) enqueued — policy=KEEP")
    }

    // ── Layer 4: URL Scanner ──────────────────────────────────────────────

    /**
     * Enqueues the URL Scanner worker (Layer 4). Called by IdentityWorker on success.
     * No hard network constraint: runs offline (skips Safe Browsing API if offline).
     */
    fun enqueueLayer4(context: Context) {
        val request = OneTimeWorkRequestBuilder<UrlScannerWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_L4_URL, ExistingWorkPolicy.KEEP, request)

        Log.d(TAG, "Layer 4 (UrlScannerWorker) enqueued — policy=KEEP")
    }

    // ── Layers 5+6: Policy Engine + AI ───────────────────────────────────

    /**
     * Enqueues the Policy Engine worker (Layers 5+6). Called by UrlScannerWorker on success.
     * Fully offline — both DeterministicPolicyEngine and AI models are on-device.
     */
    fun enqueueLayer5And6(context: Context) {
        val request = OneTimeWorkRequestBuilder<PolicyEngineWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_L5L6_POLICY, ExistingWorkPolicy.KEEP, request)

        Log.d(TAG, "Layers 5+6 (PolicyEngineWorker) enqueued — policy=KEEP")
    }
}
