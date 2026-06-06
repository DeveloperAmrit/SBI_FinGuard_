package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #13: Fake Reward Points Phishing
 *
 * SMS/Email with expiring reward points as bait → user clicks link →
 * enters card details to "redeem" → scammer maxes out the card.
 *
 * Detection: SMS/EMAIL with "reward points" + "expire" + non-official URL.
 */
object FakeRewardPointsPattern : FraudPattern {

    override val patternType = PatternType.FAKE_REWARD_POINTS
    override val lookbackWindowMs = TemporalWindow.HOURS_2
    override val requiredSources = setOf("SMS", "EMAIL")

    private val rewardKeywords = listOf(
        "reward", "reward points", "rewards", "rewardz",
        "bonus points", "cashback points", "loyalty points",
        "points expire", "points expiring", "redeem now",
        "redeem points", "claim reward", "claim points",
        "reward balance", "points will lapse"
    )

    private val urgencyKeywords = listOf(
        "expire", "expiring", "last day", "today only",
        "within 24 hours", "immediately", "hurry", "ending soon",
        "don't miss", "before midnight", "last chance"
    )

    // Official bank/card reward domains
    private val trustedRewardDomains = listOf(
        "sbi.co.in", "sbirewardz.com", "sbicard.com",
        "hdfcbank.com", "icicibank.com", "axisbank.com"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousMessages = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" || it.type == "EMAIL" }

        for (msg in suspiciousMessages) {
            val content = msg.content.lowercase()

            val hasRewardKeyword = rewardKeywords.any { content.contains(it) }
            if (!hasRewardKeyword) continue

            val hasUrgency = urgencyKeywords.any { content.contains(it) }
            val hasUrl = content.contains("http") || content.contains("www.") || content.contains(".in/")

            if (!hasUrl) continue  // Without a phishing link, no pattern

            // Check if the URL is from a trusted domain
            val isTrustedUrl = trustedRewardDomains.any { domain ->
                content.contains(domain)
            }

            var confidence = 0.50f
            if (hasUrgency) confidence += 0.15f  // Urgency + reward = classic phishing
            if (!isTrustedUrl && hasUrl) confidence += 0.20f  // Non-official URL
            if (!msg.isContact) confidence += 0.05f
            if (isTrustedUrl) confidence -= 0.30f  // Likely legitimate if from official domain

            if (confidence < 0.40f) continue

            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = listOf(msg.id),
                    involvedSenderIds = listOf(msg.senderId),
                    involvedPlatforms = listOf(msg.type),
                    timeWindowStartMs = msg.timestamp,
                    timeWindowEndMs = msg.timestamp,
                    evidenceSummary = buildString {
                        append("• Message claims reward points are expiring\n")
                        if (!isTrustedUrl) append("• ⚠ Link does NOT point to an official bank domain\n")
                        if (hasUrgency) append("• Urgency tactic: pressuring immediate action\n")
                        append("• Phishing sites steal your card details when you 'redeem'\n")
                        append("• Check reward points only via official bank app or website")
                    }
                ),
                context
            )
        }
        return null
    }
}
