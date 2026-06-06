package com.example.finguard.engine.poe

import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.SenderProfileEntity

// ═══════════════════════════════════════════════════════════════════════════
//  PATTERN TYPES — The 20 fraud schemes POE can detect
// ═══════════════════════════════════════════════════════════════════════════

/**
 * Enumeration of all complex fraud patterns that POE detects.
 *
 * Each maps 1:1 to a [FraudPattern] implementation in the `patterns/` package
 * and is stored as a string in [PatternEntity.patternType].
 */
enum class PatternType(val displayName: String, val severity: PatternSeverity) {
    DIGITAL_ARREST("Digital Arrest Scam", PatternSeverity.CRITICAL),
    FAKE_KYC("Fake Re-KYC Threat", PatternSeverity.HIGH),
    ELECTRICITY_DISCONNECT("Electricity Disconnection Scam", PatternSeverity.HIGH),
    DEEPFAKE_FAMILY("Deepfake Family Emergency", PatternSeverity.CRITICAL),
    CUSTOMS_PARCEL("Customs Parcel Extortion", PatternSeverity.HIGH),
    SCREEN_SHARING("Screen-Sharing App Scam", PatternSeverity.CRITICAL),
    QR_CODE_SCAM("QR Code Receive-Money Scam", PatternSeverity.HIGH),
    FAKE_CUSTOMER_CARE("Fake Customer Care Number", PatternSeverity.HIGH),
    UPI_REFUND_PULL("UPI Refund Pull Request Scam", PatternSeverity.MEDIUM),
    SIM_SWAP("SIM Swap Authorization", PatternSeverity.CRITICAL),
    PUBLIC_WIFI_BANKING("Public WiFi Banking Risk", PatternSeverity.MEDIUM),
    TASK_SCAM("Task-Based Work-From-Home Scam", PatternSeverity.HIGH),
    FAKE_REWARD_POINTS("Fake Reward Points Phishing", PatternSeverity.MEDIUM),
    CRYPTO_PONZI("Crypto / Ponzi Investment Scam", PatternSeverity.HIGH),
    MARKETPLACE_OVERPAYMENT("Marketplace Overpayment Scam", PatternSeverity.MEDIUM),
    LOTTERY_KBC("Lottery / KBC Scam", PatternSeverity.MEDIUM),
    VISHING("Voice Phishing (Vishing)", PatternSeverity.HIGH),
    FAKE_LOAN_APP("Fake Loan App Extortion", PatternSeverity.HIGH),
    ROMANCE_BAITING("Matrimonial / Romance Baiting", PatternSeverity.HIGH),
    ATM_STRANGER("ATM Stranger Card Swap", PatternSeverity.MEDIUM)
}

/**
 * Severity tiers for detected patterns.
 *
 * CRITICAL → full-screen warning notification
 * HIGH     → high-priority notification with sound
 * MEDIUM   → standard notification
 * LOW      → silent log entry (reserved for future patterns)
 */
enum class PatternSeverity {
    LOW, MEDIUM, HIGH, CRITICAL
}

// ═══════════════════════════════════════════════════════════════════════════
//  PATTERN CONTEXT — Input data for pattern evaluation
// ═══════════════════════════════════════════════════════════════════════════

/**
 * All data available to a [FraudPattern] during evaluation.
 *
 * Built by [CorrelationGraphBuilder] from Room DB queries and passed
 * to each pattern's [evaluate] method. This is a read-only snapshot
 * of the current state of the user's communication history.
 */
