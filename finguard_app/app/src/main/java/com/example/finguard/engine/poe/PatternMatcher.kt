package com.example.finguard.engine.poe

import android.util.Log
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.entities.PatternEntity
import org.json.JSONArray
import java.util.UUID

/**
 * Runs all registered fraud patterns against the current [PatternContext]
 * and returns newly detected patterns.
 *
 * ## Deduplication
 * Before creating a new [PatternEntity], the matcher checks if an equivalent
 * pattern already exists (same [PatternType] + same set of message IDs).
 * This prevents duplicate alerts when POE runs multiple times over the
 * same data (e.g., reactive + periodic runs).
 *
 * ## Performance
 * Each pattern's [FraudPattern.evaluate] is designed to be <50ms.
 * With 20 patterns, a full scan completes in <1 second even on budget devices.
 */
object PatternMatcher {

    private const val TAG = "PatternMatcher"

    /**
     * Run a set of patterns against the context and return new detections.
     *
     * @param patterns The patterns to evaluate (urgent, medium, or all)
     * @param context  The fully-built [PatternContext]
     * @param patternDao  DAO for deduplication checks
     * @return List of newly created [PatternEntity] records (already persisted)
     */
    suspend fun matchPatterns(
        patterns: List<FraudPattern>,
        context: PatternContext,
        patternDao: PatternDao
    ): List<PatternEntity> {
        val newDetections = mutableListOf<PatternEntity>()

        for (pattern in patterns) {
            try {
                val match = pattern.evaluate(context)
                if (match != null) {
                    val entity = convertToEntity(match)

                    // Deduplication: skip if same pattern + same messages already exist
                    val existing = patternDao.findExistingPattern(
                        patternType = entity.patternType,
                        messageIds = entity.involvedMessageIds
                    )

                    if (existing != null) {
                        // Update confidence if it increased
                        if (match.confidence > existing.confidence) {
                            val updated = existing.copy(
                                confidence = match.confidence,
                                severity = deriveSeverity(match),
                                evidenceSummary = match.evidenceSummary,
                                updatedAt = System.currentTimeMillis()
                            )
                            patternDao.updatePattern(updated)
                            Log.d(TAG, "Updated existing pattern ${existing.id.take(8)}: " +
                                    "${existing.confidence} → ${match.confidence}")
                        }
                    } else {
                        patternDao.insertPattern(entity)
                        newDetections.add(entity)
                        Log.i(TAG, "🔍 NEW PATTERN: ${match.patternType.displayName} " +
                                "| confidence=${match.confidence} " +
                                "| senders=${match.involvedSenderIds.size} " +
                                "| msgs=${match.involvedMessageIds.size}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Pattern ${pattern.patternType} threw exception: ${e.message}")
                // Don't let one broken pattern crash the whole scan
            }
        }

        return newDetections
    }

    /**
     * Convert a [PatternMatch] to a persistable [PatternEntity].
     */
    private fun convertToEntity(match: PatternMatch): PatternEntity {
        return PatternEntity(
            id = UUID.randomUUID().toString(),
            patternType = match.patternType.name,
            confidence = match.confidence,
            severity = deriveSeverity(match),
            involvedSenderIds = JSONArray(match.involvedSenderIds).toString(),
            involvedPlatforms = JSONArray(match.involvedPlatforms).toString(),
            involvedMessageIds = JSONArray(match.involvedMessageIds).toString(),
            timeWindowStartMs = match.timeWindowStartMs,
            timeWindowEndMs = match.timeWindowEndMs,
            evidenceSummary = match.evidenceSummary,
            status = if (match.confidence < 0.60f) "DISMISSED" else "ACTIVE",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * Determine the display severity based on confidence + inherent pattern severity.
     *
     * - CRITICAL pattern with confidence ≥ 0.7 → "CRITICAL"
     * - HIGH pattern with confidence ≥ 0.6     → "HIGH"
     * - Any pattern with confidence < 0.4      → "MEDIUM" (tentative)
     * - Everything else uses the pattern's inherent severity
     */
    private fun deriveSeverity(match: PatternMatch): String {
        val inherent = match.patternType.severity
        return when {
            match.confidence >= 0.95f && inherent == PatternSeverity.CRITICAL -> "CRITICAL"
            match.confidence >= 0.95f -> "HIGH"
            match.confidence >= 0.60f -> "MEDIUM"
            else -> "SAFE"
        }
    }
}
