package com.example.finguard.engine.ai

import com.example.finguard.engine.policy.ClaimedIdentity
import com.example.finguard.engine.policy.DetectedIntent
import com.example.finguard.engine.policy.ScamIntent

/**
 * Result produced by the ASE Part 2 — AI Risk Scorer.
 *
 * @param score       Normalized fraud probability: 0.0 (definitely safe) → 1.0 (definite fraud).
 * @param riskLevel   Bucketed interpretation of [score].
 * @param modelUsed   Which model/path produced this result:
 *                    "gemini-nano"         — Gemini Nano via Android AICore
 *                    "mobilebert-int8"     — quantized MobileBERT via TFLite
 *                    "heuristic-fallback"  — pure heuristic (model unavailable/error)
 * @param confidence  Confidence of the model in [score]: 0.0–1.0.
 * @param reasoning   A human-readable explanation (suitable for debug logs / UI tooltips).
 * @param signals     The structured input signals that were passed to the model.
 */
data class AiRiskResult(
    val score: Float,
    val riskLevel: AiRiskLevel,
    val modelUsed: String,
    val confidence: Float,
    val reasoning: String,
    val signals: AiInputSignals
) {
    companion object {
        /**
         * Convenience factory — builds an [AiRiskResult] from a raw score.
         * Applies the standard FinguardASE thresholds:
         *   score ≥ 0.70 → HIGH
         *   score ≥ 0.40 → MEDIUM
         *   score <  0.40 → LOW
         */
        fun fromScore(
            score: Float,
            modelUsed: String,
            confidence: Float,
            reasoning: String,
            signals: AiInputSignals
        ): AiRiskResult = AiRiskResult(
            score      = score.coerceIn(0f, 1f),
            riskLevel  = AiRiskLevel.fromScore(score),
            modelUsed  = modelUsed,
            confidence = confidence.coerceIn(0f, 1f),
            reasoning  = reasoning,
            signals    = signals
        )
    }
}

/**
 * Three-tier risk classification derived from [AiRiskResult.score].
 */
enum class AiRiskLevel {
    /** score < 0.40 — message is likely safe, no action needed. */
    LOW,
    /** 0.40 ≤ score < 0.70 — suspicious, soft warning shown. */
    MEDIUM,
    /** score ≥ 0.70 — high fraud probability, strong alert shown. */
    HIGH;

    companion object {
        fun fromScore(score: Float): AiRiskLevel = when {
            score >= 0.70f -> HIGH
            score >= 0.40f -> MEDIUM
            else           -> LOW
        }
    }
}

/**
 * The structured input signals fed to the AI model.
 *
 * These are the same signals already computed by the deterministic pipeline,
 * re-packaged as a typed struct so each analyzer can consume them uniformly.
 *
 * @param normalizedText  Output of [TextNormalizer.normalize]
 * @param claimedIdentity Entity the message claims to be (null if none detected)
 * @param detectedIntents All scam intents found by [IntentExtractor]
 * @param senderIsContact Whether the sender is in the user's contacts
 * @param containsUrl     Whether a URL was found in the message
 * @param urlIsTrusted    Whether the URL passed Safe Browsing checks
 * @param platform        Communication channel: "SMS", "WHATSAPP", "UNKNOWN"
 */
data class AiInputSignals(
    val normalizedText: String,
    val claimedIdentity: ClaimedIdentity?,
    val detectedIntents: List<DetectedIntent>,
    val senderIsContact: Boolean,
    val containsUrl: Boolean,
    val urlIsTrusted: Boolean,
    val platform: String
) {
    /** Convenience: list of intent names for prompt/log building. */
    val intentNames: List<String>
        get() = detectedIntents.map { it.intent.name }

    /** High-risk intents — these carry extra weight in heuristic scoring. */
    val hasHighRiskIntent: Boolean
        get() = detectedIntents.any { it.intent in HIGH_RISK_INTENTS }

    /** Confidence boost factor from context signals (0.0 = none, 1.0 = maximum). */
    val contextConfidenceBoost: Float
        get() {
            var boost = 0f
            if (!senderIsContact) boost += 0.15f
            if (containsUrl && !urlIsTrusted) boost += 0.20f
            if (hasHighRiskIntent) boost += 0.10f
            return boost.coerceAtMost(0.40f)
        }

    companion object {
        /** Intents that unambiguously indicate high-risk attempts. */
        private val HIGH_RISK_INTENTS = setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.LOTTERY_CLAIM,
            ScamIntent.INVESTMENT_FRAUD
        )
    }
}
