package com.example.finguard.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.finguard.data.local.entity.SenderReputation

@Dao
interface SenderReputationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReputation(reputation: SenderReputation)

    @Query("SELECT * FROM sender_reputation WHERE senderNumber = :number LIMIT 1")
    suspend fun getReputationByNumber(number: String): SenderReputation?
}

