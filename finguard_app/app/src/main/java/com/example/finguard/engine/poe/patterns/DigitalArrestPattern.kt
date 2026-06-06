package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #1: Digital Arrest Scam
 *
 * ## Scam Flow
 * Scammer impersonates CBI/Police/ED via voice/video call → claims user is
 * linked to money laundering → demands immediate transfer to a "safe account"
 * → user complies out of panic.
 *
 * ## Detection Strategy
 * Correlate: CALL from unknown sender + entity claim = law enforcement +
 * intent = SEND_MONEY or SHARE_BANK_DETAILS + high-pressure keywords in
 * call transcript ("safe account", "do not disconnect", "arrest warrant").
 *
 * ## Required Signals
 * - CALL with downlink containing authority impersonation keywords
 * - Intent: SEND_MONEY, SHARE_BANK_DETAILS, or SHARE_PERSONAL_INFO
 * - Sender NOT in contacts
 */
object DigitalArrestPattern : FraudPattern {

    override val patternType = PatternType.DIGITAL_ARREST
    override val lookbackWindowMs = TemporalWindow.HOURS_1
    override val requiredSources = setOf("CALL")

    private val authorityKeywords = listOf(
        "cbi", "police", "arrest", "warrant", "ed ", "enforcement directorate",
        "nia", "national investigation", "cyber cell", "cyber crime",
        "money laundering", "narcotics", "ncb", "fir", "court order",
        "supreme court", "high court", "ministry of home"
    )

    private val pressureKeywords = listOf(
        "safe account", "do not disconnect", "don't disconnect", "don't hang up",
        "do not tell anyone", "do not inform", "keep this confidential",
        "digital arrest", "under surveillance", "your account will be frozen",
        "legal action", "non-bailable", "immediate arrest"
    )

    private val moneyKeywords = listOf(
        "transfer", "send money", "wire", "bank details", "account number",
        "neft", "rtgs", "imps", "upi", "fund transfer"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Find suspicious/fraud CALL messages from unknown senders
        val suspiciousCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" && !it.isContact }

        for (call in suspiciousCalls) {
            val downlink = (call.contentDownlink ?: "").lowercase()
            val content = (call.content).lowercase()
            val combined = "$downlink $content"

            // Check for authority impersonation
            val authorityMatch = authorityKeywords.any { combined.contains(it) }
            if (!authorityMatch) continue

            // Check for pressure tactics
            val pressureMatch = pressureKeywords.any { combined.contains(it) }

            // Check for money demand
            val moneyMatch = moneyKeywords.any { combined.contains(it) }

            // Need at least authority + (pressure OR money demand)
            if (!pressureMatch && !moneyMatch) continue

            // Build evidence
            val matchedAuthority = authorityKeywords.filter { combined.contains(it) }
            val matchedPressure = pressureKeywords.filter { combined.contains(it) }
            val matchedMoney = moneyKeywords.filter { combined.contains(it) }

            // Compute raw confidence
            var confidence = 0.5f  // Base: authority impersonation detected
            if (pressureMatch) confidence += 0.15f
            if (moneyMatch) confidence += 0.15f
            if (matchedAuthority.size >= 2) confidence += 0.05f
            if (matchedPressure.size >= 2) confidence += 0.05f
            if (!call.isContact) confidence += 0.05f

            // Look for correlated SMS (OTP or bank alerts during the call)
            val correlatedSms = context.messagesOfType("SMS", call.timestamp - TemporalWindow.MINUTES_15)
                .filter { it.timestamp >= call.timestamp - TemporalWindow.MINUTES_15 &&
                          it.timestamp <= call.timestamp + TemporalWindow.MINUTES_30 }
                .filter { sms ->
                    val smsContent = sms.content.lowercase()
                    smsContent.contains("otp") || smsContent.contains("transaction") ||
                    smsContent.contains("debited") || smsContent.contains("transfer")
                }

            if (correlatedSms.isNotEmpty()) {
                confidence += 0.10f  // Banking activity during authority call = very suspicious
            }

            val allMessages = listOf(call) + correlatedSms
            val adjustedMatch = PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = allMessages.map { it.id },
                    involvedSenderIds = allMessages.map { it.senderId }.distinct(),
                    involvedPlatforms = allMessages.map { it.type }.distinct(),
                    timeWindowStartMs = allMessages.minOf { it.timestamp },
                    timeWindowEndMs = allMessages.maxOf { it.timestamp },
                    evidenceSummary = buildEvidence(matchedAuthority, matchedPressure, matchedMoney, correlatedSms.size)
                ),
                context
            )

            return adjustedMatch
        }

        return null
    }

    private fun buildEvidence(
        authority: List<String>, pressure: List<String>,
        money: List<String>, correlatedSmsCount: Int
    ): String {
        val parts = mutableListOf<String>()
        parts.add("Caller impersonates: ${authority.joinToString(", ")}")
        if (pressure.isNotEmpty()) parts.add("Pressure tactics: ${pressure.joinToString(", ")}")
        if (money.isNotEmpty()) parts.add("Money demand: ${money.joinToString(", ")}")
        if (correlatedSmsCount > 0) parts.add("⚠ $correlatedSmsCount banking SMS detected during call")
        parts.add("\n⛔ No legitimate law enforcement agency demands money transfers over phone calls.")
        return parts.joinToString("\n• ", prefix = "• ")
    }
}
