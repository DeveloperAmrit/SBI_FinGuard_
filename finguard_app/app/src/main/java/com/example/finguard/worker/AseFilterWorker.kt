package com.example.finguard.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.UrlEntity
import com.example.finguard.engine.AseFilter
import com.example.finguard.util.PipelineLogger
import com.example.finguard.util.PipelineScheduler
import java.net.URI
import java.util.UUID

class AseFilterWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        PipelineLogger.info(applicationContext, PipelineLogger.L2, "Worker started — scanning PENDING messages")
        val db     = AppDatabase.getDatabase(applicationContext)
        val dao    = db.communicationDao()
        val urlDao = db.urlDao()

        return try {
            var totalProcessed = 0
            var suspiciousCount = 0

            while (true) {
                val batch = dao.getPendingBatch()
                if (batch.isEmpty()) break

                for (message in batch) {
                    val fullText = buildString {
                        append(message.content)
                        if (!message.contentUplink.isNullOrBlank())   append(" ${message.contentUplink}")
                        if (!message.contentDownlink.isNullOrBlank()) append(" ${message.contentDownlink}")
                    }

                    // Log message preview before analysis
                    val msgPreview = message.content.take(80).replace("\n", " ") +
                                     if (message.content.length > 80) "…" else ""
                    PipelineLogger.debug(applicationContext, PipelineLogger.L2,
                        "📨 Scanning: \"$msgPreview\"",
                        "from=${message.senderId} | type=${message.type} | id=${message.id.take(8)}")

                    val result = AseFilter.analyze(fullText)

                    val pastCount = dao.countSuspiciousRecordsForSender(message.senderId, message.id)
                    val isHistoricallySuspicious = pastCount > 0

                    if (result.isSuspicious) {
                        suspiciousCount++

                        val urlEntities = result.extractedUrls.map { rawUrl ->
                            UrlEntity(
                                id                  = UUID.randomUUID().toString(),
                                messageId           = message.id,
                                url                 = rawUrl,
                                domain              = extractDomain(rawUrl),
                                scanStatus          = "PENDING",
                                centralSuspiciousId = null
                            )
                        }
                        if (urlEntities.isNotEmpty()) urlDao.insertUrls(urlEntities)

                        dao.updateCommunication(
                            message.copy(
                                isSuspicious             = true,
                                isHistoricallySuspicious = isHistoricallySuspicious,
                                processingStatus         = "FILTERED"
                            )
                        )

                        PipelineLogger.warn(applicationContext, PipelineLogger.L2,
                            "⚠ SUSPICIOUS — ${message.type} from ${message.senderId}",
                            "matched_keywords=${result.matchedKeywords.take(5).joinToString(", ")} | urls=${urlEntities.size} | historical=$isHistoricallySuspicious")
                    } else {
                        // Clean message: Mark as COMPLETED and SAFE to stop pipeline early
                        dao.updateCommunication(
                            message.copy(
                                isSuspicious             = false,
                                isHistoricallySuspicious = isHistoricallySuspicious,
                                processingStatus         = "COMPLETED",
                                finalClassification      = "SAFE",
                                finalRiskScore           = 0
                            )
                        )

                        PipelineLogger.debug(applicationContext, PipelineLogger.L2,
                            "✓ CLEAN — ${message.type} from ${message.senderId}",
                            "no scam keywords matched | urls=0")
                    }

                    if (isHistoricallySuspicious) {
                        PipelineLogger.warn(applicationContext, PipelineLogger.L2,
                            "🔴 HISTORICALLY SUSPICIOUS sender — ${message.senderId}",
                            "pastSuspiciousCount=$pastCount")
                    }

                    totalProcessed++
                }
            }

            if (suspiciousCount > 0) {
                PipelineLogger.info(applicationContext, PipelineLogger.L2,
                    "Done — processed $totalProcessed messages ($suspiciousCount suspicious) → chaining to Layer 3")
                PipelineScheduler.enqueueLayer3(applicationContext)
            } else {
                PipelineLogger.info(applicationContext, PipelineLogger.L2,
                    "Done — processed $totalProcessed messages (0 suspicious) → pipeline ended")
            }

            Result.success()
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, PipelineLogger.L2,
                "Crash — retrying with backoff", e.message)
            Result.retry()
        }
    }

    private fun extractDomain(urlStr: String): String {
        return try {
            var u = urlStr
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
            URI(u).host ?: "unknown"
        } catch (e: Exception) { "unknown" }
    }
}
