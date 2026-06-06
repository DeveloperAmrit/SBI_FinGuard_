package com.example.finguard.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Aggregated behavioral profile for a sender, used by the POE as a graph node.
 *
 * Each unique sender ID (phone number, email, or social profile handle) gets
 * one row in this table. The POE's [CorrelationGraphBuilder] maintains these
 * profiles by scanning [CommunicationEntity] records.
 *
 * ## Why a separate table?
 * Querying `captured_communications` with GROUP BY on every POE run is expensive.
 * This denormalized profile table allows O(1) lookups for sender behavior,
 * which the pattern matchers need for every evaluation.
 *
 * ## Escalation Velocity
 * Measures how quickly a sender ramps up pressure over time.
 * Computed as: (suspicious message count) / (time span in hours between first and last message).
 * High velocity (>2.0) indicates a scammer who sends multiple aggressive messages quickly.
 */
@Entity(tableName = "sender_profiles")
data class SenderProfileEntity(
    @PrimaryKey
    val senderId: String,                     // Phone number / email / profile handle

    /** JSON set of platforms this sender has used.
     *  e.g. ["SMS", "WHATSAPP", "CALL"] */
    val platforms: String,

    /** Epoch millis — first message ever seen from this sender. */
    val firstSeenMs: Long,

    /** Epoch millis — most recent message from this sender. */
    val lastSeenMs: Long,

    /** Total count of messages from this sender (all classifications). */
    val totalMessages: Int,

    /** Count of messages classified as suspicious (isSuspicious=true). */
    val suspiciousCount: Int,

    /** Count of messages classified as fraud (isFraud=true). */
    val fraudCount: Int,

    /** The entity this sender most frequently claims to be.
     *  e.g. "SBI", "CBI", "CUSTOMS" — null if no entity claims detected. */
    val dominantEntityClaim: String? = null,

    /** JSON array of the most frequent ScamIntent values detected.
     *  e.g. ["SHARE_OTP", "SEND_MONEY"] */
    val dominantIntents: String? = null,

    /** Rate of suspicious message escalation: suspicious_count / time_span_hours.
     *  0.0 if only one message or no suspicious messages. */
    val escalationVelocity: Float = 0f,

    /** Whether this sender is in the user's contacts. */
    val isContact: Boolean = false,

    val updatedAt: Long = System.currentTimeMillis()
)
