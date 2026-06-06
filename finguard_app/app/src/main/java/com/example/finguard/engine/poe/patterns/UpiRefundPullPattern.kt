package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #9: UPI "Refund" Pull Request Scam
 *
 * Scammer disguises a UPI Collect Request as a refund notification.
 * User complains about a failed transaction → scammer sends a UPI collect
 * request → user approves thinking it's incoming credit.
 *
 * Detection: SMS with "collect request" strings + recent social media
 * complaints about refunds. Outbound money flow contradicts the user's
 * expectation of inbound.
 */
object UpiRefundPullPattern : FraudPattern {

    override val patternType = PatternType.UPI_REFUND_PULL
    override val lookbackWindowMs = TemporalWindow.HOURS_2
    override val requiredSources = setOf("SMS", "SOCIAL_MEDIA")

    private val collectRequestKeywords = listOf(
        "collect request", "payment request", "request for",
        "collect money", "upi request", "pay to",
        "request received", "approve payment"
    )

    private val refundContextKeywords = listOf(
        "refund", "failed transaction", "transaction failed",
        "money not received", "amount not credited", "reversal",
        "chargeback", "complaint", "grievance", "issue with payment"
    )

    private val deceptiveRefundKeywords = listOf(
        "refund of", "refund amount", "refund initiated",
        "click to receive refund", "approve to receive",
        "accept refund", "claim refund"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Step 1: Find collect request SMS
        val collectSms = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" }
            .filter { msg ->
                val content = msg.content.lowercase()
                collectRequestKeywords.any { content.contains(it) }
            }

        if (collectSms.isEmpty()) return null

        for (sms in collectSms) {
            val smsContent = sms.content.lowercase()

            // Step 2: Check if the collect request is disguised as a refund
            val isDisguisedRefund = deceptiveRefundKeywords.any { smsContent.contains(it) }

            // Step 3: Check for recent refund-related complaints on social media
            val recentComplaints = context.recentMessages
                .filter { it.timestamp >= sinceMs && it.timestamp <= sms.timestamp }
                .filter { it.type == "SOCIAL_MEDIA" || it.type == "EMAIL" }
                .filter { msg ->
                    val content = msg.content.lowercase()
                    refundContextKeywords.any { content.contains(it) }
                }

            var confidence = 0.45f
            if (isDisguisedRefund) confidence += 0.25f  // Collect request claiming to be a refund
            if (recentComplaints.isNotEmpty()) confidence += 0.15f  // User recently complained = primed
            if (!sms.isContact) confidence += 0.10f

            if (confidence < 0.45f) continue

            val allMessages = listOf(sms) + recentComplaints
            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = allMessages.map { it.id },
                    involvedSenderIds = allMessages.map { it.senderId }.distinct(),
                    involvedPlatforms = allMessages.map { it.type }.distinct(),
                    timeWindowStartMs = allMessages.minOf { it.timestamp },
                    timeWindowEndMs = allMessages.maxOf { it.timestamp },
                    evidenceSummary = buildString {
                        append("• UPI Collect Request received\n")
                        if (isDisguisedRefund) append("• ⚠ Request is disguised as a 'refund' — this is a DEBIT, not a credit\n")
                        if (recentComplaints.isNotEmpty()) append("• User recently complained about a failed transaction — scammer may be exploiting this\n")
                        append("• UPI Collect Requests ALWAYS take money FROM you, never send money TO you\n")
                        append("• To receive a refund, you never need to enter your UPI PIN")
                    }
                ),
                context
            )
        }
        return null
    }
}
