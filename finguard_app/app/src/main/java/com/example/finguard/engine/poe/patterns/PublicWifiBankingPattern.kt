package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #11: Public WiFi Banking
 *
 * User logs into banking portals on compromised, unencrypted public networks,
 * allowing session hijacking.
 *
 * Detection: DeviceState.isOnPublicWifi == true + banking SMS (OTP/transaction)
 * arriving, indicating the user is performing banking operations on an unsafe network.
 */
object PublicWifiBankingPattern : FraudPattern {

    override val patternType = PatternType.PUBLIC_WIFI_BANKING
    override val lookbackWindowMs = TemporalWindow.MINUTES_15
    override val requiredSources = setOf("SMS")

    private val bankingIndicatorKeywords = listOf(
        "otp", "one time password", "transaction", "transfer",
        "debited", "credited", "neft", "rtgs", "imps",
        "upi", "net banking", "login", "verification code",
        "your account", "a/c", "acct"
    )

    private val bankSenderPatterns = listOf(
        "sbi", "hdfc", "icici", "axis", "kotak", "pnb",
        "bob", "canara", "union", "indus", "yes bank",
        "rbl", "federal", "idbi", "bandhan"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        // This pattern is ONLY relevant when on public WiFi
        if (!context.deviceState.isOnPublicWifi) return null

        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Find banking-related SMS in the recent window
        val bankingSms = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SMS" }
            .filter { msg ->
                val content = msg.content.lowercase()
                val sender = msg.senderId.lowercase()

                // Must be from a bank-like sender OR contain banking keywords
                val isFromBank = bankSenderPatterns.any { sender.contains(it) }
                val hasBankingContent = bankingIndicatorKeywords.any { content.contains(it) }

                isFromBank && hasBankingContent
            }

        if (bankingSms.isEmpty()) return null

        // Banking activity on public WiFi is inherently risky
        var confidence = 0.55f
        if (bankingSms.any { it.content.lowercase().contains("otp") }) {
            confidence += 0.20f  // OTP on public WiFi = active login on unsafe network
        }
        if (bankingSms.size >= 2) confidence += 0.10f  // Multiple banking SMS = active session

        return PoeScorer.adjustConfidence(
            PatternMatch(
                patternType = patternType,
                confidence = confidence.coerceIn(0f, 1f),
                involvedMessageIds = bankingSms.map { it.id },
                involvedSenderIds = bankingSms.map { it.senderId }.distinct(),
                involvedPlatforms = listOf("SMS"),
                timeWindowStartMs = bankingSms.minOf { it.timestamp },
                timeWindowEndMs = bankingSms.maxOf { it.timestamp },
                evidenceSummary = buildString {
                    append("• ⚠ Banking activity detected while connected to PUBLIC (open) WiFi\n")
                    append("• ${bankingSms.size} banking SMS received on this unsecured network\n")
                    if (bankingSms.any { it.content.lowercase().contains("otp") }) {
                        append("• ⚠ CRITICAL: Bank OTP received — you may be logging in on an interceptable connection\n")
                    }
                    append("• Attackers on the same WiFi can intercept your session and credentials\n")
                    append("• Switch to mobile data or a trusted encrypted WiFi before banking")
                }
            ),
            context
        )
    }
}
