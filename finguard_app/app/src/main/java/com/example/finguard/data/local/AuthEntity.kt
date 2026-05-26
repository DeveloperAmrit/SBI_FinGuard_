package com.example.finguard.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "auth_data")
data class AuthEntity(
    @PrimaryKey
    val userId: String,
    val accessToken: String?,
    val refreshToken: String?,
    val deviceId: String?,
    val sessionExpiry: Long?, // Timestamp for expiry
    val lastSyncTime: Long?   // Timestamp for last sync
)

