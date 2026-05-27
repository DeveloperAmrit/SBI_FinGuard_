package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "safe_browsing_cache")
data class SafeBrowsingCacheEntity(
    @PrimaryKey
    val url: String,
    val isSafe: Boolean,
    val timestamp: Long
)

