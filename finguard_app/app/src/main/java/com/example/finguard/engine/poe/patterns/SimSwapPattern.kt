package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #10: SIM Swap Authorization
 *
 * Scammer poses as telecom provider → convinces user to forward a specific
 * SMS code to the telecom shortcode → scammer provisions the user's number
 * on a new device.
 *
 * Detection: CALL from unknown number + SMS containing porting/eSIM strings
 * directed to telecom shortcodes (121, 1900, etc.) within a tight window.
 */
object SimSwapPattern : FraudPattern {

    override val patternType = PatternType.SIM_SWAP
    override val lookbackWindowMs = TemporalWindow.MINUTES_15
    override val requiredSources = setOf("CALL", "SMS")

    private val telecomKeywords = listOf(
        "sim", "esim", "port", "porting", "sim swap", "sim change",
        "sim upgrade", "new sim", "activate sim", "sim replacement",
        "mobile number portability", "mnp", "transfer number",
        "telecom", "airtel", "jio", "vi ", "vodafone", "bsnl"
    )

    private val telecomShortcodes = listOf(
        "121", "1900", "1901", "198", "155223", "155220",
        "1800", "199", "1925", "59059"  // Common Indian telecom shortcodes
    )

    private val portingStrings = listOf(
        "port", "upc", "unique porting code", "mnp",
        "authorization code", "activation code", "forward this",
        "send this code", "reply with", "sms to"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Step 1: Find calls with telecom impersonation keywords
        val telecomCalls = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "CALL" && !it.isContact }
            .filter { call ->
                val content = "${call.content} ${call.contentDownlink ?: ""}".lowercase()
                telecomKeywords.any { content.contains(it) }
            }

        if (telecomCalls.isEmpty()) return null

        for (call in telecomCalls) {
            // Step 2: Check for SMS to telecom shortcodes during/after the call
            val suspiciousSms = context.messagesOfType("SMS", call.timestamp - TemporalWindow.MINUTES_10)
                .filter { sms ->
                    sms.timestamp >= call.timestamp - TemporalWindow.MINUTES_10 &&
                    sms.timestamp <= call.timestamp + lookbackWindowMs
                }
                .filter { sms ->
                    val content = sms.content.lowercase()
                    // SMS contains porting-related strings
                    val hasPortingContent = portingStrings.any { content.contains(it) }
                    // SMS is directed to a telecom shortcode
                    val isToShortcode = telecomShortcodes.any { sms.senderId.contains(it) }
                    hasPortingContent || isToShortcode
                }

            // Step 3: Also check for incoming SMS that look like porting codes
            val portingCodeSms = context.messagesOfType("SMS", call.timestamp)
                .filter { sms ->
                    sms.timestamp >= call.timestamp &&
                    sms.timestamp <= call.timestamp + lookbackWindowMs
                }
                .filter { sms ->
                    val content = sms.content.lowercase()
                    (content.contains("porting") || content.contains("upc") ||
                     content.contains("authorization") || content.contains("esim")) &&
                    telecomShortcodes.any { sms.senderId.contains(it) }
                }

            val correlatedSms = (suspiciousSms + portingCodeSms).distinctBy { it.id }

            var confidence = 0.55f
            if (correlatedSms.isNotEmpty()) confidence += 0.25f  // SMS activity during telecom call = very dangerous
            if (!call.isContact) confidence += 0.10f

            // If call mentions instructions to forward/send SMS codes, boost further
            val callContent = "${call.content} ${call.contentDownlink ?: ""}".lowercase()
            if (callContent.contains("forward") || callContent.contains("send this code") ||
                callContent.contains("reply")) {
                confidence += 0.10f
            }

            if (confidence < 0.55f) continue

            val allMessages = listOf(call) + correlatedSms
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
                        append("• Call from unknown number impersonating telecom provider\n")
                        if (correlatedSms.isNotEmpty()) append("• ⚠ CRITICAL: SIM porting/eSIM SMS activity detected during call!\n")
                        append("• Caller may be attempting to transfer your phone number to a new SIM\n")
                        append("• Once completed, scammer receives all your OTPs and bank alerts\n")
                        append("• Never share porting codes or forward SMS to shortcodes on someone's instruction")
                    }
                ),
                context
            )
        }
        return null
    }
}
