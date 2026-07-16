package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single structured log entry from the UHE (User Health Engine) pipeline.
 *
 * Stored in the [uhe_logs] table (kept **separate** from the ASE `pipeline_logs`
 * table) and observed by `UheLogsActivity` to give a live, human-readable view
 * of the on-device vulnerability assessment.
 *
 * ## Privacy
 * UHE never persists raw user text. Only structured signals — entity/intent/
 * emotion labels, confidences, scores, severity — are ever written here. The
 * message/metadata fields are populated by [com.example.finguard.util.UheLogger],
 * which is responsible for keeping raw content out.
 */
@Entity(tableName = "uhe_logs")
data class UheLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    /** Epoch millis when the event occurred. */
    val timestamp: Long = System.currentTimeMillis(),

    /**
     * The UHE pipeline stage that emitted this log.
     * One of: CAPTURE | L3_ENTITY | L3_SITUATION | L4_POLICY | SYSTEM
     */
    val stage: String,

    /**
     * Severity level: DEBUG | INFO | WARN | ERROR — controls the dot color.
     * For Layer-4 results this is derived from the vulnerability level
     * (LOW→INFO, MEDIUM→WARN, HIGH→ERROR) purely for visual emphasis.
     */
    val level: String,

    /** Human-readable log message (structured signals only, no raw text). */
    val message: String,

    /** Optional structured metadata (labels, confidences, scores). */
    val metadata: String? = null
)
