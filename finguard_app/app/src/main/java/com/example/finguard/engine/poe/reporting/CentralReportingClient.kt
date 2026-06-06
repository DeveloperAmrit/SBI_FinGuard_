package com.example.finguard.engine.poe.reporting

import com.example.finguard.data.local.entities.PatternEntity

/**
 * Placeholder interface for reporting confirmed fraud patterns to the Central Server.
 *
 * When a pattern reaches CONFIRMED status (either via high on-device confidence
 * or cloud verdict), it becomes eligible for anonymous reporting to the central
 * fraud intelligence server. This data helps protect other users by updating
 * the shared sender reputation database.
 *
 * ## What gets reported (anonymized)
 * - Pattern type (e.g., DIGITAL_ARREST, FAKE_KYC)
 * - Hashed sender IDs (SHA-256, one-way)
 * - Platforms involved (SMS, CALL, etc.)
 * - Time window (relative, not absolute timestamps)
 * - Confidence score
 * - Cloud verdict (if escalated)
 *
 * ## What is NEVER reported
 * - Raw message content
 * - User's phone number or identity
 * - Exact timestamps
 * - GPS location
 * - Contact information
 *
 * ## Implementation Status
 * This is a placeholder interface. The actual Central Server API does not
 * exist yet. When the server is built, implement [CentralReportingClient]
 * with the real REST/gRPC client.
 */
interface CentralReportingClient {

    /**
     * Report a confirmed fraud pattern to the Central Server.
     *
     * @param pattern The confirmed [PatternEntity] with status = "CONFIRMED"
     * @return True if the report was accepted by the server, false otherwise
     */
    suspend fun reportConfirmedPattern(pattern: PatternEntity): Boolean

    /**
     * Batch-report multiple confirmed patterns.
     *
     * @param patterns List of confirmed [PatternEntity] records
     * @return Number of patterns successfully reported
     */
    suspend fun reportConfirmedPatterns(patterns: List<PatternEntity>): Int

    /**
     * Check if the Central Server is reachable.
     *
     * @return True if the server is available
     */
    suspend fun isServerAvailable(): Boolean
}

/**
 * No-op implementation of [CentralReportingClient] for use until
 * the Central Server is built.
 *
 * All methods return safe defaults — no network calls are made.
 */
object NoOpCentralReportingClient : CentralReportingClient {

    override suspend fun reportConfirmedPattern(pattern: PatternEntity): Boolean {
        // No-op: Central Server not implemented yet
        return false
    }

    override suspend fun reportConfirmedPatterns(patterns: List<PatternEntity>): Int {
        // No-op: Central Server not implemented yet
        return 0
    }

    override suspend fun isServerAvailable(): Boolean {
        // No-op: Central Server not implemented yet
        return false
    }
}
