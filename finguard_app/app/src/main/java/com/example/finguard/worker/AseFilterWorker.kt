package com.example.finguard.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.UrlEntity
import com.example.finguard.engine.AseFilter
import java.net.URI
import java.util.UUID

class AseFilterWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        Log.d("AseFilterWorker", "Worker started. Looking for PENDING messages.")
        val db = AppDatabase.getDatabase(applicationContext)
        val dao = db.communicationDao()

        try {
            val pendingMessages = dao.getPendingBatch()
            if (pendingMessages.isEmpty()) {
                Log.d("AseFilterWorker", "No PENDING messages found.")
                return Result.success()
            }

            for (message in pendingMessages) {
                // Collect full content string (standard content + uplink + downlink)
                val fullTextToAnalyze = buildString {
                    append(message.content)
                    if (!message.contentUplink.isNullOrBlank()) append(" ${message.contentUplink}")
                    if (!message.contentDownlink.isNullOrBlank()) append(" ${message.contentDownlink}")
                }

                // Run Deterministic Filter
                val analysisResult = AseFilter.analyze(fullTextToAnalyze)

                // Check if sender is already known to be suspicious from past messages
                val pastSuspiciousCount = dao.countSuspiciousRecordsForSender(message.senderId, message.id)
                val isHistoricallySuspicious = pastSuspiciousCount > 0

                val finalSuspiciousFlag = analysisResult.isSuspicious

                // Map URLs to DB Entities
                val urlEntities = analysisResult.extractedUrls.map { rawUrl ->
                    UrlEntity(
                        id = UUID.randomUUID().toString(),
                        messageId = message.id,
                        url = rawUrl,
                        domain = extractDomain(rawUrl),
                        scanStatus = "PENDING",
                        centralSuspiciousId = null
                    )
                }

                // Insert URLs if any exist
                if (urlEntities.isNotEmpty()) {
                    dao.insertUrls(urlEntities)
                }

                // Update Communication Status
                val updatedMessage = message.copy(
                    isSuspicious = finalSuspiciousFlag,
                    isHistoricallySuspicious = isHistoricallySuspicious,
                    processingStatus = "FILTERED"
                )
                
                dao.updateCommunication(updatedMessage)
                Log.d(
                    "AseFilterWorker", 
                    "Message ${message.id} -> FILTERED. Suspicious: $finalSuspiciousFlag (Historically: $isHistoricallySuspicious), URLs: ${urlEntities.size}"
                )
            }

            return Result.success()
        } catch (e: Exception) {
            Log.e("AseFilterWorker", "Error processing messages", e)
            return Result.retry()
        }
    }

    private fun extractDomain(urlStr: String): String {
        return try {
            var formattedUrl = urlStr
            if (!formattedUrl.startsWith("http://") && !formattedUrl.startsWith("https://")) {
                formattedUrl = "http://$formattedUrl"
            }
            val uri = URI(formattedUrl)
            uri.host ?: "unknown"
        } catch (e: Exception) {
            "unknown"
        }
    }
}
