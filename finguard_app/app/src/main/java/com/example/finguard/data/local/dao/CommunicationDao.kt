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

    @Query("SELECT * FROM extracted_urls WHERE scanStatus = 'PENDING' LIMIT 10")
    suspend fun getPendingUrlsBatch(): List<UrlEntity>

    @Query("SELECT COUNT(*) FROM captured_communications WHERE senderId = :senderId AND (isSuspicious = 1 OR isFraud = 1) AND id != :excludeId")
    suspend fun countSuspiciousRecordsForSender(senderId: String, excludeId: String): Int

    @Query("SELECT * FROM safe_browsing_cache WHERE url = :url LIMIT 1")
    suspend fun getSafeBrowsingCache(url: String): com.example.finguard.data.local.entities.SafeBrowsingCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSafeBrowsingCache(cache: com.example.finguard.data.local.entities.SafeBrowsingCacheEntity)

    @Update
    suspend fun updateCommunication(communication: CommunicationEntity)

    @Update
    suspend fun updateUrl(url: UrlEntity)

    @Query("SELECT * FROM captured_communications WHERE id = :id")
    suspend fun getCommunicationById(id: String): CommunicationEntity?
}
