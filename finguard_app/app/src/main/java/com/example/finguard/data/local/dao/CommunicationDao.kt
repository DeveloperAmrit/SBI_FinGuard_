package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.CommunicationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CommunicationDao {

    // ── Write ────────────────────────────────────────────────────────

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommunication(communication: CommunicationEntity)

    @Update
    suspend fun updateCommunication(communication: CommunicationEntity)

    // ── Pipeline batch reads (by processingStatus) ───────────────────

    /** Layer 2 input: messages waiting to be filtered. */
    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'PENDING' ORDER BY timestamp ASC")
    fun getPendingCommunications(): Flow<List<CommunicationEntity>>

    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'PENDING' LIMIT 10")
    suspend fun getPendingBatch(): List<CommunicationEntity>

    /** Layer 3 input: messages that passed Layer 2 filter. */
    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'FILTERED' LIMIT 10")
    suspend fun getFilteredBatch(): List<CommunicationEntity>

    /** Layer 4 input: messages that have been identity-checked. */
    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'IDENTIFIED' AND isSuspicious = 1 LIMIT 10")
    suspend fun getIdentifiedSuspiciousBatch(): List<CommunicationEntity>

    /** Layer 5+6 input: messages whose URLs have been scanned (or had no URL). */
    @Query("SELECT * FROM captured_communications WHERE processingStatus = 'URL_SCANNED' LIMIT 10")
    suspend fun getUrlScannedBatch(): List<CommunicationEntity>

    // ── Single record lookup ─────────────────────────────────────────

    @Query("SELECT * FROM captured_communications WHERE id = :id")
    suspend fun getCommunicationById(id: String): CommunicationEntity?

    // ── Historical sender suspicion check ────────────────────────────

    /**
     * Returns how many past messages from this sender were flagged suspicious
     * or confirmed fraud (excluding the current message being evaluated).
     * Used by Layer 2 (AseFilterWorker) to set isHistoricallySuspicious.
     */
    @Query("SELECT COUNT(*) FROM captured_communications WHERE senderId = :senderId AND (isSuspicious = 1 OR isFraud = 1) AND id != :excludeId")
    suspend fun countSuspiciousRecordsForSender(senderId: String, excludeId: String): Int

    // ── suspicious_db ─────────────────────────────────────────────────
    // Messages flagged isSuspicious=true by Layer 2 (ASE Filter).
    // This is the local "suspicious_db" referenced in the pipeline diagram.

    /** Live feed: all suspicious messages (for UI observation). */
    @Query("SELECT * FROM captured_communications WHERE isSuspicious = 1 ORDER BY timestamp DESC")
    fun observeSuspiciousMessages(): Flow<List<CommunicationEntity>>

    /** One-shot: all suspicious messages (for batch processing or export). */
    @Query("SELECT * FROM captured_communications WHERE isSuspicious = 1 ORDER BY timestamp DESC")
    suspend fun getSuspiciousMessages(): List<CommunicationEntity>

    // ── historically_suspicious_db ────────────────────────────────────
    // Messages where the sender had prior suspicious history (isHistoricallySuspicious=true),
    // set during Layer 2. These are picked up by the POE as per the diagram.

    /** Live feed: messages marked historically suspicious (for UI / POE). */
    @Query("SELECT * FROM captured_communications WHERE isHistoricallySuspicious = 1 ORDER BY timestamp DESC")
    fun observeHistoricallySuspiciousMessages(): Flow<List<CommunicationEntity>>

    /** One-shot: historically suspicious messages. */
    @Query("SELECT * FROM captured_communications WHERE isHistoricallySuspicious = 1 ORDER BY timestamp DESC")
    suspend fun getHistoricallySuspiciousMessages(): List<CommunicationEntity>

    // ── fraud_db ──────────────────────────────────────────────────────
    // Final confirmed fraud entities — isFraud=true and/or finalClassification='FRAUD'.
    // Populated by Layer 3 (known sender match), Layer 4 (malicious URL),
    // or Layer 5/6 (policy/AI decision).

    /** Live feed: all confirmed fraud messages (for UI dashboard). */
    @Query("SELECT * FROM captured_communications WHERE isFraud = 1 OR finalClassification = 'FRAUD' ORDER BY timestamp DESC")
    fun observeFraudMessages(): Flow<List<CommunicationEntity>>

    /** One-shot: confirmed fraud messages (for batch processing or reporting). */
    @Query("SELECT * FROM captured_communications WHERE isFraud = 1 OR finalClassification = 'FRAUD' ORDER BY timestamp DESC")
    suspend fun getFraudMessages(): List<CommunicationEntity>

    /** Most recent N fraud records (for compact dashboard widget). */
    @Query("SELECT * FROM captured_communications WHERE isFraud = 1 OR finalClassification = 'FRAUD' ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentFraudMessages(limit: Int = 50): List<CommunicationEntity>

    // ── POE: Recent messages (full lookback window) ───────────────────────
    // Used by CorrelationGraphBuilder to fetch ALL messages within the
    // widest pattern lookback window for cross-message correlation.

    /** All messages since [sinceMs], regardless of classification. */
    @Query("SELECT * FROM captured_communications WHERE timestamp >= :sinceMs ORDER BY timestamp ASC")
    suspend fun getRecentMessages(sinceMs: Long): List<CommunicationEntity>
}
