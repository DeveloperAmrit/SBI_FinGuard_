package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #19: Matrimonial / Romance Baiting
 *
 * Emotional manipulation to extract funds over an extended period.
 * Fake profile matches → builds romantic relationship for weeks →
 * creates sudden emergency → asks for money.
 *
 * Detection: SOCIAL_MEDIA with romantic language over weeks → sudden,
 * jarring shift to urgent, high-value financial requests.
 */
object RomanceBaitingPattern : FraudPattern {

    override val patternType = PatternType.ROMANCE_BAITING
    override val lookbackWindowMs = TemporalWindow.DAYS_30
    override val requiredSources = setOf("SOCIAL_MEDIA")

    private val romanticKeywords = listOf(
        "love you", "miss you", "darling", "sweetheart", "baby",
        "soulmate", "destiny", "meant to be", "forever",
        "beautiful", "handsome", "marry", "marriage", "future together",
        "life partner", "i care about you", "my heart"
    )

    private val emergencyMoneyKeywords = listOf(
        "send money", "transfer money", "wire money", "need money urgently",
        "hospital bill", "medical emergency", "stuck", "stranded",
        "account frozen", "can't access", "help me financially",
        "loan me", "lend me", "borrow", "pay for my",
        "flight ticket", "visa fee", "customs fee"
    )

    private val bigAmountKeywords = listOf(
        "lakh", "lakhs", "50000", "100000", "thousand",
        "crore", "million", "₹", "rs ", "usd"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val socialMessages = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SOCIAL_MEDIA" || it.platform?.equals("WHATSAPP", true) == true }

        // Group by sender
        val senderGroups = socialMessages.groupBy { it.senderId }

        for ((senderId, messages) in senderGroups) {
            if (messages.size < 5) continue  // Need sustained conversation

            // Phase 1: Find romantic messages
            val romanticMsgs = messages.filter { msg ->
                val content = msg.content.lowercase()
                romanticKeywords.any { content.contains(it) }
            }
            if (romanticMsgs.isEmpty()) continue

            // Phase 2: Find financial emergency messages (the shift)
            val moneyMsgs = messages.filter { msg ->
                val content = msg.content.lowercase()
                emergencyMoneyKeywords.any { content.contains(it) }
            }
            if (moneyMsgs.isEmpty()) continue

            // Phase 3: Check temporal pattern — romance THEN money request
            val lastRomanticTime = romanticMsgs.maxOf { it.timestamp }
            val firstMoneyTime = moneyMsgs.minOf { it.timestamp }
            val romanceFirst = lastRomanticTime <= firstMoneyTime + TemporalWindow.DAYS_1

            // Phase 4: Check for jarring shift — is the money request sudden?
            val conversationDays = (messages.maxOf { it.timestamp } - messages.minOf { it.timestamp }) / TemporalWindow.DAYS_1

            var confidence = 0.40f
            if (romanceFirst) confidence += 0.10f  // Romance → money is the classic pattern
            if (conversationDays >= 7) confidence += 0.10f  // Multi-week grooming
            if (romanticMsgs.size >= 3) confidence += 0.05f  // Sustained romantic language
            if (bigAmountKeywords.any { kw -> moneyMsgs.any { it.content.lowercase().contains(kw) } }) {
                confidence += 0.15f  // Large amount requested
            }
            if (!messages.any { it.isContact }) confidence += 0.10f  // Not a real contact

            if (confidence < 0.45f) continue

            val allMessages = (romanticMsgs + moneyMsgs).distinctBy { it.id }.sortedBy { it.timestamp }
            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = allMessages.map { it.id },
                    involvedSenderIds = listOf(senderId),
                    involvedPlatforms = allMessages.map { it.type }.distinct(),
                    timeWindowStartMs = allMessages.minOf { it.timestamp },
                    timeWindowEndMs = allMessages.maxOf { it.timestamp },
                    evidenceSummary = buildString {
                        append("• Romance baiting detected: ${romanticMsgs.size} romantic messages over ${conversationDays.toInt()} days\n")
                        append("• Sudden shift to urgent financial request: ${moneyMsgs.size} money messages\n")
                        if (bigAmountKeywords.any { kw -> moneyMsgs.any { it.content.lowercase().contains(kw) } }) {
                            append("• ⚠ Large sum of money requested\n")
                        }
                        append("• Scammer builds emotional trust, then fabricates emergencies\n")
                        append("• Never send money to someone you haven't met in person")
                    }
                ),
                context
            )
        }
        return null
    }
}
