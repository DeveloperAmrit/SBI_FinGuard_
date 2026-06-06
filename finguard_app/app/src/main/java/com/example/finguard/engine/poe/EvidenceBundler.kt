package com.example.finguard.engine.poe

import android.util.Log
import java.security.MessageDigest

/**
 * Bundles pattern evidence for two purposes:
 *
 * 1. **Notification / Dashboard display** — human-readable summary
 * 2. **Cloud escalation** — anonymized evidence prompt for Gemini Flash-Lite
 *
 * ## Privacy (Cloud Path)
 * When building a cloud prompt, the bundler:
 *  - Hashes sender IDs with SHA-256 (one-way, irreversible)
 *  - Strips all raw message content (only intents/entities/keywords remain)
 *  - Replaces timestamps with relative offsets ("T+0", "T+5m")
 *  - Never includes phone numbers, emails, or profile handles
 *
 * The cloud model receives ONLY: pattern type, anonymized signals,
 * temporal gaps, intent labels, entity labels, and platform types.
 */
object EvidenceBundler {

    private const val TAG = "EvidenceBundler"

    /**
     * Build a human-readable evidence summary for notification / dashboard.
     */
    fun buildHumanSummary(match: PatternMatch): String {
        val sb = StringBuilder()
        sb.append("⚠️ ${match.patternType.displayName} detected\n\n")

        // Sender info
        val senderCount = match.involvedSenderIds.size
        if (senderCount == 1) {
            sb.append("• From: ${maskSenderId(match.involvedSenderIds.first())}\n")
        } else {
            sb.append("• Involving $senderCount senders\n")
        }

        // Platform info
        sb.append("• Platforms: ${match.involvedPlatforms.joinToString(", ")}\n")

        // Time span
        val spanMinutes = (match.timeWindowEndMs - match.timeWindowStartMs) / (60 * 1000)
        val timeDesc = when {
            spanMinutes < 1   -> "just now"
            spanMinutes < 60  -> "over ${spanMinutes}m"
            spanMinutes < 1440 -> "over ${spanMinutes / 60}h"
            else -> "over ${spanMinutes / 1440} days"
        }
        sb.append("• Time span: $timeDesc\n")

        // Message count
        sb.append("• ${match.involvedMessageIds.size} correlated messages\n")

        // Confidence
        val confidencePercent = (match.confidence * 100).toInt()
        sb.append("• Confidence: $confidencePercent%\n")

        // Pattern-specific evidence
        sb.append("\n${match.evidenceSummary}")

        return sb.toString()
    }

    /**
     * Build an anonymized prompt for cloud escalation to Gemini Flash-Lite.
     *
     * This prompt contains NO raw message text, NO phone numbers, NO emails.
     * Only structured pattern signals are included.
     */
    fun buildCloudPrompt(match: PatternMatch, matchedKeywords: List<String> = emptyList()): String {
        val baseTimeMs = match.timeWindowStartMs

        // Anonymize sender IDs
        val anonSenders = match.involvedSenderIds.mapIndexed { idx, _ ->
            "sender_${idx + 1}"
        }

        return """
You are a fraud pattern analyst for an Indian banking security system.
Analyze this evidence bundle and respond with ONLY a JSON object.

Pattern Type: ${match.patternType.name}
Pattern Name: ${match.patternType.displayName}
On-Device Confidence: ${match.confidence}
Number of Correlated Messages: ${match.involvedMessageIds.size}
Senders Involved: ${anonSenders.size} (${anonSenders.joinToString(", ")})
Platforms: ${match.involvedPlatforms.joinToString(", ")}
Time Span: ${formatRelativeTimeSpan(match.timeWindowStartMs, match.timeWindowEndMs)}
Matched Signals: ${matchedKeywords.joinToString(", ").ifEmpty { "N/A" }}
Evidence Summary: ${match.evidenceSummary}

Respond with exactly this JSON (no other text):
{"verdict": "<FRAUD|SAFE|UNCERTAIN>", "reasoning": "<one sentence>", "adjusted_confidence": <0.0-1.0>}

Verdict guide:
- FRAUD: Evidence strongly suggests an active social engineering attack
- SAFE: Evidence is coincidental or matches legitimate behavior
- UNCERTAIN: Cannot determine with available signals
        """.trimIndent()
    }

    /**
     * Mask a sender ID for display: "+919876543210" → "+91****3210"
     */
    private fun maskSenderId(senderId: String): String {
        return when {
            senderId.length > 6 && senderId.startsWith("+") -> {
                val prefix = senderId.take(3)
                val suffix = senderId.takeLast(4)
                "$prefix****$suffix"
            }
            senderId.contains("@") -> {
                val parts = senderId.split("@")
                val name = parts[0]
                val masked = if (name.length > 2) "${name.take(2)}***" else "***"
                "$masked@${parts.getOrElse(1) { "***" }}"
            }
            else -> "${senderId.take(4)}****"
        }
    }

    /**
     * Hash a sender ID for cloud anonymization (SHA-256, truncated).
     */
    fun hashSenderId(senderId: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(senderId.toByteArray())
        return hash.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Format time span as human-readable relative description.
     */
    private fun formatRelativeTimeSpan(startMs: Long, endMs: Long): String {
        val spanMs = endMs - startMs
        val minutes = spanMs / (60 * 1000)
        return when {
            minutes < 1    -> "<1 minute"
            minutes < 60   -> "$minutes minutes"
            minutes < 1440 -> "${minutes / 60} hours ${minutes % 60} minutes"
            else           -> "${minutes / 1440} days"
        }
    }
}
