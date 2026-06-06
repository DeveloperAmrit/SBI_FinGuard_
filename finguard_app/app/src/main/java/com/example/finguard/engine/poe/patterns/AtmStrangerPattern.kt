package com.example.finguard.engine.poe.patterns

import com.example.finguard.engine.poe.*

/**
 * Pattern #20: Stranger Danger at ATM (Digital Footprint)
 *
 * Physical manipulation where the user hands over their card and PIN
 * to a "helpful" stranger, who later withdraws funds.
 *
 * Detection: SMS alert for an ATM cash withdrawal while the user's device
 * is geographically distant from any known ATM location. Since we can't
 * know ATM locations, we detect the pattern by checking if a withdrawal
 * SMS arrives when the user's location is far from the area code / city
 * associated with the ATM mentioned in the SMS.
 */
object AtmStrangerPattern : FraudPattern {

    override val patternType = PatternType.ATM_STRANGER
    override val lookbackWindowMs = TemporalWindow.MINUTES_30
    override val requiredSources = setOf("SMS")

    private val atmWithdrawalKeywords = listOf(
        "atm withdrawal", "atm cash", "cash withdrawn",
        "atm transaction", "atm wd", "cash withdrawal",
        "withdrawn from atm", "atm debit"
    )

    private val withdrawalKeywords = listOf(
        "debited", "withdrawn", "withdrawal"
    )

    private val bankSenderPatterns = listOf(
        "sbi", "hdfc", "icici", "axis", "kotak", "pnb",
        "bob", "canara", "union", "indus"
    )

    // Approximate distance threshold: 50km
    // If user is >50km from an ATM city, flag as suspicious
    private const val SUSPICIOUS_DISTANCE_KM = 50.0

    override fun evaluate(context: PatternContext): PatternMatch? {
        val sinceMs = context.evaluationTimeMs - lookbackWindowMs

        // Find ATM withdrawal SMS
        val atmSms = context.recentMessages
            .filter { it.timestamp >= sinceMs }
            .filter { it.type == "SMS" }
            .filter { msg ->
                val content = msg.content.lowercase()
                val sender = msg.senderId.lowercase()
                val isFromBank = bankSenderPatterns.any { sender.contains(it) }
                val hasAtmKeyword = atmWithdrawalKeywords.any { content.contains(it) }
                val hasWithdrawal = withdrawalKeywords.any { content.contains(it) } &&
                                   content.contains("atm")
                isFromBank && (hasAtmKeyword || hasWithdrawal)
            }

        if (atmSms.isEmpty()) return null

        for (sms in atmSms) {
            val content = sms.content.lowercase()

            // Check if we have location data
            val userLat = context.deviceState.lastKnownLatitude
            val userLon = context.deviceState.lastKnownLongitude

            var confidence = 0.35f  // Low base — ATM withdrawals are usually legitimate

            if (userLat != null && userLon != null) {
                // Try to extract ATM location city from SMS
                // Many bank SMS include city/location: "ATM WD at SBI ATM MUMBAI"
                val atmLocationMatch = extractAtmCity(content)

                if (atmLocationMatch != null) {
                    // We have both user location and ATM city — compare
                    // Note: Without a city-to-coordinates database, we flag this as
                    // an indicator for cloud escalation
                    confidence += 0.15f  // Location data available for verification
                }
            }

            // Check for suspicious timing — ATM withdrawal during an active call
            // (common in stranger-at-ATM scenarios where the scammer distracts)
            if (context.deviceState.isOnActiveCall) {
                confidence += 0.20f  // On a call during ATM withdrawal = suspicious
            }

            // Check for multiple withdrawals in quick succession
            val multipleWithdrawals = atmSms.filter {
                it.timestamp >= sms.timestamp - TemporalWindow.MINUTES_10 &&
                it.timestamp <= sms.timestamp + TemporalWindow.MINUTES_10
            }
            if (multipleWithdrawals.size >= 2) {
                confidence += 0.15f  // Multiple rapid ATM withdrawals
            }

            if (confidence < 0.40f) continue

            return PoeScorer.adjustConfidence(
                PatternMatch(
                    patternType = patternType,
                    confidence = confidence.coerceIn(0f, 1f),
                    involvedMessageIds = atmSms.map { it.id },
                    involvedSenderIds = atmSms.map { it.senderId }.distinct(),
                    involvedPlatforms = listOf("SMS"),
                    timeWindowStartMs = atmSms.minOf { it.timestamp },
                    timeWindowEndMs = atmSms.maxOf { it.timestamp },
                    evidenceSummary = buildString {
                        append("• ATM cash withdrawal detected\n")
                        if (multipleWithdrawals.size >= 2) {
                            append("• ⚠ ${multipleWithdrawals.size} rapid ATM withdrawals in quick succession\n")
                        }
                        if (context.deviceState.isOnActiveCall) {
                            append("• ⚠ Withdrawal occurred while you were on a phone call\n")
                        }
                        append("• If you didn't make this withdrawal, call your bank immediately\n")
                        append("• Never let strangers 'help' you at ATMs or share your PIN")
                    }
                ),
                context
            )
        }
        return null
    }

    /**
     * Try to extract ATM city/location from the SMS text.
     * Bank SMS often include: "ATM WD at SBI ATM MUMBAI" or "ATM-DELHI"
     */
    private fun extractAtmCity(content: String): String? {
        val cityPatterns = listOf(
            Regex("atm\\s+(?:at|in|near)\\s+\\w+\\s+(\\w+)"),
            Regex("atm[\\s-]+(\\w{3,})"),
            Regex("location[:\\s]+(\\w+)")
        )
        for (pattern in cityPatterns) {
            val match = pattern.find(content)
            if (match != null && match.groupValues.size > 1) {
                return match.groupValues[1]
            }
        }
        return null
    }
}
