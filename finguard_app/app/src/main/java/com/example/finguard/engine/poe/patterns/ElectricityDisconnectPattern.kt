package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #3: Electricity Disconnection Scam
 *
 * SMS warning about power cut → user calls provided number → scammer
 * instructs to download remote access app or pay a "test" fee.
 *
 * Detection: SMS with electricity keywords + CALL to the number from SMS +
 * remote app or payment intent in call.
 */
object ElectricityDisconnectPattern : FraudPattern {

    override val patternType = PatternType.ELECTRICITY_DISCONNECT
    override val lookbackWindowMs = TemporalWindow.HOURS_1
    override val requiredSources = setOf("SMS", "CALL")

    private val electricityKeywords = listOf(
        "bijli", "electricity", "power", "bill", "disconnect", "meter",
        "electric board", "power supply", "bill due", "bill overdue",
        "power cut", "supply disconnected", "EB office"
    )

    private val remoteAppKeywords = listOf(
        "anydesk", "teamviewer", "quicksupport", "remote", "screen share",
        "download app", "install app"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val suspiciousSms = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" }

        for (sms in suspiciousSms) {
            val content = sms.content.lowercase()
            if (!electricityKeywords.any { content.contains(it) }) continue

            // Look for outbound CALL after receiving this SMS
            val followupCalls = context.messagesOfType("CALL", sms.timestamp)
                .filter { call ->
                    call.timestamp > sms.timestamp &&
                    call.timestamp <= sms.timestamp + lookbackWindowMs
                }

            if (followupCalls.isEmpty()) continue

            // Check call content for remote app or payment instructions
            val dangerousCalls = followupCalls.filter { call ->
                val callContent = "${call.content} ${call.contentDownlink ?: ""}".lowercase()
                remoteAppKeywords.any { callContent.contains(it) } ||
                callContent.contains("pay") || callContent.contains("fee") ||
                callContent.contains("rupees") || callContent.contains("upi")
            }

            var confidence = 0.50f
            if (dangerousCalls.isNotEmpty()) confidence += 0.20f
            if (!sms.isContact) confidence += 0.10f
            if (followupCalls.any { !it.isContact }) confidence += 0.05f

            val allMessages = listOf(sms) + followupCalls
            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = allMessages.map { it.id },
                    involvedSenderIds = allMessages.map { it.senderId }.distinct(),
                    involvedPlatforms = allMessages.map { it.type }.distinct(),
                    timeWindowStartMs = allMessages.minOf { it.timestamp },
                    timeWindowEndMs = allMessages.maxOf { it.timestamp },
                    evidenceSummary = "• Electricity disconnection threat SMS received\n" +
                        "• User called the number from the SMS\n" +
                        (if (dangerousCalls.isNotEmpty()) "• ⚠ Remote access or payment instructions detected in call\n" else "") +
                        "• Electricity boards never ask you to download apps or pay via phone."
                ),
                context
            )
        }
        return null
    }
}
