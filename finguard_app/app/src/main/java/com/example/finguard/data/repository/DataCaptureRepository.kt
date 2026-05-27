package com.example.finguard.data.repository

import com.example.finguard.data.local.dao.CommunicationDao
import com.example.finguard.data.local.entities.CommunicationEntity
import java.util.UUID
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.finguard.worker.AseFilterWorker

class DataCaptureRepository(private val dao: CommunicationDao) {

    suspend fun captureMessage(
        type: String, // 'CALL', 'SMS', 'SOCIAL_MEDIA', 'EMAIL'
        platform: String?,
        senderId: String,
        senderName: String?,
        content: String,
        contentUplink: String? = null,
        contentDownlink: String? = null
    ) {
        val newEntity = CommunicationEntity(
            id = UUID.randomUUID().toString(),
            type = type,
            platform = platform,
            senderId = senderId,
            senderName = senderName,
            content = content,
            contentUplink = contentUplink,
            contentDownlink = contentDownlink,
            timestamp = System.currentTimeMillis(),
            processingStatus = "PENDING",
            isSuspicious = false,
            isContact = false,
            isFraud = false,
            finalClassification = null,
            finalRiskScore = 0,
            centralSuspiciousId = null,
            createdAt = System.currentTimeMillis()
        )
        dao.insertCommunication(newEntity)
    }

    // Call this if you want to immediately trigger the filter after capture
    fun triggerFilterPipeline(context: android.content.Context) {
        val workRequest = OneTimeWorkRequestBuilder<AseFilterWorker>().build()
        WorkManager.getInstance(context).enqueue(workRequest)
    }
}
