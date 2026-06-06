package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #4: Deepfake Family Emergency
 *
 * AI voice cloning mimics a loved one in a fabricated crisis (accident,
 * arrest) and begs for immediate funds via UPI.
 *
 * Detection: CALL from unknown + intent=SEND_MONEY + new/untrusted UPI ID +
 * emotional distress keywords. Hard to detect without voice analysis,
 * so we focus on behavioral signals.
 */
object DeepfakeFamilyPattern : FraudPattern {

    override val patternType = PatternType.DEEPFAKE_FAMILY
    override val lookbackWindowMs = TemporalWindow.MINUTES_30
    override val requiredSources = setOf("CALL")

    private val emergencyKeywords = listOf(
        "accident", "hospital", "arrested", "police station", "emergency",
        "help me", "please send", "urgent", "injured", "bail",
        "blood", "surgery", "immediately", "right now", "critical condition"
    )

    private val moneyKeywords = listOf(
        "send money", "transfer", "upi", "gpay", "phonepe", "paytm",
        "bank account", "send to this", "pay now", "lakhs", "rupees"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" }

        for (call in suspiciousCalls) {
            val content = "${call.content} ${call.contentDownlink ?: ""}".lowercase()

            val emergencyMatch = emergencyKeywords.any { content.contains(it) }
            val moneyMatch = moneyKeywords.any { content.contains(it) }

            if (!emergencyMatch || !moneyMatch) continue

            var confidence = 0.45f  // Lower base — deepfake detection is inherently uncertain
            if (!call.isContact) confidence += 0.15f
            if (emergencyKeywords.count { content.contains(it) } >= 3) confidence += 0.10f
            if (moneyKeywords.count { content.contains(it) } >= 2) confidence += 0.10f

            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = listOf(call.id),
                    involvedSenderIds = listOf(call.senderId),
                    involvedPlatforms = listOf("CALL"),
                    timeWindowStartMs = call.timestamp,
                    timeWindowEndMs = call.timestamp,
                    evidenceSummary = "• Call claims a family emergency requiring immediate money transfer\n" +
                        "• AI voice cloning can mimic voices of loved ones\n" +
                        "• ⚠ Always verify by calling the person back on their known number.\n" +
                        "• Never send money based on a single unexpected call."
                ),
                context
            )
        }
        return null
    }
}
