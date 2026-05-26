package com.example.finguard.engine

import java.util.regex.Pattern

object MessageAnalyzer {

    // Regex to match typical URLs
    private val URL_PATTERN = Pattern.compile(
        "(?:(?:https?|ftp)://)?[\\w/\\-?=%.]+\\.[a-zA-Z]{2,4}(?:/[\\w/\\-?=%.]+)?",
        Pattern.CASE_INSENSITIVE
    )

    private val FINANCIAL_TERMS = listOf(
        "pay", "account", "card", "payment", "bank", "money", "upi", "kyc", "transfer", "debited", "credited", "winner", "prize"
    )

    private val LEGAL_TERMS = listOf(
        "police", "cbi", "fbi", "arrest", "court", "judge", "warrant", "fine", "penalty"
    )

    private val SOCIAL_ENGINEERING_TERMS = listOf(
        "job", "sim card", "insurance", "hacked", "blocked", "urgent", "locked", "expire", "action required"
    )

    data class AnalysisResult(
        val isSuspicious: Boolean,
        val matchedKeywords: List<String>,
        val containsUrl: Boolean
    )

    fun analyzeMessage(message: String): AnalysisResult {
        val lowerCaseMessage = message.lowercase()
        val matchedWords = mutableListOf<String>()

        // 1. Check for URLs
        val containsUrl = URL_PATTERN.matcher(message).find()
        if (containsUrl) {
            matchedWords.add("URL_DETECTED")
        }

        // 2. Check Financial Terms
        FINANCIAL_TERMS.forEach { term ->
            if (lowerCaseMessage.contains(term)) {
                matchedWords.add(term)
            }
        }

        // 3. Check Legal Terms
        LEGAL_TERMS.forEach { term ->
            if (lowerCaseMessage.contains(term)) {
                matchedWords.add(term)
            }
        }

        // 4. Check Social Engineering Terms
        SOCIAL_ENGINEERING_TERMS.forEach { term ->
            if (lowerCaseMessage.contains(term)) {
                matchedWords.add(term)
            }
        }

        // Heuristic: If it has a URL OR it contains any of the suspicious terms, we flag it.
        // You can tweak this logic (e.g. require URL + term, or multiple terms).
        // For simplicity now, if any list matched, it's flagged.
        val isSuspicious = matchedWords.isNotEmpty()

        return AnalysisResult(
            isSuspicious = isSuspicious,
            matchedKeywords = matchedWords,
            containsUrl = containsUrl
        )
    }
}

