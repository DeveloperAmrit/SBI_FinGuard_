package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #17: Vishing (Voice Phishing)
 *
 * Direct phone manipulation to extract credentials under the guise of bank security.
 * Scammer calls as bank official → creates fake emergency → asks for OTP.
 *
 * Detection: CALL with "share OTP"/"SBI calling"/"verify details" spoken by
 * the remote party + OTP SMS arriving precisely during the conversation.
 */
object VishingPattern : FraudPattern {

    override val patternType = PatternType.VISHING
    override val lookbackWindowMs = TemporalWindow.MINUTES_10
    override val requiredSources = setOf("CALL", "SMS")

    private val bankImpersonationKeywords = listOf(
        "sbi", "state bank", "bank manager", "bank officer",
        "calling from bank", "calling from sbi", "branch manager",
        "relationship manager", "from the bank", "bank headquarters",
        "reserve bank", "rbi"
    )

    private val otpExtractionKeywords = listOf(
        "share otp", "tell me otp", "otp number", "read otp",
        "share the code", "verification code", "tell me the code",
        "confirm otp", "otp sent to you", "otp received",
        "do not share otp", "share your otp", "batao otp",
        "otp bolo", "code batao"
    )

    private val emergencyKeywords = listOf(
        "card blocked", "account blocked", "suspicious transaction",
        "unauthorized transaction", "verify your identity",
        "security alert", "fraud alert", "under review",
        "will be frozen", "will be suspended"
    )

    private val otpSmsKeywords = listOf("otp", "one time password", "verification code")

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" }

        for (call in suspiciousCalls) {
            val downlink = (call.contentDownlink ?: "").lowercase()
            val combined = "${call.content} $downlink".lowercase()

            // Remote party must impersonate a bank
            val bankImpersonation = bankImpersonationKeywords.any { combined.contains(it) }

            // Remote party must request OTP or credentials
            val otpExtraction = otpExtractionKeywords.any { combined.contains(it) }

            if (!bankImpersonation && !otpExtraction) continue
            if (!bankImpersonation && !emergencyKeywords.any { combined.contains(it) }) continue

            // Check for OTP SMS arriving during or just after the call
            val otpSms = context.messagesOfType("SMS", call.timestamp)
                .filter { sms ->
                    sms.timestamp >= call.timestamp &&
                    sms.timestamp <= call.timestamp + lookbackWindowMs &&
                    otpSmsKeywords.any { sms.content.lowercase().contains(it) }
                }

            var confidence = 0.50f
            if (bankImpersonation) confidence += 0.10f
            if (otpExtraction) confidence += 0.15f
            if (emergencyKeywords.any { combined.contains(it) }) confidence += 0.10f
            if (otpSms.isNotEmpty()) confidence += 0.20f  // OTP during vishing call = CRITICAL
            if (!call.isContact) confidence += 0.05f

            val allMessages = listOf(call) + otpSms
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
                        if (bankImpersonation) append("• Caller impersonates bank official\n")
                        if (otpExtraction) append("• ⚠ Caller is asking for OTP or verification code\n")
                        if (otpSms.isNotEmpty()) append("• ⚠ CRITICAL: Bank OTP arrived DURING this call — do NOT share it!\n")
                        if (emergencyKeywords.any { combined.contains(it) }) append("• Fake emergency created to panic you\n")
                        append("• Banks NEVER call and ask for OTP, PIN, or passwords\n")
                        append("• Hang up and call the number on the back of your card")
                    }
                ),
                context
            )
        }
        return null
    }
}
