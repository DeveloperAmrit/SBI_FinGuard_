package com.example.finguard.engine.uhe

/**
 * UHE Layer 4 — Policy Engine (explainable, rule-based vulnerability scoring).
 *
 * Kotlin port of the reference `policy_engine/policy.py` (tuned v2). Converts
 * the structured Layer 3 situation into a normalised 0–100 vulnerability score
 * and a banded level. It processes **only structured signals** (intents,
 * emotion, severity, confidence) — never raw text — which is a core part of the
 * pipeline's privacy design.
 *
 * ```
 * event_score = base(intent) × severity_mult × confidence_weight   (capped)
 * total       = Σ event_score + emotion_boost·0.5                  (clamped 0..100)
 * level       = HIGH ≥ 60 · MEDIUM ≥ 30 · LOW otherwise
 * ```
 *
 * The engine takes no user-facing action; it only emits a [VulnerabilityContext].
 */
object UhePolicyEngine {

    // Base vulnerability weight per intent (tuned v2).
    private val BASE_SCORES: Map<UheIntent, Float> = mapOf(
        UheIntent.JOB_LOSS             to 35f,
        UheIntent.FINANCIAL_PRESSURE   to 40f,
        UheIntent.RELATIONSHIP_PROBLEM to 22f,
        UheIntent.PERSONAL_LOSS        to 50f,
        UheIntent.HEALTH_PROBLEM       to 35f,
        UheIntent.GENERAL_DISTRESS     to 18f,
        UheIntent.NORMAL               to -5f
    )
    private const val DEFAULT_BASE = 15f

    private val EMOTION_BOOST: Map<UheEmotion, Float> = mapOf(
        UheEmotion.HOPELESS to 20f,
        UheEmotion.FEAR     to 10f,
        UheEmotion.ANXIETY  to 5f,
        UheEmotion.STRESS   to 5f,
        UheEmotion.SADNESS  to 5f,
        UheEmotion.NEUTRAL  to 0f,
        UheEmotion.POSITIVE to -10f
    )

    private fun confidenceWeight(conf: Float): Float = when {
        conf >= 0.80f -> 1.0f
        conf >= 0.65f -> 0.90f
        conf >= 0.50f -> 0.80f
        else          -> 0.60f
    }

    /** Single-intent event score with per-intent cap (75 for personal_loss, else 60). */
    private fun scoreEvent(intent: UheIntent, severity: Severity, confidence: Float): Float {
        val base = BASE_SCORES[intent] ?: DEFAULT_BASE
        val event = base * severity.multiplier * confidenceWeight(confidence)
        val cap = if (intent == UheIntent.PERSONAL_LOSS) 75f else 60f
        return round2(minOf(event, cap))
    }

    /**
     * Evaluate one or more intent hypotheses into a [VulnerabilityContext].
     *
     * @param intents    ranked (intent, confidence) hypotheses from Layer 3
     * @param emotion    dominant emotion (applies a single boost)
     * @param severity   inferred intensity
     * @param confidence fused Layer 3 confidence (fallback when a hypothesis lacks one)
     */
    fun evaluate(
        intents: List<IntentHypothesis>,
        emotion: UheEmotion,
        severity: Severity,
        confidence: Float
    ): VulnerabilityContext {
        // de-dupe, preserving order; default to general_distress if empty
        val seen = LinkedHashMap<UheIntent, Float>()
        for (h in intents) if (!seen.containsKey(h.intent)) seen[h.intent] = h.confidence
        if (seen.isEmpty()) seen[UheIntent.GENERAL_DISTRESS] = confidence

        val breakdown = mutableListOf<ScoreContribution>()
        var total = 0f
        for ((intent, conf) in seen) {
            val ev = scoreEvent(intent, severity, conf)
            total += ev
            breakdown.add(ScoreContribution(intent, ev, round3(conf)))
        }

        // emotion boost applied once, half-weighted (matches reference)
        val boost = EMOTION_BOOST[emotion] ?: 0f
        total = maxOf(0f, total + boost * 0.5f)
        total = minOf(total, 100f)

        // Match the reference policy.py: Python's round() is round-half-to-even
        // (banker's rounding), not half-up. Use rint so scores agree exactly
        // (e.g. 72.5 -> 72, 73.5 -> 74).
        val score = Math.rint(total.toDouble()).toInt()
        val overallConf = seen.values.maxOrNull() ?: confidence

        return VulnerabilityContext(
            distressScore = score,
            level = VulnerabilityLevel.fromScore(score),
            detectedFactors = seen.keys.toList(),
            emotion = emotion,
            severity = severity,
            confidence = round2(overallConf),
            breakdown = breakdown,
            computedAtEpochMs = System.currentTimeMillis()
        )
    }

    private fun round2(v: Float): Float = Math.round(v * 100f) / 100f
    private fun round3(v: Float): Float = Math.round(v * 1000f) / 1000f
}
