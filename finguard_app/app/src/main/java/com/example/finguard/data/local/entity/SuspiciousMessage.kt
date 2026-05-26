package com.example.finguard.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "suspicious_messages")
data class SuspiciousMessage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val senderNumber: String,
    val messageBody: String,
    val matchedKeywords: String, // Comma-separated list of keywords or rule names that flagged it
    val isUrlPresent: Boolean,
    val timestamp: Long
)

