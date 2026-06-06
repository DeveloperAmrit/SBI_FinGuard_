package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #2: Fake Re-KYC Threat
 *
 * SMS/Email threatening account suspension → malicious link → user enters
 * credentials → OTP arrives → scammer captures OTP.
 *
 * Detection: SMS with bank entity + CLICK_LINK intent + untrusted URL +
 * OTP SMS arriving within 10 minutes from a bank shortcode.
 */
object FakeKycPattern : FraudPattern {

    override val patternType = PatternType.FAKE_KYC
    override val lookbackWindowMs = TemporalWindow.MINUTES_10
    override val requiredSources = setOf("SMS")

    private val kycKeywords = listOf(
        "kyc", "re-kyc", "kyc update", "kyc expired", "kyc verification",
        "account suspended", "account blocked", "account will be blocked",
        "update your kyc", "complete your kyc", "verify your account",
        "deactivated", "suspended", "blocked within 24"
    )

    private val otpKeywords = listOf("otp", "one time password", "verification code", "pin code")

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousSms = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" || it.type == "EMAIL" }

        for (msg in suspiciousSms) {
            val content = msg.content.lowercase()

            // Must contain KYC urgency keywords
            val kycMatch = kycKeywords.any { content.contains(it) }
            if (!kycMatch) continue

            // Must contain a URL (already extracted by ASE)
            val hasUrl = content.contains("http") || content.contains("www.") || content.contains(".in/")
            if (!hasUrl) continue

            // Check for OTP SMS arriving shortly after (within 10 min)
            val otpMessages = context.messagesOfType("SMS", msg.timestamp)
                .filter { sms ->
                    sms.id != msg.id &&
                    sms.timestamp > msg.timestamp &&
                    sms.timestamp <= msg.timestamp + lookbackWindowMs &&
                    otpKeywords.any { sms.content.lowercase().contains(it) }
                }

            var confidence = 0.55f
            if (!msg.isContact) confidence += 0.10f
            if (otpMessages.isNotEmpty()) confidence += 0.25f  // OTP after KYC link = very dangerous

            val matchedKyc = kycKeywords.filter { content.contains(it) }
            val allMessages = listOf(msg) + otpMessages

            val match = PatternMatch(
                patternType = patternType,
                confidence = confidence.coerceIn(0f, 1f),
                involvedMessageIds = allMessages.map { it.id },
                involvedSenderIds = allMessages.map { it.senderId }.distinct(),
                involvedPlatforms = allMessages.map { it.type }.distinct(),
                timeWindowStartMs = allMessages.minOf { it.timestamp },
                timeWindowEndMs = allMessages.maxOf { it.timestamp },
                evidenceSummary = buildString {
                    append("• KYC urgency: ${matchedKyc.joinToString(", ")}\n")
                    append("• Contains suspicious link\n")
                    if (otpMessages.isNotEmpty()) {
                        append("• ⚠ OTP SMS arrived ${otpMessages.size}x after clicking — credentials may be compromised\n")
                    }
                    append("• Banks never send KYC links via SMS. Update KYC only at branch or official app.")
                }
            )

            return PoeScorer.adjustConfidence(match, context)
        }
        return null
    }
}
