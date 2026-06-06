package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A detected fraud pattern identified by the POE (Pattern Observation Engine).
 *
 * Unlike [CommunicationEntity] which represents a single message, a PatternEntity
 * represents a **correlation** of multiple messages/signals across senders, platforms,
 * and time windows that collectively indicate a complex fraud scheme.
 *
 * Lifecycle:
 *   ACTIVE → (cloud escalation) → ESCALATED → CONFIRMED / DISMISSED
 *   ACTIVE → (high on-device confidence) → CONFIRMED
 *   ACTIVE → (user dismisses) → DISMISSED
 *
 * When [status] reaches CONFIRMED, the pattern is eligible for reporting to the
 * Central Server (feedback loop for other users).
 */
@Entity(tableName = "detected_patterns")
data class PatternEntity(
    @PrimaryKey
    val id: String,                           // UUID

    /** Pattern type identifier, matches [PatternType] enum name.
     *  e.g. "DIGITAL_ARREST", "FAKE_KYC", "TASK_SCAM" */
    val patternType: String,

    /** On-device confidence score: 0.0 (tentative) → 1.0 (certain). */
    val confidence: Float,

    /** Bucketed severity: LOW, MEDIUM, HIGH, CRITICAL. */
    val severity: String,

    /** JSON array of sender IDs involved in this pattern.
     *  e.g. ["+919876543210", "customs.officer@gmail.com"] */
    val involvedSenderIds: String,

    /** JSON array of communication platforms.
     *  e.g. ["SMS", "WHATSAPP", "CALL"] */
    val involvedPlatforms: String,

    /** JSON array of [CommunicationEntity.id] values that form this pattern. */
    val involvedMessageIds: String,

    /** Epoch millis — timestamp of the earliest correlated message. */
    val timeWindowStartMs: Long,

    /** Epoch millis — timestamp of the latest correlated message. */
    val timeWindowEndMs: Long,

    /** Human-readable summary of why this pattern was detected.
     *  Suitable for notification text and dashboard display. */
    val evidenceSummary: String,

    /** True if this pattern was escalated to cloud (Gemini Flash-Lite) for confirmation. */
    val cloudAnalysisRequested: Boolean = false,

    /** Cloud verdict JSON, null if not escalated or pending.
     *  Contains: {"verdict": "FRAUD"|"SAFE"|"UNCERTAIN", "reasoning": "..."} */
    val cloudAnalysisResult: String? = null,

    /** Pattern lifecycle status: ACTIVE, ESCALATED, CONFIRMED, DISMISSED. */
    val status: String = "ACTIVE",

    /** True if this confirmed pattern has been reported to the Central Server. */
    val reportedToCentral: Boolean = false,

    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
