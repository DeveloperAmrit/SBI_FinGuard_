package com.example.finguard.engine.ai

import android.content.Context
import android.util.Log
import com.example.finguard.engine.policy.ClaimedIdentity
import com.example.finguard.engine.policy.DetectedIntent
import com.example.finguard.engine.policy.ExtractedContext

/**
 * ASE Part 2 — AI Risk Scorer (Public entry point)
 *
 * The single public API for the two-tier on-device AI engine.
 * Called by [DeterministicPolicyEngine.evaluateWithAi] for every message
 * that the deterministic pipeline returns as [PolicyEngineResult.UNKNOWN].
 *
 * ## Routing Logic
 * ```
 * analyze() called
 *      │
 *      ▼
 * GeminiNanoAnalyzer.isAvailable()?
 *   YES ──▶ GeminiNanoAnalyzer.analyze()   (Gemini Nano via AICore)
 *    │              │
 *    │        timeout / error?
 *    │              │ YES
 *    │              ▼
 *   NO  ──▶ MobileBertAnalyzer.analyze()   (MobileBERT INT8 via TFLite)
 *                   │
 *             model missing?
 *                   │ YES
 *                   ▼
 *           pure heuristic fallback        (score from intent/URL signals only)
 * ```
 *
 * ## Privacy
 * All inference is on-device. [AiInputSignals.normalizedText] is the text
 * AFTER [TextNormalizer.normalize] has stripped invisible characters and
 * normalised homoglyphs — the original user message is never touched.
 * No data leaves the device at any point in this chain.
 */
object AiRiskScorer {

    private const val TAG = "AiRiskScorer"

    /**
     * Analyze a message and return an [AiRiskResult].
     *
     * This is a **suspend** function — it must be called from a coroutine.
     * Typical call site is [DeterministicPolicyEngine.evaluateWithAi] which
     * is itself a suspend function invoked from the WorkManager-backed
     * [AseFilterWorker].
     *
     * @param context         Any Android [Context] (for AI model asset access)
     * @param normalizedText  Already-normalized text from Stage 1
     * @param claimedIdentity Entity detected by Stage 2 (may be null)
     * @param detectedIntents All intents from Stage 3 (may be empty)
     * @param extractedContext Context signals from Stage 4
     * @return [AiRiskResult] — never null, always has a valid score + model name
     */
    suspend fun analyze(
        context: Context,
        normalizedText: String,
        claimedIdentity: ClaimedIdentity?,
        detectedIntents: List<DetectedIntent>,
        extractedContext: ExtractedContext
    ): AiRiskResult {

        // Package all pipeline signals into the unified input struct
        val signals = AiInputSignals(
            normalizedText  = normalizedText,
            claimedIdentity = claimedIdentity,
            detectedIntents = detectedIntents,
            senderIsContact = extractedContext.senderIsContact,
            containsUrl     = extractedContext.containsUrl,
            urlIsTrusted    = extractedContext.urlIsTrusted,
            platform        = extractedContext.platform
        )

        val geminiAvailable = GeminiNanoAnalyzer.isAvailable(context)

        Log.i(
            TAG,
            "Routing | entity=${claimedIdentity?.name ?: "none"} | " +
            "intents=${signals.intentNames} | " +
            "gemini=${geminiAvailable} | " +
            "platform=${extractedContext.platform}"
        )

        // Tier 1: Gemini Nano (primary, supported devices)
        // Tier 2: MobileBERT INT8 (fallback, all devices)
        // Both paths share the same AiInputSignals so scoring is consistent
        val result = if (geminiAvailable) {
            GeminiNanoAnalyzer.analyze(context, signals)
        } else {
            MobileBertAnalyzer.analyze(context, signals)
        }

        Log.i(
            TAG,
            "Result | score=${"%.3f".format(result.score)} | " +
            "risk=${result.riskLevel} | " +
            "model=${result.modelUsed} | " +
            "reason='${result.reasoning.take(80)}'"
        )

        return result
    }
}
