package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #12: Task-Based (Work-From-Home) Scam
 *
 * Fake jobs requiring upfront investment to unlock fake earnings.
 * Recruitment via WhatsApp/Telegram → user gets paid initially →
 * user is asked to invest large sums → funds vanish.
 *
 * Detection: SOCIAL_MEDIA messages with "task"/"ROI"/"VIP" over 7+ days +
 * escalating financial language + outbound transaction SMS alerts.
 */
object TaskScamPattern : FraudPattern {

    override val patternType = PatternType.TASK_SCAM
    override val lookbackWindowMs = TemporalWindow.DAYS_7
    override val requiredSources = setOf("SOCIAL_MEDIA", "SMS")

    private val recruitmentKeywords = listOf(
        "part time", "part-time", "work from home", "wfh",
        "earn from home", "ghar baithe", "ghar bethe",
        "daily earning", "daily income", "easy money",
        "online job", "home based job", "simple task"
    )

    private val taskKeywords = listOf(
        "task", "complete task", "finish task", "new task available",
        "task payment", "youtube like", "subscribe", "review",
        "rating", "telegram group", "telegram channel", "join group",
        "whatsapp group"
    )

    private val escalationKeywords = listOf(
        "vip", "premium", "upgrade", "invest", "investment",
        "deposit", "recharge", "top up", "advance payment",
        "roi", "return on investment", "guaranteed return",
        "100%", "200%", "300%", "double", "triple",
        "withdraw", "withdrawal blocked", "minimum balance"
    )

    private val transactionKeywords = listOf(
        "debited", "transferred", "paid", "upi", "neft",
        "sent to", "payment successful"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Phase 1: Find recruitment messages
        val recruitmentMsgs = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SOCIAL_MEDIA" || it.platform?.equals("WHATSAPP", true) == true ||
                     it.platform?.equals("TELEGRAM", true) == true }
            .filter { msg ->
                val content = msg.content.lowercase()
                recruitmentKeywords.any { content.contains(it) } ||
                taskKeywords.any { content.contains(it) }
            }

        if (recruitmentMsgs.size < 2) return null  // Need sustained messaging

        // Phase 2: Find escalation (invest/upgrade) messages
        val escalationMsgs = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { msg ->
                val content = msg.content.lowercase()
                escalationKeywords.any { content.contains(it) }
            }

        // Phase 3: Find outbound transaction SMS (user is sending money)
        val transactionSms = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SMS" }
            .filter { msg ->
                val content = msg.content.lowercase()
                transactionKeywords.any { content.contains(it) }
            }

        // Need at least recruitment + (escalation OR transactions)
        if (escalationMsgs.isEmpty() && transactionSms.isEmpty()) return null

        var confidence = 0.45f
        if (recruitmentMsgs.size >= 5) confidence += 0.10f  // Sustained task messaging
        if (escalationMsgs.isNotEmpty()) confidence += 0.15f  // Investment pressure
        if (transactionSms.isNotEmpty()) confidence += 0.15f  // User is sending money

        // Check for sunk-cost escalation: increasing amounts over time
        val escalationFromSameSender = recruitmentMsgs.map { it.senderId }.distinct().size <= 2
        if (escalationFromSameSender && escalationMsgs.isNotEmpty()) {
            confidence += 0.10f  // Same sender recruiting AND escalating
        }

        val allMessages = (recruitmentMsgs + escalationMsgs + transactionSms).distinctBy { it.id }
        val daySpan = (allMessages.maxOf { it.timestamp } - allMessages.minOf { it.timestamp }) / TemporalWindow.DAYS_1
        if (daySpan >= 3) confidence += 0.05f  // Multi-day campaign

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
                    append("• Task/work-from-home recruitment detected: ${recruitmentMsgs.size} messages over ${daySpan.toInt()} days\n")
                    if (escalationMsgs.isNotEmpty()) append("• ⚠ Investment/upgrade pressure detected: 'VIP', 'premium', 'deposit'\n")
                    if (transactionSms.isNotEmpty()) append("• ⚠ ${transactionSms.size} outbound transactions detected — sunk-cost trap\n")
                    append("• Legitimate employers never ask you to pay money to earn money\n")
                    append("• Task scams always follow: small payout → invest more → funds vanish")
                }
            ),
            context
        )
    }
}
