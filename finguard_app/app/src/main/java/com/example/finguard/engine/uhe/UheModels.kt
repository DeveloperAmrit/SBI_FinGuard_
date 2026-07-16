package com.example.finguard.engine.uhe

/**
 * UHE — User Health Engine · data contracts
 * =========================================
 *
 * The UHE is a **privacy-first, fully on-device** pipeline that converts a
 * single piece of user-associated text into a structured *vulnerability
 * context*. It does NOT detect fraud, warn the user, or block anything — it
 * only estimates how emotionally/situationally vulnerable the user currently
 * is, so other engines (POE / ASE) can raise their protection sensitivity.
 *
 * Pipeline (see [UheEngine]):
 * ```
 *   text
 *    │  Layer 1  input collection        (caller supplies the text)
 *    │  Layer 2  filtering / normalise   (TextNormalizer-lite)
 *    ▼
 *   Layer 3  situation understanding  ── entity + intent/emotion (all regex/keyword)
 *    │        → Layer3Result
 *    ▼
 *   Layer 4  policy engine            ── rule-based vulnerability scoring
 *    │        → VulnerabilityContext
 *    ▼
 *   VulnerabilityContext  (the ONLY thing that leaves the engine — no raw text)
 * ```
 *
 * Privacy note: every type below carries **structured signals only**. The raw
 * message never appears in [VulnerabilityContext]; it is used transiently
 * inside Layer 3 and then discarded.
 */

// ── Label spaces (must stay aligned with labels.json / the TFLite heads) ──

/** Broad life-situation category (rule-extracted in Layer 3). */
enum class UheEntity(val key: String) {
    EMPLOYMENT("employment"),
    FINANCE("finance"),
    RELATIONSHIP("relationship"),
    PERSONAL_LOSS("personal_loss"),
    HEALTH("health"),
    GENERAL_DISTRESS("general_distress");

    companion object {
        fun fromKey(k: String): UheEntity =
            entries.firstOrNull { it.key == k } ?: GENERAL_DISTRESS
    }
}

/** What specifically happened inside the entity's category. */
enum class UheIntent(val key: String) {
    NORMAL("normal"),
    JOB_LOSS("job_loss"),
    FINANCIAL_PRESSURE("financial_pressure"),
    RELATIONSHIP_PROBLEM("relationship_problem"),
    PERSONAL_LOSS("personal_loss"),
    HEALTH_PROBLEM("health_problem"),
    GENERAL_DISTRESS("general_distress");

    companion object {
        /** Canonical label order. */
        val ORDERED = listOf(
            NORMAL, JOB_LOSS, FINANCIAL_PRESSURE, RELATIONSHIP_PROBLEM,
            PERSONAL_LOSS, HEALTH_PROBLEM, GENERAL_DISTRESS
        )
        fun fromKey(k: String): UheIntent =
            entries.firstOrNull { it.key == k } ?: GENERAL_DISTRESS
    }
}

/** User's emotional state. */
enum class UheEmotion(val key: String) {
    NEUTRAL("neutral"),
    STRESS("stress"),
    SADNESS("sadness"),
    FEAR("fear"),
    ANXIETY("anxiety"),
    HOPELESS("hopeless"),
    POSITIVE("positive");

    companion object {
        /** Canonical label order. */
        val ORDERED = listOf(
            NEUTRAL, STRESS, SADNESS, FEAR, ANXIETY, HOPELESS, POSITIVE
        )
        fun fromKey(k: String): UheEmotion =
            entries.firstOrNull { it.key == k } ?: NEUTRAL
    }
}

/** Intensity of the situation, inferred from wording in Layer 3. */
enum class Severity(val key: String, val multiplier: Float) {
    LOW("low", 0.6f),
    MEDIUM("medium", 1.0f),
    HIGH("high", 1.4f)
}

/** Final banded vulnerability level (Layer 4 output). */
enum class VulnerabilityLevel {
    LOW,      // 0–30   normal / positive
    MEDIUM,   // 31–60  some stress; combine with other risk signals
    HIGH;     // 61+    heightened protection sensitivity warranted

    companion object {
        fun fromScore(score: Int): VulnerabilityLevel = when {
            score >= 60 -> HIGH
            score >= 30 -> MEDIUM
            else        -> LOW
        }
    }
}

/** A single (intent, confidence) hypothesis produced by Layer 3. */
data class IntentHypothesis(val intent: UheIntent, val confidence: Float)

/**
 * Layer 3 structured output — "what situation is the user facing?".
 *
 * @param primaryEntity     dominant life-area
 * @param secondaryEntities other detected life-areas (max 2)
 * @param intents           ranked intent hypotheses (max 2)
 * @param emotion           dominant emotion
 * @param severity          inferred intensity
 * @param confidence        fused confidence (entity·0.5 + intent·0.3 + emotion·0.2)
 * @param resolvedBy        provenance trace, e.g. "ml", "rules+negation+entity_boost"
 */
data class Layer3Result(
    val primaryEntity: UheEntity,
    val secondaryEntities: List<UheEntity>,
    val intents: List<IntentHypothesis>,
    val emotion: UheEmotion,
    val emotionConfidence: Float,
    val severity: Severity,
    val confidence: Float,
    val resolvedBy: String
) {
    val primaryIntent: UheIntent get() = intents.firstOrNull()?.intent ?: UheIntent.GENERAL_DISTRESS
}

/** Per-intent breakdown of the vulnerability score (Layer 4 audit trail). */
data class ScoreContribution(
    val intent: UheIntent,
    val contribution: Float,
    val confidence: Float
)

/**
 * Layer 4 output — the **only** value that leaves the UHE.
 * Mirrors the pipeline's Final Layer 4 Output Contract.
 *
 * @param distressScore  normalised 0–100 vulnerability score
 *                         (100 ≠ "100% vulnerable"; = "max protection sensitivity")
 * @param level            banded level
 * @param detectedFactors  the intents that drove the score
 * @param emotion          dominant emotion (structured signal, not raw text)
 * @param confidence       overall confidence
 * @param breakdown        per-intent score contributions (for explainability)
 * @param computedAtEpochMs when this context was computed
 */
data class VulnerabilityContext(
    val distressScore: Int,
    val level: VulnerabilityLevel,
    val detectedFactors: List<UheIntent>,
    val emotion: UheEmotion,
    val severity: Severity,
    val confidence: Float,
    val breakdown: List<ScoreContribution>,
    val computedAtEpochMs: Long
) {
    companion object {
        /** Neutral context used when text is empty or a fatal error occurs. */
        fun safeDefault(): VulnerabilityContext = VulnerabilityContext(
            distressScore = 0,
            level = VulnerabilityLevel.LOW,
            detectedFactors = emptyList(),
            emotion = UheEmotion.NEUTRAL,
            severity = Severity.LOW,
            confidence = 0f,
            breakdown = emptyList(),
            computedAtEpochMs = System.currentTimeMillis()
        )
    }
}
