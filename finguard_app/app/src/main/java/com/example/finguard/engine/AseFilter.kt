package com.example.finguard.engine

import android.util.Patterns
import java.util.regex.Pattern

data class FilterResult(
    val isSuspicious: Boolean,
    val extractedUrls: List<String>,
    val matchedKeywords: List<String>
)

object AseFilter {

    // 1. Financial, Identity & Account Threats
    private val financialKeywords = listOf(
        "otp", "cvv", "card number", "account suspended", "verify",
        "urgent", "expire", "ssn", "social security", "password",
        "kyc", "card", "pancard", "aadhaar", "aadhar", "yono", "sbi"
    )

    // 2. Expanded Indian Government / Legal Authorities
    private val legalKeywords = listOf(
        "lawsuit", "police", "arrest", "warrant", "irs", "tax fraud", "court",
        "cbi", "trai", "fir", "customs", "ncb", "fedex parcel", "blue dart",
        // 2026 Updated Indian Legal & Enforcement Agencies
        "ed", "enforcement directorate", "income tax", "it department",
        "dot", "department of telecommunications", "cyber cell", "cyber crime",
        "mha", "ministry of home affairs", "court notice", "summons", "supreme court",
        "high court", "nia", "national investigation agency", "digilocker"
    )

    // 3. Tech Support & Device Takeover
    private val techScamKeywords = listOf(
        "anydesk", "teamviewer", "remote", "virus", "hacked", "microsoft support",
        "apple support", "gift card", "apk", "quicksupport", "5g upgrade", "sim block"
    )

    // 4. Regional, Lotteries & Indian Task Scams
    private val indianScamKeywords = listOf(
        "bijli bill", "electricity bill", "power disconnect", "update tonight",
        "kbc", "kaun banega crorepati", "lottery", "prize money",
        "part time job", "wfh", "youtube like", "telegram task", "ghar bethe",
        "link par click", "band ho jayega", "jio tower"
    )

    // 5. Explicit Money & Currency Synonyms
    private val moneyKeywords = listOf(
        "money", "fund", "funds", "credit", "credited", "balance", "coins",
        "rupees", "rupee", "rs", "inr", "refund"
    )

    // 6. Explicit Transaction & Payment Synonyms
    private val transactionKeywords = listOf(
        "transaction", "transfer", "transferred", "debit", "debited", "upi",
        "upi pin", "payment", "pay", "paid", "remittance", "wallet", "gpay",
        "phonepe", "paytm"
    )

    // Combine everything into a single lowercased list
    private val allKeywords = (
            financialKeywords + legalKeywords + techScamKeywords +
                    indianScamKeywords + moneyKeywords + transactionKeywords
            ).map { it.lowercase() }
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
