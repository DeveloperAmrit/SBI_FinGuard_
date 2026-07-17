package com.example.finguard.worker

import android.content.Context
import android.provider.ContactsContract
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.remote.ApiClient
import com.example.finguard.data.remote.VerifySenderRequest
import com.example.finguard.util.ConnectivityHelper
import com.example.finguard.util.PipelineLogger
import com.example.finguard.util.PipelineScheduler

class IdentityWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        PipelineLogger.info(applicationContext, PipelineLogger.L3, "Worker started — resolving identities")
        val db  = AppDatabase.getDatabase(applicationContext)
        val dao = db.communicationDao()

        return try {
            var totalProcessed = 0

            while (true) {
                val batch = dao.getFilteredBatch()
                if (batch.isEmpty()) break

                for (message in batch) {
                    // ── Step 1: Local contact lookup ──────────────────────────
                    val isSavedContact = checkIfContactExists(message.senderId)

                    // When the user is emotionally elevated (UHE), we do NOT auto-trust
                    // even a saved contact — scammers spoof familiar numbers and a
                    // vulnerable user deserves the full scan. "Contact calls are also
                    // scanned" (Attack-2 high-alert behaviour).
                    val elevated = com.example.finguard.engine.uhe.UheContextHolder.isElevated

                    if (isSavedContact && !elevated) {
                        dao.updateCommunication(
                            message.copy(isContact = true, processingStatus = "URL_SCANNED")
                        )
                        PipelineLogger.info(applicationContext, PipelineLogger.L3,
                            "✓ Known contact — pipeline advanced",
                            "sender=${message.senderId} | type=${message.type}")
                        totalProcessed++
                        continue
                    }
                    if (isSavedContact) {
                        PipelineLogger.warn(applicationContext, PipelineLogger.L3,
                            "🔎 Elevated protection — scanning a saved contact anyway (UHE high alert)",
                            "sender=${message.senderId} | type=${message.type}")
                    }

                    // ── Step 2: Central API check (online + suspicious only) ──
                    if (message.isSuspicious && ConnectivityHelper.isOnline(applicationContext)) {
                        PipelineLogger.debug(applicationContext, PipelineLogger.L3,
                            "Checking Central API for known fraud...",
                            "sender=${message.senderId}")
                        try {
                            val response = ApiClient.centralServerApi.verifySender(
                                VerifySenderRequest(
                                    senderId = message.senderId,
                                    platform = message.platform,
                                    type     = message.type
                                )
                            )
                            if (response.isSuccessful && response.body()?.isFraud == true) {
                                val body = response.body()!!
                                dao.updateCommunication(
                                    message.copy(
                                        isContact           = false,
                                        isFraud             = true,
                                        centralSuspiciousId = body.centralSuspiciousId,
                                        finalClassification = "FRAUD",
                                        finalRiskScore      = body.riskScore,
                                        processingStatus    = "HALTED_FRAUD"
                                    )
                                )
                                PipelineLogger.error(applicationContext, PipelineLogger.L3,
                                    "🚨 FRAUD confirmed by Central Server — pipeline halted",
                                    "sender=${message.senderId} | centralId=${body.centralSuspiciousId} | score=${body.riskScore}")
                                com.example.finguard.util.FraudNotifier.notify(
                                    applicationContext, message.type, message.senderId, "FRAUD",
                                    body.reason ?: "Sender is on the community fraud list"
                                )
                                totalProcessed++
                                continue
                            } else {
                                PipelineLogger.debug(applicationContext, PipelineLogger.L3,
                                    "Central API: sender not in fraud DB",
                                    "sender=${message.senderId}")
                            }
                        } catch (e: Exception) {
                            PipelineLogger.warn(applicationContext, PipelineLogger.L3,
                                "Central API unreachable — failing open (continuing pipeline)",
                                "sender=${message.senderId} | error=${e.message}")
                        }
                    } else if (message.isSuspicious) {
                        PipelineLogger.warn(applicationContext, PipelineLogger.L3,
                            "📡 Offline — Central API check skipped",
                            "sender=${message.senderId}")
                    } else {
                        PipelineLogger.debug(applicationContext, PipelineLogger.L3,
                            "Not suspicious — skipping Central API check",
                            "sender=${message.senderId}")
                    }

                    // ── Step 3: Advance pipeline ──────────────────────────────
                    dao.updateCommunication(
                        message.copy(isContact = false, processingStatus = "URL_SCANNED")
                    )
                    PipelineLogger.debug(applicationContext, PipelineLogger.L3,
                        "Identity resolved — advancing to URL Scanner",
                        "sender=${message.senderId}")
                    totalProcessed++
                }
            }

            PipelineLogger.info(applicationContext, PipelineLogger.L3,
                "Done — processed $totalProcessed messages → chaining to Layer 4")
            if (totalProcessed > 0) PipelineScheduler.enqueueLayer4(applicationContext)

            Result.success()
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, PipelineLogger.L3,
                "Crash — retrying with backoff", e.message)
            Result.retry()
        }
    }

    private fun checkIfContactExists(senderId: String): Boolean {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(senderId)
            )
            applicationContext.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup._ID),
                null, null, null
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        } catch (e: SecurityException) {
            PipelineLogger.warn(applicationContext, PipelineLogger.L3,
                "READ_CONTACTS permission missing", e.message)
            false
        } catch (e: Exception) {
            PipelineLogger.warn(applicationContext, PipelineLogger.L3,
                "Error checking contacts", e.message)
            false
        }
    }
}
