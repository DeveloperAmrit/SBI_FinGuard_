package com.example.finguard.data.repository

import android.content.Context
import android.util.Log
import com.example.finguard.data.local.dao.CommunicationDao
import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.engine.uhe.UheEngine
import com.example.finguard.util.PipelineLogger
import com.example.finguard.util.PipelineScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Unified entry point for all data capture into the ASE pipeline.
 *
 * ## Concurrency contract
 * Multiple callers (SmsReceiver, CallMonitorService, NotificationCaptureService)
 * may call [captureAndTrigger] simultaneously from different coroutines.
 * Each call:
 *   1. Inserts its message atomically into `captured_communications` with status=PENDING
 *   2. Enqueues Layer 2 via [PipelineScheduler.enqueueLayer2] with KEEP policy
 *
 * If Layer 2 is already running when a second call arrives, the KEEP policy
 * drops the duplicate enqueue request. The newly inserted message is already
 * in the DB, so when the running Layer 2 worker loops through all PENDING rows,
 * it will process both the original and the new message in the same run.
 *
 * Net result: no messages are lost, no duplicate workers spawn.
 */
class DataCaptureRepository(
    private val dao: CommunicationDao,
    private val appContext: Context
) {

    /**
     * Off-pipeline scope for the UHE (User Health Engine) tap. UHE runs
     * independently of the ASE fraud pipeline and must never block or delay it,
     * so it is dispatched fire-and-forget on a background scope.
     */
    private val uheScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /**
     * Saves a captured communication to the local database and immediately
     * triggers the ASE pipeline (Layer 2 — AseFilterWorker).
     *
     * This is the **only** method all capture paths should call. It is safe
     * to call from multiple coroutines simultaneously.
     *
     * @param type           'CALL', 'SMS', 'SOCIAL_MEDIA', 'EMAIL'
     * @param platform       'TELECOM', 'WHATSAPP', 'INSTAGRAM', 'GMAIL', etc.
     * @param senderId       Phone number, email address, or social profile handle
     * @param senderName     Display name from contacts / notification title (nullable)
     * @param content        The main message text
     * @param contentUplink  Caller's voice transcript (calls only, nullable)
     * @param contentDownlink Remote party's voice transcript (calls only, nullable)
     */
    suspend fun captureAndTrigger(
        type: String,
        platform: String?,
        senderId: String,
        senderName: String?,
        content: String,
        contentUplink: String? = null,
        contentDownlink: String? = null
    ) {
        val entity = CommunicationEntity(
            id                  = UUID.randomUUID().toString(),
            type                = type,
            platform            = platform,
            senderId            = senderId,
            senderName          = senderName,
            content             = content,
            contentUplink       = contentUplink,
            contentDownlink     = contentDownlink,
            timestamp           = System.currentTimeMillis(),
            processingStatus    = "PENDING",
            isSuspicious        = false,
            isHistoricallySuspicious = false,
            isContact           = false,
            isFraud             = false,
            finalClassification = null,
            finalRiskScore      = 0,
            centralSuspiciousId = null,
            createdAt           = System.currentTimeMillis()
        )

        dao.insertCommunication(entity)

        PipelineLogger.info(appContext, PipelineLogger.CAPTURE,
            "📥 Captured ${type} — triggering pipeline",
            "sender=$senderId | platform=${platform ?: "unknown"} | id=${entity.id.take(8)}")

        // Trigger pipeline — KEEP policy prevents duplicate workers
        PipelineScheduler.enqueueLayer2(appContext)

        // ── UHE tap (Layer 1 input) ─────────────────────────────────────────
        // Feed SMS + social-media text into the User Health Engine to update the
        // on-device vulnerability context. Calls (voice) and email are excluded.
        // Runs off the ASE critical path; failures are swallowed so protection
        // is never affected. Only the structured VulnerabilityContext is kept —
        // the raw content is analysed transiently and never persisted by UHE.
        if (type == "SMS" || type == "SOCIAL_MEDIA") {
            uheScope.launch {
                runCatching { UheEngine.getVulnerabilityContext(appContext, content) }
                    .onFailure { Log.w("UHE", "capture-tap analysis failed: ${it.message}") }
            }
        }
    }
}
