package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #6: Screen-Sharing App Scam
 *
 * Fake support calls → user installs AnyDesk/TeamViewer → scammer watches screen
 * → steals OTP/credentials.
 *
 * Detection: CALL with remote app keywords + OTP SMS arriving during/after the call.
 */
object ScreenSharingPattern : FraudPattern {

    override val patternType = PatternType.SCREEN_SHARING
    override val lookbackWindowMs = TemporalWindow.MINUTES_30
    override val requiredSources = setOf("CALL", "SMS")

    private val remoteAppKeywords = listOf(
        "anydesk", "teamviewer", "quicksupport", "screen share", "screen sharing",
        "remote access", "remote desktop", "ammyy admin", "ultraviewer",
        "download app", "install this app", "share your screen",
        "i will guide you", "let me see your screen"
    )

    private val otpKeywords = listOf("otp", "one time password", "verification code")

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" }

        for (call in suspiciousCalls) {
            val callContent = "${call.content} ${call.contentDownlink ?: ""}".lowercase()

            if (!remoteAppKeywords.any { callContent.contains(it) }) continue

            // Look for OTP SMS during or shortly after this call
            val otpSms = context.messagesOfType("SMS", call.timestamp)
                .filter { sms ->
                    sms.timestamp >= call.timestamp &&
                    sms.timestamp <= call.timestamp + lookbackWindowMs &&
                    otpKeywords.any { sms.content.lowercase().contains(it) }
                }

            var confidence = 0.60f  // Remote app mention alone is concerning
            if (otpSms.isNotEmpty()) confidence += 0.25f  // OTP during screen share = critical
            if (!call.isContact) confidence += 0.10f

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
                    evidenceSummary = "• Call instructs installing remote access app (AnyDesk/TeamViewer)\n" +
                        (if (otpSms.isNotEmpty()) "• ⚠ CRITICAL: ${otpSms.size} OTP SMS arrived during screen sharing!\n" else "") +
                        "• Scammer can see everything on your screen including OTPs and passwords.\n" +
                        "• No legitimate company asks you to install screen-sharing apps."
                ),
                context
            )
        }
        return null
    }
}
