package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #8: Fake Customer Care Number
 *
 * SEO poisoning places fraudulent customer service numbers at the top of
 * search engine results. User calls → scammer asks for card details, CVV,
 * or grid values.
 *
 * Detection: CALL to unknown non-official number + user speaks patterns
 * matching card numbers (16-digit), CVV (3-digit), or grid coordinates +
 * remote party asks for verification keywords.
 */
object FakeCustomerCarePattern : FraudPattern {

    override val patternType = PatternType.FAKE_CUSTOMER_CARE
    override val lookbackWindowMs = TemporalWindow.HOURS_1
    override val requiredSources = setOf("CALL")

    private val bankVerifyKeywords = listOf(
        "verify your card", "card number", "debit card", "credit card",
        "cvv", "expiry date", "grid value", "grid number",
        "last four digits", "16 digit", "card details",
        "customer care", "customer service", "helpline",
        "verification process", "confirm your identity"
    )

    private val cardNumberRegex = Regex("\\b\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4}\\b")
    private val cvvRegex = Regex("\\b\\d{3}\\b")

    private val officialBankShortcodes = listOf(
        "1800", "18001", "180011", // Toll-free prefixes
        "sbi", "state bank" // Named identifiers in call metadata
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" && !it.isContact }

        for (call in suspiciousCalls) {
            val downlink = (call.contentDownlink ?: "").lowercase()
            val uplink = (call.contentUplink ?: "").lowercase()

            // Check if remote party is asking for sensitive info
            val remoteAsksForCard = bankVerifyKeywords.any { downlink.contains(it) }
            if (!remoteAsksForCard) continue

            // Check if user is speaking card-like patterns
            val userSpeaksCardNumber = cardNumberRegex.containsMatchIn(uplink)
            val userSpeaksCvv = uplink.contains("cvv") || (cvvRegex.containsMatchIn(uplink) && downlink.contains("cvv"))

            var confidence = 0.50f
            if (remoteAsksForCard) confidence += 0.15f
            if (userSpeaksCardNumber) confidence += 0.20f  // User is actively compromised
            if (userSpeaksCvv) confidence += 0.15f
            if (!call.isContact) confidence += 0.05f

            // Check if this number looks like a non-official bank number
            val isNonOfficial = officialBankShortcodes.none {
                call.senderId.lowercase().contains(it)
            }
            if (isNonOfficial) confidence += 0.05f

            val evidenceParts = mutableListOf<String>()
            evidenceParts.add("• Caller asks for card/bank verification details")
            if (userSpeaksCardNumber) evidenceParts.add("• ⚠ CRITICAL: User may have spoken a card number during call")
            if (userSpeaksCvv) evidenceParts.add("• ⚠ CRITICAL: CVV-related information exchanged")
            evidenceParts.add("• No bank employee ever asks for full card details over phone")
            evidenceParts.add("• Always call official numbers from the back of your card")

            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = listOf(call.id),
                    involvedSenderIds = listOf(call.senderId),
                    involvedPlatforms = listOf("CALL"),
                    timeWindowStartMs = call.timestamp,
                    timeWindowEndMs = call.timestamp,
                    evidenceSummary = evidenceParts.joinToString("\n")
                ),
                context
            )
        }
        return null
    }
}
