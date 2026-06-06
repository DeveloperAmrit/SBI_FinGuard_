package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #5: Customs Parcel Extortion
 *
 * Scammer grooms user on social media (promises gifts) → user gets call from
 * "Customs" → user pays "duty fees".
 *
 * Detection: SOCIAL_MEDIA messages with grooming phrases over days +
 * CALL with customs/duty keywords + money intent.
 */
object CustomsParcelPattern : FraudPattern {

    override val patternType = PatternType.CUSTOMS_PARCEL
    override val lookbackWindowMs = TemporalWindow.DAYS_14
    override val requiredSources = setOf("SOCIAL_MEDIA", "CALL")

    private val groomingKeywords = listOf(
        "sending you", "gift", "surprise", "parcel", "package",
        "from abroad", "from london", "from usa", "from dubai",
        "expensive", "special delivery", "courier"
    )

    private val customsKeywords = listOf(
        "customs", "duty", "clearance", "airport", "seized",
        "penalty", "import tax", "customs officer", "hold at customs",
        "release fee", "processing fee", "declaration"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Phase 1: Look for grooming messages on social media
        val groomingMessages = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SOCIAL_MEDIA" || it.platform?.equals("WHATSAPP", true) == true }
            .filter { msg ->
                val content = msg.content.lowercase()
                groomingKeywords.any { content.contains(it) }
            }

        if (groomingMessages.isEmpty()) return null

        // Phase 2: Look for customs-related calls or messages after grooming
        val earliestGrooming = groomingMessages.minOf { it.timestamp }
        val customsMessages = context.recentMessages
            .filter { it.timestamp > earliestGrooming }
            .filter { msg ->
                val content = "${msg.content} ${msg.contentDownlink ?: ""}".lowercase()
                customsKeywords.any { content.contains(it) }
            }

        if (customsMessages.isEmpty()) return null

        // We have both grooming AND customs — this is the pattern
        var confidence = 0.55f
        if (groomingMessages.size >= 3) confidence += 0.10f  // Extended grooming
        if (customsMessages.any { it.type == "CALL" }) confidence += 0.10f
        if (customsMessages.any { !it.isContact }) confidence += 0.10f

        val allMessages = groomingMessages + customsMessages
        return PoeScorer.adjustConfidence(
            PatternMatch(
                patternType = patternType,
                confidence = confidence.coerceIn(0f, 1f),
                involvedMessageIds = allMessages.map { it.id }.distinct(),
                involvedSenderIds = allMessages.map { it.senderId }.distinct(),
                involvedPlatforms = allMessages.map { it.type }.distinct(),
                timeWindowStartMs = allMessages.minOf { it.timestamp },
                timeWindowEndMs = allMessages.maxOf { it.timestamp },
                evidenceSummary = "• Social media grooming detected: gift/parcel promises over ${groomingMessages.size} messages\n" +
                    "• Customs duty demand followed — ${customsMessages.size} related messages\n" +
                    "• ⚠ Real customs never calls individuals for duty payments.\n" +
                    "• This is a classic romance-to-extortion pipeline."
            ),
            context
        )
    }
}
