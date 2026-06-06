package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #14: Unregulated Crypto / Ponzi Scheme
 *
 * Investment scams promising mathematically impossible returns.
 * Trust-building over weeks → fake trading platform → fake profits →
 * user pays "taxes" to withdraw but gets nothing.
 *
 * Detection: SOCIAL_MEDIA messages with crypto/investment jargon from
 * new contacts over 14+ days + high-pressure financial persuasion.
 */
object CryptoPonziPattern : FraudPattern {

    override val patternType = PatternType.CRYPTO_PONZI
    override val lookbackWindowMs = TemporalWindow.DAYS_14
    override val requiredSources = setOf("SOCIAL_MEDIA")

    private val cryptoKeywords = listOf(
        "bitcoin", "btc", "ethereum", "eth", "crypto", "cryptocurrency",
        "blockchain", "defi", "nft", "token", "mining",
        "binance", "coinbase", "trading platform", "exchange"
    )

    private val ponziKeywords = listOf(
        "guaranteed return", "guaranteed profit", "100% safe",
        "no risk", "zero risk", "double your money",
        "10x", "20x", "100x", "daily profit", "daily return",
        "passive income", "liquidity pool", "staking reward",
        "pump", "moon", "lambo", "financial freedom"
    )

    private val investmentPressure = listOf(
        "invest now", "limited time", "exclusive opportunity",
        "act fast", "slots filling", "don't miss out",
        "join now", "minimum investment", "deposit now",
        "tax fee", "withdrawal fee", "processing fee"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val cryptoMessages = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SOCIAL_MEDIA" || it.platform?.equals("WHATSAPP", true) == true ||
                     it.platform?.equals("TELEGRAM", true) == true }
            .filter { msg ->
                val content = msg.content.lowercase()
                cryptoKeywords.any { content.contains(it) } ||
                ponziKeywords.any { content.contains(it) }
            }

        if (cryptoMessages.size < 2) return null  // Need sustained messaging

        // Check for investment pressure language
        val pressureMessages = cryptoMessages.filter { msg ->
            val content = msg.content.lowercase()
            investmentPressure.any { content.contains(it) } ||
            ponziKeywords.any { content.contains(it) }
        }

        // Check if senders are non-contacts (new/unverified entities)
        val fromNonContacts = cryptoMessages.filter { !it.isContact }

        var confidence = 0.40f
        if (pressureMessages.isNotEmpty()) confidence += 0.15f
        if (fromNonContacts.size >= cryptoMessages.size / 2) confidence += 0.10f  // Mostly from strangers
        if (cryptoMessages.size >= 5) confidence += 0.10f  // Sustained campaign
        if (ponziKeywords.any { kw -> cryptoMessages.any { it.content.lowercase().contains(kw) } }) {
            confidence += 0.15f  // "Guaranteed return" type language is always a red flag
        }

        val daySpan = (cryptoMessages.maxOf { it.timestamp } - cryptoMessages.minOf { it.timestamp }) / TemporalWindow.DAYS_1
        if (daySpan >= 7) confidence += 0.05f  // Multi-week campaign

        if (confidence < 0.45f) return null

        return PoeScorer.adjustConfidence(
            PatternMatch(
                patternType = patternType,
                confidence = confidence.coerceIn(0f, 1f),
                involvedMessageIds = cryptoMessages.map { it.id },
                involvedSenderIds = cryptoMessages.map { it.senderId }.distinct(),
                involvedPlatforms = cryptoMessages.map { it.type }.distinct(),
                timeWindowStartMs = cryptoMessages.minOf { it.timestamp },
                timeWindowEndMs = cryptoMessages.maxOf { it.timestamp },
                evidenceSummary = buildString {
                    append("• Crypto/investment solicitation detected: ${cryptoMessages.size} messages over ${daySpan.toInt()} days\n")
                    if (pressureMessages.isNotEmpty()) append("• ⚠ High-pressure investment language: 'guaranteed return', 'act fast'\n")
                    if (fromNonContacts.isNotEmpty()) append("• Messages from ${fromNonContacts.map { it.senderId }.distinct().size} unknown sender(s)\n")
                    append("• No legitimate investment guarantees fixed returns\n")
                    append("• 'Withdrawal fees' and 'tax fees' are hallmarks of Ponzi exits")
                }
            ),
            context
        )
    }
}
