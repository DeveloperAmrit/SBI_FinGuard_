package com.example.finguard.engine.poe

/**
 * Confidence scoring for POE pattern matches.
 *
 * Each [FraudPattern] computes its own raw confidence based on how many
 * of its required signals matched. [PoeScorer] applies global adjustments:
 *
 * 1. **Sender history boost** — if the sender has prior fraud/suspicious records
 * 2. **Cross-platform boost** — if the pattern spans multiple platforms (SMS + CALL)
 * 3. **Velocity boost** — if the sender is sending aggressive, rapid messages
 * 4. **Contact penalty** — if the sender is in the user's contacts (less likely to be scam)
 * 5. **Recency boost** — if the pattern is very recent (more actionable)
 *
 * The final confidence determines:
 *  - ≥ 0.8 → HIGH: Alert immediately (on-device only)
 *  - ≥ 0.6 → MEDIUM: Show warning (on-device only)
 *  - < 0.6 → Escalate to cloud (Gemini Flash-Lite) if internet available
 */
object PoeScorer {

    // ── Adjustment weights ──────────────────────────────────────────────
    private const val BOOST_PRIOR_FRAUD = 0.15f
    private const val BOOST_PRIOR_SUSPICIOUS = 0.08f
    private const val BOOST_CROSS_PLATFORM = 0.10f
    private const val BOOST_HIGH_VELOCITY = 0.07f
    private const val BOOST_RECENCY_1H = 0.05f
    private const val PENALTY_IS_CONTACT = -0.20f

    /**
     * Apply global confidence adjustments to a raw pattern match.
     *
     * @param match The raw match from a [FraudPattern]
     * @param context The current [PatternContext]
     * @return Adjusted [PatternMatch] with updated confidence
     */
    fun adjustConfidence(match: PatternMatch, context: PatternContext): PatternMatch {
        var confidence = match.confidence

        // ── 1. Sender history boost ─────────────────────────────────────
        for (senderId in match.involvedSenderIds) {
            val profile = context.senderProfiles.find { it.senderId == senderId }
            if (profile != null) {
                if (profile.fraudCount > 0) {
                    confidence += BOOST_PRIOR_FRAUD
                } else if (profile.suspiciousCount > 2) {
                    confidence += BOOST_PRIOR_SUSPICIOUS
                }
            }
        }

        // ── 2. Cross-platform boost ─────────────────────────────────────
        if (match.involvedPlatforms.size >= 2) {
            confidence += BOOST_CROSS_PLATFORM
        }

        // ── 3. Velocity boost ───────────────────────────────────────────
        for (senderId in match.involvedSenderIds) {
            val profile = context.senderProfiles.find { it.senderId == senderId }
            if (profile != null && profile.escalationVelocity > 2.0f) {
                confidence += BOOST_HIGH_VELOCITY
                break  // Apply once
            }
        }

        // ── 4. Contact penalty ──────────────────────────────────────────
        val allSendersAreContacts = match.involvedSenderIds.all { senderId ->
            context.senderProfiles.find { it.senderId == senderId }?.isContact == true
        }
        if (allSendersAreContacts && match.involvedSenderIds.isNotEmpty()) {
            confidence += PENALTY_IS_CONTACT
        }

        // ── 5. Recency boost ────────────────────────────────────────────
        val ageMs = context.evaluationTimeMs - match.timeWindowEndMs
        if (ageMs < TemporalWindow.HOURS_1) {
            confidence += BOOST_RECENCY_1H
        }

        // Clamp to [0, 1]
        confidence = confidence.coerceIn(0f, 1f)

        return match.copy(confidence = confidence)
    }
}
