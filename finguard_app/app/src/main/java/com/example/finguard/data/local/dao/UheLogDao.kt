package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.UheLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for the UHE (User Health Engine) log stream (`uhe_logs` table).
 * Mirrors [PipelineLogDao] but is isolated from the ASE pipeline logs.
 */
@Dao
interface UheLogDao {

    @Insert
    suspend fun insert(log: UheLogEntity)

    /** Live stream of all UHE logs, newest first — observed by the UI. */
    @Query("SELECT * FROM uhe_logs ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<UheLogEntity>>

    /** Live stream filtered to a specific stage. */
    @Query("SELECT * FROM uhe_logs WHERE stage = :stage ORDER BY timestamp DESC")
    fun observeByStage(stage: String): Flow<List<UheLogEntity>>

    /** Most recent entry (for dashboard summary). */
    @Query("SELECT * FROM uhe_logs ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatest(): UheLogEntity?

    /** Total entry count. */
    @Query("SELECT COUNT(*) FROM uhe_logs")
    suspend fun count(): Int

    /** Delete all entries (the "Clear Logs" button). */
    @Query("DELETE FROM uhe_logs")
    suspend fun clearAll()

    /** Prune old entries, keeping the newest 500. */
    @Query("DELETE FROM uhe_logs WHERE id NOT IN (SELECT id FROM uhe_logs ORDER BY timestamp DESC LIMIT 500)")
    suspend fun pruneOldEntries()
}
