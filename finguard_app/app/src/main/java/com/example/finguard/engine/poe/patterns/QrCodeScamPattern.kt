package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #7: QR Code "Receive Money" Scam
 *
 * Scammer sends QR code on chat claiming user will receive money → user scans →
 * enters UPI PIN → money is deducted.
 *
 * Detection: SOCIAL_MEDIA/SMS with "scan to receive"/"cashback" + QR mention.
 */
object QrCodeScamPattern : FraudPattern {

    override val patternType = PatternType.QR_CODE_SCAM
    override val lookbackWindowMs = TemporalWindow.MINUTES_15
    override val requiredSources = setOf("SMS", "SOCIAL_MEDIA")

    private val qrKeywords = listOf(
        "qr code", "scan this", "scan to receive", "scan and receive",
        "scan karo", "scan karke", "cashback", "scan to get money",
        "scan for payment", "scan for refund"
    )

    private val receiveMoneyKeywords = listOf(
        "receive money", "receive payment", "paise milenge", "paisa aayega",
        "amount will be credited", "you will get", "cashback milega"
    )

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        val recentMessages = context.flaggedMessagesSince(sinceMs)
            .filter { it.type == "SMS" || it.type == "SOCIAL_MEDIA" }

        for (msg in recentMessages) {
            val content = msg.content.lowercase()

            val hasQrMention = qrKeywords.any { content.contains(it) }
            val hasReceiveClaim = receiveMoneyKeywords.any { content.contains(it) }

            if (!hasQrMention) continue

            var confidence = 0.50f
            if (hasReceiveClaim) confidence += 0.25f  // "Receive money via QR" is always a scam
            if (!msg.isContact) confidence += 0.10f

            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = listOf(msg.id),
                    involvedSenderIds = listOf(msg.senderId),
                    involvedPlatforms = listOf(msg.type),
                    timeWindowStartMs = msg.timestamp,
                    timeWindowEndMs = msg.timestamp,
                    evidenceSummary = "• Message claims you can receive money by scanning a QR code\n" +
                        "• ⚠ QR codes are ONLY for SENDING money, NEVER for receiving.\n" +
                        "• Scanning and entering UPI PIN will DEDUCT money from your account."
                ),
                context
            )
        }
        return null
    }
}
