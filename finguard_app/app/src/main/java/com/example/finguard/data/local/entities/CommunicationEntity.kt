package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "captured_communications")
data class CommunicationEntity(
    @PrimaryKey
    val id: String,                 // UUID
    val type: String,               // 'CALL', 'SMS', 'SOCIAL_MEDIA', 'EMAIL'
    val platform: String?,          // 'TELECOM', 'WHATSAPP', 'INSTAGRAM', etc.
    val senderId: String,           // Phone number, Email address, or Profile ID
    val senderName: String?,        // Name from notification / caller ID
    val content: String,            // General content for SMS/Email/Social
    val contentUplink: String?,     // Caller voice (user speaking)
    val contentDownlink: String?,   // Remote voice (scammer speaking)
    val timestamp: Long,            // Epoch time of capture
    
    // Processing Pipeline Flags
    val processingStatus: String,   // 'PENDING', 'FILTERED', 'IDENTIFIED', 'URL_SCANNED', 'NLP_ANALYZED', 'COMPLETED', 'HALTED'
    val isSuspicious: Boolean,      // Flagged by Step 2 Filter
    val isHistoricallySuspicious: Boolean = false, // Flagged if sender has previous suspicious records
    val isContact: Boolean,         // Flagged by Step 3 Contact Checker
    val isFraud: Boolean,           // Set immediately if known fraud, stops pipeline
    
    // Final Results
    val finalClassification: String?, // 'SAFE', 'SUSPICIOUS', 'FRAUD'
    val finalRiskScore: Int,        // 0-100 calculated at the end of the pipeline
    
    // Remote DB Hooks
    val centralSuspiciousId: String?, // Hook to UUID in remote suspicious db if matched
    val createdAt: Long             // DB row creation time
)
