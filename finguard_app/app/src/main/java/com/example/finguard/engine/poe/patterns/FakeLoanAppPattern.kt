package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #18: Fake Loan App Extortion
 *
 * Predatory loan apps that steal contacts and blackmail the user.
 * User installs sketchy app → app scrapes contacts → user takes micro-loan →
 * app operators blackmail with morphed photos.
 *
 * Detection: SMS/SOCIAL_MEDIA with harassment, profanity, and extortion
 * language ("morph", "defame", "send to contacts") from loan entities
 * escalating over days.
 */
object FakeLoanAppPattern : FraudPattern {

    override val patternType = PatternType.FAKE_LOAN_APP
    override val lookbackWindowMs = TemporalWindow.DAYS_7
    override val requiredSources = setOf("SMS", "SOCIAL_MEDIA")

    private val loanKeywords = listOf(
        "loan", "emi", "repay", "repayment", "outstanding",
        "overdue", "due amount", "pending amount", "pay back",
        "recovery", "collection", "defaulter", "cibil",
        "micro loan", "instant loan", "cash loan"
    )

    private val harassmentKeywords = listOf(
        "morph", "morphed", "defame", "defamation",
        "send to contacts", "share with contacts", "tell your family",
        "send to office", "tell your boss", "embarrass",
        "nude", "obscene", "viral", "social media post",
        "call your family", "inform relatives"
    )

    private val threatKeywords = listOf(
        "legal action", "police complaint", "fir", "court case",
        "arrest", "blacklist", "block your account",
        "last warning", "final notice", "consequences",
        "we have your contacts", "we have your photos",
        "we know your address"
    )

    private val profanityIndicators = listOf(
        "abuse", "threatening", "harass", "extort",
        "blackmail", "intimidate"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Phase 1: Find loan-related messages
        val loanMessages = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { msg ->
                val content = msg.content.lowercase()
                loanKeywords.any { content.contains(it) }
            }

        if (loanMessages.isEmpty()) return null

        // Phase 2: Find harassment messages
        val harassmentMessages = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { msg ->
                val content = msg.content.lowercase()
                harassmentKeywords.any { content.contains(it) } ||
                threatKeywords.any { content.contains(it) }
            }

        if (harassmentMessages.isEmpty()) return null  // Need both loan context + harassment

        // Phase 3: Check for escalation — are threats increasing?
        val threatCount = harassmentMessages.size
        val uniqueSenders = harassmentMessages.map { it.senderId }.distinct().size

        var confidence = 0.50f
        if (harassmentKeywords.any { kw -> harassmentMessages.any { it.content.lowercase().contains(kw) } }) {
            confidence += 0.20f  // "Morph photos" / "send to contacts" = extreme extortion
        }
        if (threatCount >= 3) confidence += 0.10f  // Sustained harassment
        if (uniqueSenders >= 2) confidence += 0.05f  // Multiple senders = organized operation
        if (loanMessages.any { !it.isContact }) confidence += 0.05f

        val daySpan = (harassmentMessages.maxOf { it.timestamp } - harassmentMessages.minOf { it.timestamp }) / TemporalWindow.DAYS_1
        if (daySpan >= 2) confidence += 0.05f  // Multi-day harassment

        val allMessages = (loanMessages + harassmentMessages).distinctBy { it.id }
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
                    append("• Fake loan app harassment detected: ${threatCount} threatening messages\n")
                    if (harassmentKeywords.any { kw -> harassmentMessages.any { it.content.lowercase().contains(kw) } }) {
                        append("• ⚠ CRITICAL: Threats to morph photos / contact your family\n")
                    }
                    if (uniqueSenders >= 2) append("• Multiple senders ($uniqueSenders) — organized harassment ring\n")
                    append("• File a complaint at cybercrime.gov.in or call 1930\n")
                    append("• RBI-registered lenders never threaten with morphed photos")
                }
            ),
            context
        )
    }
}
