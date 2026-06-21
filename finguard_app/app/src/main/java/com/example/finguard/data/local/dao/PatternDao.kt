package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.data.local.entities.SenderProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for the POE (Pattern Observation Engine) data layer.
 *
 * Handles two tables:
 *  1. [detected_patterns] — fraud patterns detected by POE
 *  2. [sender_profiles]   — aggregated sender behavior profiles (graph nodes)
 */
@Dao
interface PatternDao {

    // ══════════════════════════════════════════════════════════════════════
    //  DETECTED PATTERNS
    // ══════════════════════════════════════════════════════════════════════

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPattern(pattern: PatternEntity)

    @Update
    suspend fun updatePattern(pattern: PatternEntity)

    /** Live feed: all active patterns for dashboard observation. */
    @Query("SELECT * FROM detected_patterns WHERE status IN ('ACTIVE', 'ESCALATED') ORDER BY updatedAt DESC")
    fun observeActivePatterns(): Flow<List<PatternEntity>>

    /** Live feed: all patterns (any status) for full dashboard view. */
    @Query("SELECT * FROM detected_patterns ORDER BY updatedAt DESC")
    fun observeAllPatterns(): Flow<List<PatternEntity>>

    /** One-shot: patterns awaiting cloud escalation. */
    @Query("SELECT * FROM detected_patterns WHERE status = 'ACTIVE' AND cloudAnalysisRequested = 0 AND confidence >= 0.60 AND confidence < 0.95 ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPatternsNeedingCloudAnalysis(limit: Int = 10): List<PatternEntity>

    /** One-shot: patterns confirmed locally (>= 0.95) */
    @Query("SELECT * FROM detected_patterns WHERE status = 'ACTIVE' AND confidence >= 0.95 ORDER BY createdAt ASC")
    suspend fun getHighConfidenceActivePatterns(): List<PatternEntity>

    /** One-shot: patterns that were escalated and are awaiting cloud response. */
    @Query("SELECT * FROM detected_patterns WHERE status = 'ESCALATED' ORDER BY updatedAt ASC")
    suspend fun getEscalatedPatterns(): List<PatternEntity>

    /** One-shot: confirmed fraud patterns not yet reported to Central Server. */
    @Query("SELECT * FROM detected_patterns WHERE status = 'CONFIRMED' AND reportedToCentral = 0 ORDER BY createdAt ASC")
    suspend fun getUnreportedConfirmedPatterns(): List<PatternEntity>

    /** Check if a pattern of a given type already exists for a set of message IDs.
     *  Prevents duplicate pattern detection for the same evidence. */
    @Query("SELECT * FROM detected_patterns WHERE patternType = :patternType AND involvedMessageIds = :messageIds AND status != 'DISMISSED' LIMIT 1")
    suspend fun findExistingPattern(patternType: String, messageIds: String): PatternEntity?

    /** Get a single pattern by ID. */
    @Query("SELECT * FROM detected_patterns WHERE id = :id")
    suspend fun getPatternById(id: String): PatternEntity?

    /** Count of active + escalated patterns (for badge display). */
    @Query("SELECT COUNT(*) FROM detected_patterns WHERE status IN ('ACTIVE', 'ESCALATED', 'CONFIRMED')")
    fun observeActivePatternCount(): Flow<Int>

    /** Delete old dismissed patterns to keep the DB lean. */
    @Query("DELETE FROM detected_patterns WHERE status = 'DISMISSED' AND updatedAt < :beforeMs")
    suspend fun pruneOldDismissedPatterns(beforeMs: Long)

    // ══════════════════════════════════════════════════════════════════════
    //  SENDER PROFILES
    // ══════════════════════════════════════════════════════════════════════

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSenderProfile(profile: SenderProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSenderProfiles(profiles: List<SenderProfileEntity>)

    /** Get profile for a specific sender. */
    @Query("SELECT * FROM sender_profiles WHERE senderId = :senderId")
    suspend fun getSenderProfile(senderId: String): SenderProfileEntity?

    /** Get all profiles with suspicious or fraud history. */
    @Query("SELECT * FROM sender_profiles WHERE suspiciousCount > 0 OR fraudCount > 0 ORDER BY lastSeenMs DESC")
    suspend fun getSuspiciousSenderProfiles(): List<SenderProfileEntity>

    /** Get profiles with high escalation velocity (aggressive senders). */
    @Query("SELECT * FROM sender_profiles WHERE escalationVelocity > :minVelocity ORDER BY escalationVelocity DESC")
    suspend fun getHighVelocitySenders(minVelocity: Float = 1.5f): List<SenderProfileEntity>

    /** Get senders active within a time window. */
    @Query("SELECT * FROM sender_profiles WHERE lastSeenMs >= :sinceMs ORDER BY lastSeenMs DESC")
    suspend fun getSendersActiveSince(sinceMs: Long): List<SenderProfileEntity>

    /** Get all senders who have used multiple platforms (cross-platform actors). */
    @Query("SELECT * FROM sender_profiles WHERE platforms LIKE '%,%' ORDER BY lastSeenMs DESC")
    suspend fun getCrossPlatformSenders(): List<SenderProfileEntity>

    /** Delete stale sender profiles (no activity for N days). */
    @Query("DELETE FROM sender_profiles WHERE lastSeenMs < :beforeMs AND suspiciousCount = 0 AND fraudCount = 0")
    suspend fun pruneInactiveSenderProfiles(beforeMs: Long)
}
