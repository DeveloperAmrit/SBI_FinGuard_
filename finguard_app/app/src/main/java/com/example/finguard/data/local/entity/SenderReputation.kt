package com.example.finguard.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sender_reputation")
data class SenderReputation(
    @PrimaryKey val senderNumber: String,
    val isSuspicious: Boolean, // Cached status from central server or local logic
    val lastVerifiedTimestamp: Long
)

