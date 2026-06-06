package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #16: Lottery & KBC Scam
 *
 * Advance-fee fraud disguised as a massive lottery win.
 * WhatsApp message claiming a huge win → user is asked to pay GST
 * or processing fees to release the prize money.
 *
 * Detection: SMS/SOCIAL_MEDIA with "KBC"/"lottery winner" + "pay tax"/"processing fee".
 */
object LotteryKbcPattern : FraudPattern {

    override val patternType = PatternType.LOTTERY_KBC
    override val lookbackWindowMs = TemporalWindow.HOURS_2
    override val requiredSources = setOf("SMS", "SOCIAL_MEDIA")

    private val lotteryKeywords = listOf(
        "lottery", "prize", "winner", "won", "jackpot",
        "kbc", "kaun banega", "kaun banega crorepati",
        "lucky draw", "lucky winner", "congratulations",
        "selected", "you have been chosen", "winner number",
        "bumper prize", "mega prize", "grand prize"
    )

    private val advanceFeeKeywords = listOf(
        "processing fee", "registration fee", "gst", "tax",
        "pay first", "advance payment", "clearance charge",
        "documentation fee", "handling charge", "courier charge",
        "pay to claim", "deposit required", "pay to release",
        "fee to receive", "insurance fee"
    )

    private val amountKeywords = listOf(
        "lakh", "crore", "million", "thousand",
        "₹", "rs ", "rs.", "inr", "25 lakh", "50 lakh"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousMessages = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" || it.type == "SOCIAL_MEDIA" }

        for (msg in suspiciousMessages) {
            val content = msg.content.lowercase()

            val hasLotteryKeyword = lotteryKeywords.any { content.contains(it) }
            if (!hasLotteryKeyword) continue

            val hasAdvanceFee = advanceFeeKeywords.any { content.contains(it) }
            val hasBigAmount = amountKeywords.any { content.contains(it) }

            var confidence = 0.50f
            if (hasAdvanceFee) confidence += 0.25f  // "Pay fee to claim prize" = definitive scam indicator
            if (hasBigAmount) confidence += 0.10f  // Outrageous prize amounts
            if (!msg.isContact) confidence += 0.10f
            if (content.contains("whatsapp") || content.contains("telegram")) confidence += 0.05f

            val matchedLottery = lotteryKeywords.filter { content.contains(it) }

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
                        append("• Lottery/prize claim detected: ${matchedLottery.joinToString(", ")}\n")
                        if (hasAdvanceFee) append("• ⚠ Advance fee demand: you are asked to PAY to receive a 'prize'\n")
                        if (hasBigAmount) append("• Unrealistic prize amount claimed\n")
                        append("• KBC/lottery never contacts winners via WhatsApp or SMS\n")
                        append("• Any 'prize' that requires payment upfront is ALWAYS a scam")
                    }
                ),
                context
            )
        }
        return null
    }
}