data class PatternContext(
    /** All sender profiles with suspicious or fraud history. */
    val senderProfiles: List<SenderProfileEntity>,

    /** Messages flagged suspicious by ASE (isSuspicious = true). */
    val suspiciousMessages: List<CommunicationEntity>,

    /** Messages confirmed fraud by ASE (isFraud = true). */
    val fraudMessages: List<CommunicationEntity>,

    /** Messages from senders with prior suspicious history. */
    val historicallySuspicious: List<CommunicationEntity>,

    /** All recent messages within the widest lookback window (for correlation). */
    val recentMessages: List<CommunicationEntity>,

    /** Current device state (network, active call, etc.). */
    val deviceState: DeviceState,

    /** Current epoch millis — for time window calculations. */
    val evaluationTimeMs: Long = System.currentTimeMillis()
) {
    /**
     * Convenience: get all messages from a specific sender within a time window.
     */
    fun messagesFromSender(senderId: String, sinceMs: Long): List<CommunicationEntity> =
        recentMessages.filter { it.senderId == senderId && it.timestamp >= sinceMs }

    /**
     * Convenience: get all messages of a specific type within a time window.
     */
    fun messagesOfType(type: String, sinceMs: Long): List<CommunicationEntity> =
        recentMessages.filter { it.type == type && it.timestamp >= sinceMs }

    /**
     * Convenience: get all suspicious + fraud messages within a time window.
     */
    fun flaggedMessagesSince(sinceMs: Long): List<CommunicationEntity> =
        (suspiciousMessages + fraudMessages)
            .filter { it.timestamp >= sinceMs }
            .distinctBy { it.id }
            .sortedBy { it.timestamp }
}

/**
 * Snapshot of the device's current state, relevant for contextual patterns
 * like Public WiFi Banking or SIM Swap detection.
 */
data class DeviceState(
    /** True if connected to an unencrypted / open WiFi network. */
    val isOnPublicWifi: Boolean = false,

    /** True if the user is currently on an active phone call. */
    val isOnActiveCall: Boolean = false,

    /** The phone number of the active call, null if no call. */
    val activeCallNumber: String? = null,

    /** Network type: "WIFI", "MOBILE", "NONE". */
    val networkType: String = "UNKNOWN",

    /** Last known GPS latitude, null if location unavailable. */
    val lastKnownLatitude: Double? = null,

    /** Last known GPS longitude, null if location unavailable. */
    val lastKnownLongitude: Double? = null
)

// ═══════════════════════════════════════════════════════════════════════════
//  PATTERN MATCH — Output of a pattern evaluation
// ═══════════════════════════════════════════════════════════════════════════

/**
 * Result of a successful pattern match by a [FraudPattern].
 *
 * If a pattern does not match, the [FraudPattern.evaluate] method returns null
 * rather than a PatternMatch with low confidence.
 */
data class PatternMatch(
    /** Which pattern was detected. */
    val patternType: PatternType,

    /** On-device confidence: 0.0 → 1.0. */
    val confidence: Float,

    /** IDs of the [CommunicationEntity] records that form this pattern. */
    val involvedMessageIds: List<String>,

    /** IDs of the senders involved. */
    val involvedSenderIds: List<String>,

    /** Platforms involved (e.g. ["SMS", "CALL"]). */
    val involvedPlatforms: List<String>,

    /** Epoch millis — earliest message in the pattern. */
    val timeWindowStartMs: Long,

    /** Epoch millis — latest message in the pattern. */
    val timeWindowEndMs: Long,

    /** Human-readable explanation for the user/dashboard. */
    val evidenceSummary: String
)

// ═══════════════════════════════════════════════════════════════════════════
//  FRAUD PATTERN INTERFACE — Contract for all 20 pattern implementations
// ═══════════════════════════════════════════════════════════════════════════

/**
 * Contract for a fraud pattern detector.
 *
 * Each of the 20 fraud patterns implements this interface.
 * Implementations are pure functions (no side effects) — they read
 * from [PatternContext] and return a [PatternMatch] or null.
 *
 * ## Design Principles
 *  1. **Deterministic**: No ML models, no randomness. Same input → same output.
 *  2. **Side-effect-free**: Patterns read data but never write to DB.
 *  3. **Fast**: Must complete in <50ms (runs on UI thread budget phones).
 *  4. **Self-contained**: Each pattern checks its own preconditions.
 */
interface FraudPattern {
    /** Unique pattern type identifier. */
    val patternType: PatternType

    /** How far back to look for correlated messages (in milliseconds). */
    val lookbackWindowMs: Long

    /** Required communication types (e.g. ["SMS", "CALL"]). */
    val requiredSources: Set<String>

    /**
     * Evaluate the pattern against the current [PatternContext].
     *
     * @param context All available data for pattern matching.
     * @return A [PatternMatch] if the pattern is detected, null otherwise.
     */
    fun evaluate(context: PatternContext): PatternMatch?
}
