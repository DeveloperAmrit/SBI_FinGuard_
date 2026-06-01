package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single structured log entry from the ASE pipeline.
 *
 * Stored in the [pipeline_logs] table and observed by [AseLogsActivity]
 * to give a live, human-readable view of what the pipeline is doing.
 */
@Entity(tableName = "pipeline_logs")
data class PipelineLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Epoch millis when the event occurred. */
    val timestamp: Long = System.currentTimeMillis(),

    /**
     * The pipeline stage that emitted this log.
     * One of: CAPTURE | L2_FILTER | L3_IDENTITY | L4_URL | L5L6_POLICY | SYSTEM
     */
    val layer: String,

    /**
     * Severity level: DEBUG | INFO | WARN | ERROR
     * Controls the color in the UI.
     */
    val level: String,

    /** Human-readable log message. */
    val message: String,

    /**
     * Optional structured metadata (e.g., messageId, senderId, URL, score).
     * Displayed as a secondary line in the UI when present.
     */
    val metadata: String? = null
)
