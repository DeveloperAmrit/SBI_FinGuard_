package com.example.finguard.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.finguard.data.local.entity.SuspiciousMessage

@Dao
interface MessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuspiciousMessage(message: SuspiciousMessage)

    @Query("SELECT * FROM suspicious_messages ORDER BY timestamp DESC")
    suspend fun getAllSuspiciousMessages(): List<SuspiciousMessage>

    @Query("SELECT COUNT(*) FROM suspicious_messages WHERE senderNumber = :number")
    suspend fun getSuspiciousMessageCountBySender(number: String): Int
}

