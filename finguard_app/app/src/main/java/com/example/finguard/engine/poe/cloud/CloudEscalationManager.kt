package com.example.finguard.engine.poe.cloud

import android.content.Context
import android.util.Log
import com.example.finguard.BuildConfig
import com.example.finguard.data.local.dao.PatternDao
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.engine.poe.EvidenceBundler
import com.example.finguard.engine.poe.PatternMatch
import com.example.finguard.engine.poe.PatternType
import com.example.finguard.util.PipelineLogger
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages cloud escalation for borderline POE pattern matches.
 *
 * When the on-device confidence for a detected pattern is between 0.60 and 0.95,
 * the match is "borderline" — the on-device heuristics can't confidently
 * determine if it's a real scam or coincidental. In these cases, we
 * escalate to Gemini Flash-Lite for a second opinion.
 *
 * ## Privacy Guarantee
 * - All prompts are built by [EvidenceBundler.buildCloudPrompt], which
 *   strips all PII: no raw text, no phone numbers, no emails.
 * - Only pattern type, anonymized signal labels, temporal gaps, intent
 *   labels, and platform types are sent.
 *
 * ## Execution
 * Called by [PoeWorker] after pattern detection completes.
 * Processes up to 10 pending patterns per run to avoid network overload.
 */
object CloudEscalationManager {

    private const val TAG = "CloudEscalation"
    private const val LAYER = "POE-CLOUD"
    private const val MAX_ESCALATIONS_PER_RUN = 10

    /**
     * Process all pending patterns that need cloud analysis.
     *
     * @param context Android context
     * @param patternDao DAO for pattern updates
     */
    suspend fun processEscalationQueue(context: Context, patternDao: PatternDao) {
        val pending = patternDao.getPatternsNeedingCloudAnalysis(MAX_ESCALATIONS_PER_RUN)

        if (pending.isEmpty()) {
            Log.d(TAG, "No patterns pending cloud escalation")
            return
        }

        PipelineLogger.info(context, LAYER,
            "☁ Processing ${pending.size} pattern(s) for cloud escalation")

        for (pattern in pending) {
            try {
                escalatePattern(context, pattern, patternDao)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to escalate pattern ${pattern.id.take(8)}: ${e.message}")
            }
        }
    }

    /**
     * Escalate a single pattern to Gemini Flash-Lite.
     */
    private suspend fun escalatePattern(
        context: Context,
        pattern: PatternEntity,
        patternDao: PatternDao
    ) {
        // Build the anonymized prompt
        val patternMatch = entityToMatch(pattern)
        val prompt = EvidenceBundler.buildCloudPrompt(patternMatch)

        // Mark as escalated before sending (prevent double-escalation)
        patternDao.updatePattern(
            pattern.copy(
                cloudAnalysisRequested = true,
                status = "ESCALATED",
                updatedAt = System.currentTimeMillis()
            )
        )

        // Call Gemini Flash-Lite
        val response = GeminiCloudClient.analyze(context, prompt)

        if (response != null) {
            val verdict = response.optString("verdict", "UNCERTAIN")
            val reasoning = response.optString("reasoning", "")
            val adjustedConfidence = response.optDouble("adjusted_confidence", pattern.confidence.toDouble()).toFloat()

            val newStatus = when (verdict) {
                "FRAUD" -> "CONFIRMED"
                "SAFE" -> "DISMISSED"
                else -> "ESCALATED"  // UNCERTAIN — keep for future re-evaluation
            }

            patternDao.updatePattern(
                pattern.copy(
                    status = newStatus,
                    confidence = adjustedConfidence.coerceIn(0f, 1f),
                    cloudAnalysisResult = response.toString(),
                    updatedAt = System.currentTimeMillis()
                )
            )

            PipelineLogger.info(context, LAYER,
                "☁ Pattern ${pattern.id.take(8)} (${pattern.patternType}): " +
                "verdict=$verdict, confidence=${pattern.confidence}→$adjustedConfidence")
        } else {
            // Cloud call failed — revert to ACTIVE for retry
            patternDao.updatePattern(
                pattern.copy(
                    cloudAnalysisRequested = false,
                    status = "ACTIVE",
                    updatedAt = System.currentTimeMillis()
                )
            )
            Log.w(TAG, "Cloud analysis failed for ${pattern.id.take(8)}, will retry")
            PipelineLogger.error(context, LAYER, "☁ Cloud analysis failed for ${pattern.id.take(8)} (API 429 Quota/Rate Limit), will retry later.")
        }
    }

    /**
     * Convert a [PatternEntity] back to a [PatternMatch] for prompt building.
     */
    private fun entityToMatch(entity: PatternEntity): PatternMatch {
        val senderIds = try {
            val arr = JSONArray(entity.involvedSenderIds)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) { emptyList() }

        val platforms = try {
            val arr = JSONArray(entity.involvedPlatforms)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) { emptyList() }

        val messageIds = try {
            val arr = JSONArray(entity.involvedMessageIds)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) { emptyList() }

        return PatternMatch(
            patternType = PatternType.valueOf(entity.patternType),
            confidence = entity.confidence,
            involvedMessageIds = messageIds,
            involvedSenderIds = senderIds,
            involvedPlatforms = platforms,
            timeWindowStartMs = entity.timeWindowStartMs,
            timeWindowEndMs = entity.timeWindowEndMs,
            evidenceSummary = entity.evidenceSummary
        )
    }
}
