package com.example.finguard.engine

import android.util.Patterns
import java.util.regex.Pattern

data class FilterResult(
    val isSuspicious: Boolean,
    val extractedUrls: List<String>,
    val matchedKeywords: List<String>
)

object AseFilter {
    
    // Hardcoded dictionaries (In production, replace with local Room DB or downloaded JSON)
    private val financialKeywords = listOf(
        "otp", "cvv", "card number", "bank", "account suspended", "verify", 
        "urgent", "expire", "ssn", "social security", "pin", "password"
    )
    
    private val legalKeywords = listOf(
        "lawsuit", "police", "arrest", "warrant", "irs", "tax fraud", "court"
    )

    private val techScamKeywords = listOf(
        "anydesk", "teamviewer", "remote", "virus", "hacked", "microsoft support", 
        "apple support", "refund", "gift card", "apk"
    )
    
    private val allKeywords = (financialKeywords + legalKeywords + techScamKeywords).map { it.lowercase() }

    fun analyze(content: String): FilterResult {
        val lowerContent = content.lowercase()
        
        // 1. Keyword Matching
        val matched = allKeywords.filter { lowerContent.contains(it) }
        
        // 2. URL Extraction
        val extractedUrls = mutableListOf<String>()
        val urlMatcher = Patterns.WEB_URL.matcher(content)
        while (urlMatcher.find()) {
            extractedUrls.add(urlMatcher.group())
        }

        // 3. Suspicious Determination
        // If there are ANY URLs, or if it matched ANY high-risk keywords, flag as Suspicious.
        val isSuspicious = extractedUrls.isNotEmpty() || matched.isNotEmpty()

        return FilterResult(
            isSuspicious = isSuspicious,
            extractedUrls = extractedUrls,
            matchedKeywords = matched
        )
    }
}
