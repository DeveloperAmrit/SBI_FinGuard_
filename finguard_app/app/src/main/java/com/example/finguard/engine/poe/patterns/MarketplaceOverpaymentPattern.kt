package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #15: Marketplace (OLX) Overpayment Scam
 *
 * Fake payment screenshots used to manipulate sellers into "refunding"
 * money they never received.
 *
 * Detection: SOCIAL_MEDIA messages with "sent by mistake" / "refund the
 * difference" + ABSENCE of a legitimate bank credit SMS matching the claim.
 * The negative signal (no credit SMS) is the key differentiator.
 */
object MarketplaceOverpaymentPattern : FraudPattern {

    override val patternType = PatternType.MARKETPLACE_OVERPAYMENT
    override val lookbackWindowMs = TemporalWindow.HOURS_2
    override val requiredSources = setOf("SOCIAL_MEDIA", "SMS")

    private val overpaymentKeywords = listOf(
        "sent by mistake", "extra amount", "wrong amount",
        "overpaid", "over paid", "refund the difference",
        "send back", "return the extra", "mistakenly sent",
        "galti se", "zyada bhej diya", "wrong transfer",
        "please refund", "send back the rest"
    )

    private val fakeProofKeywords = listOf(
        "screenshot", "payment proof", "transaction receipt",
        "check your account", "i have sent", "already paid",
        "receipt attached", "proof of payment"
    )

    private val creditSmsKeywords = listOf(
        "credited", "received", "credit", "cr ",
        "deposited", "incoming transfer"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Step 1: Find overpayment claim messages
        val overpaymentClaims = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SOCIAL_MEDIA" || it.type == "SMS" }
            .filter { msg ->
                val content = msg.content.lowercase()
                overpaymentKeywords.any { content.contains(it) }
            }

        if (overpaymentClaims.isEmpty()) return null

        for (claim in overpaymentClaims) {
            val claimContent = claim.content.lowercase()

            // Step 2: Check for fake proof references
            val hasFakeProof = fakeProofKeywords.any { claimContent.contains(it) }

            // Step 3: KEY CHECK — verify absence of actual bank credit SMS
            // If no credit SMS exists around this time, the "payment" is fake
            val creditSms = context.messagesOfType("SMS", claim.timestamp - TemporalWindow.HOURS_1)
                .filter { sms ->
                    sms.timestamp >= claim.timestamp - TemporalWindow.HOURS_1 &&
                    sms.timestamp <= claim.timestamp + TemporalWindow.MINUTES_30
                }
                .filter { sms ->
                    val content = sms.content.lowercase()
                    creditSmsKeywords.any { content.contains(it) }
                }

            // If a credit SMS exists, the payment might be real — reduce confidence
            val noCreditSmsExists = creditSms.isEmpty()

            var confidence = 0.45f
            if (noCreditSmsExists) confidence += 0.25f  // No credit = fake payment claim
            if (hasFakeProof) confidence += 0.10f  // Mentions fake screenshots
            if (!claim.isContact) confidence += 0.10f

            if (confidence < 0.45f) continue

            val allMessages = listOf(claim)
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
                        append("• Overpayment refund request detected: '${overpaymentKeywords.first { claimContent.contains(it) }}'\n")
                        if (noCreditSmsExists) append("• ⚠ NO bank credit SMS found — the 'payment' is likely FAKE\n")
                        if (hasFakeProof) append("• Sender references payment proof/screenshot — easily fabricated\n")
                        append("• Always check your actual bank balance before sending any 'refund'\n")
                        append("• Payment screenshots can be easily faked with editing apps")
                    }
                ),
                context
            )
        }
        return null
    }
}
