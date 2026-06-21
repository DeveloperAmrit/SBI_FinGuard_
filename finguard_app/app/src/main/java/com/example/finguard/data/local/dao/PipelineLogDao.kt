package com.example.finguard.data.local.dao

import androidx.room.*
import com.example.finguard.data.local.entities.PipelineLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PipelineLogDao {

    @Insert
    suspend fun insert(log: PipelineLogEntity)

    /** Live stream of all logs, newest first — observed by the UI. */
    @Query("SELECT * FROM pipeline_logs ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<PipelineLogEntity>>

    /** Live stream filtered to a specific layer. */
    @Query("SELECT * FROM pipeline_logs WHERE layer = :layer ORDER BY timestamp DESC")
    fun observeByLayer(layer: String): Flow<List<PipelineLogEntity>>

    /** Get the single most recent log entry (for dashboard "last scan" display). */
    @Query("SELECT * FROM pipeline_logs ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatestLog(): PipelineLogEntity?

    /** Most recent N log entries (for compact summary widgets). */
    @Query("SELECT * FROM pipeline_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 100): List<PipelineLogEntity>

    /** Total log entry count. */
    @Query("SELECT COUNT(*) FROM pipeline_logs")
    suspend fun count(): Int

    /** Delete all log entries (used by the "Clear Logs" button in the UI). */
    @Query("DELETE FROM pipeline_logs")
    suspend fun clearAll()

    /** Prune old entries to keep the table lean (keep newest 500). */
    @Query("DELETE FROM pipeline_logs WHERE id NOT IN (SELECT id FROM pipeline_logs ORDER BY timestamp DESC LIMIT 500)")
    suspend fun pruneOldEntries()
}
