package com.example.finguard.engine.poe

import android.util.Log
import com.example.finguard.data.local.dao.CommunicationDao
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.SenderProfileEntity
import org.json.JSONArray

/**
 * Builds the [PatternContext] that all 20 fraud patterns consume.
 *
 * ## What it does
 *  1. Queries Room for suspicious, fraud, and historically suspicious messages
 *  2. Queries all recent messages within the widest lookback window
 *  3. Builds/updates [SenderProfileEntity] aggregations
 *  4. Packages everything into a [PatternContext]
 *
 * ## Performance
 * All queries are indexed (by processingStatus, isSuspicious, isFraud, timestamp).
 * Typical dataset: <200 messages in the lookback window, <50 sender profiles.
 * Total build time: <50ms on a mid-range device.
 */
object CorrelationGraphBuilder {

    private const val TAG = "CorrelationGraphBuilder"

    /**
     * Build a [PatternContext] snapshot from current DB state.
     *
     * @param commDao  DAO for captured_communications
     * @param patternDao DAO for sender profiles
     * @param deviceState Current device state (WiFi, active call, etc.)
     * @return A fully-populated [PatternContext] ready for pattern evaluation
     */
    suspend fun build(
        commDao: CommunicationDao,
        patternDao: PatternDao,
        deviceState: DeviceState = DeviceState()
    ): PatternContext {
        val now = System.currentTimeMillis()

        // ── Step 1: Fetch categorized message sets ──────────────────────
        val suspiciousMessages = commDao.getSuspiciousMessages()
        val fraudMessages = commDao.getFraudMessages()
        val historicallySuspicious = commDao.getHistoricallySuspiciousMessages()

        // ── Step 2: Fetch all recent messages for correlation ────────────
        // We need ALL messages (including safe ones) to detect absence of
        // expected signals (e.g., marketplace overpayment: no credit SMS).
        val recentMessages = commDao.getRecentMessages(
            sinceMs = now - TemporalWindow.MAX_LOOKBACK_MS
        )

        // ── Step 3: Build / update sender profiles ──────────────────────
        val allFlaggedMessages = (suspiciousMessages + fraudMessages + historicallySuspicious)
            .distinctBy { it.id }

        val senderProfiles = buildSenderProfiles(allFlaggedMessages, recentMessages, patternDao)

        Log.d(TAG, "Graph built: ${recentMessages.size} recent msgs, " +
                "${suspiciousMessages.size} suspicious, ${fraudMessages.size} fraud, " +
                "${senderProfiles.size} sender profiles")

        return PatternContext(
            senderProfiles = senderProfiles,
            suspiciousMessages = suspiciousMessages,
            fraudMessages = fraudMessages,
            historicallySuspicious = historicallySuspicious,
            recentMessages = recentMessages,
            deviceState = deviceState,
            evaluationTimeMs = now
        )
    }

    /**
     * Build sender profiles from message data and persist them.
     *
     * Groups messages by senderId, computes behavioral metrics,
     * and upserts into the sender_profiles table.
     */
    private suspend fun buildSenderProfiles(
        flaggedMessages: List<CommunicationEntity>,
        allRecentMessages: List<CommunicationEntity>,
        patternDao: PatternDao
    ): List<SenderProfileEntity> {
        // Get unique sender IDs from flagged messages
        val senderIds = flaggedMessages.map { it.senderId }.distinct()

        val profiles = senderIds.map { senderId ->
            val senderMessages = allRecentMessages.filter { it.senderId == senderId }
            val suspiciousCount = senderMessages.count { it.isSuspicious }
            val fraudCount = senderMessages.count { it.isFraud }

            // Compute platforms as JSON array
            val platforms = senderMessages.map { it.platform ?: it.type }
                .distinct()
                .sorted()

            val platformsJson = JSONArray(platforms).toString()

            // Compute escalation velocity
            val velocity = computeEscalationVelocity(senderMessages)

            // Compute dominant entity claim (most frequent)
            val dominantEntity = senderMessages
                .mapNotNull { it.finalClassification }
                .filter { it != "SAFE" }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key

            SenderProfileEntity(
                senderId = senderId,
                platforms = platformsJson,
                firstSeenMs = senderMessages.minOfOrNull { it.timestamp } ?: 0L,
                lastSeenMs = senderMessages.maxOfOrNull { it.timestamp } ?: 0L,
                totalMessages = senderMessages.size,
                suspiciousCount = suspiciousCount,
                fraudCount = fraudCount,
                dominantEntityClaim = dominantEntity,
                dominantIntents = null,   // Populated by pattern matchers if needed
                escalationVelocity = velocity,
                isContact = senderMessages.any { it.isContact },
                updatedAt = System.currentTimeMillis()
            )
        }

        // Persist profiles
        if (profiles.isNotEmpty()) {
            patternDao.upsertSenderProfiles(profiles)
        }

        return profiles
    }

    /**
     * Compute escalation velocity: suspicious_messages / time_span_hours.
     *
     * A high velocity (>2.0) means the sender is sending many suspicious
     * messages in a short time — typical of active scam campaigns.
     */
    private fun computeEscalationVelocity(messages: List<CommunicationEntity>): Float {
        val suspiciousMessages = messages.filter { it.isSuspicious || it.isFraud }
        if (suspiciousMessages.size < 2) return 0f

        val timeSpanMs = (suspiciousMessages.maxOf { it.timestamp } -
                suspiciousMessages.minOf { it.timestamp }).coerceAtLeast(1L)
        val timeSpanHours = timeSpanMs.toFloat() / (60 * 60 * 1000)

        return if (timeSpanHours > 0f) {
            suspiciousMessages.size.toFloat() / timeSpanHours
        } else {
            suspiciousMessages.size.toFloat()  // All in the same millisecond = max velocity
        }
    }
}
