package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "extracted_urls",
    foreignKeys = [
        ForeignKey(
            entity = CommunicationEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["messageId"])]
)
data class UrlEntity(
    @PrimaryKey
    val id: String,                 // UUID
    val messageId: String,          // Foreign Key to captured_communications(id)
    val url: String,
    val domain: String,
    val scanStatus: String,         // 'PENDING', 'WHITELISTED', 'SCANNED_SAFE', 'MALICIOUS'
    val centralSuspiciousId: String?, // Hook to UUID in remote suspicious_urls table
    val isFilterSafe: Boolean? = null, // Set after Google Safe Browsing API check
    val isUrlSafe: Boolean? = null     // Set after Virtual Browser scan
)
