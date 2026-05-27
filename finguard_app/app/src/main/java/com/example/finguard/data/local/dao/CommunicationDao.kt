package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CommunicationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommunication(communication: CommunicationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUrls(urls: List<UrlEntity>)

    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'PENDING' ORDER BY timestamp ASC")
    fun getPendingCommunications(): Flow<List<CommunicationEntity>>

    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'PENDING' LIMIT 10")
    suspend fun getPendingBatch(): List<CommunicationEntity>

    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'FILTERED' LIMIT 10")
    suspend fun getFilteredBatch(): List<CommunicationEntity>

    @Update
    suspend fun updateCommunication(communication: CommunicationEntity)

    @Query("SELECT * FROM captured_communications WHERE id = :id")
    suspend fun getCommunicationById(id: String): CommunicationEntity?
}
