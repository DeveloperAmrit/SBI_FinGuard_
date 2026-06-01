package com.example.finguard.engine.policy

data class PolicyEngineInput(
    val text: String,
    val type: String,
    val platform: String?,
    val sender: SenderInfo,
    val url: UrlInfo
)

data class SenderInfo(
    val number: String,
    val name: String?,
    val isContact: Boolean,
    val isKnownFraud: Boolean
)

data class UrlInfo(
    val exists: Boolean,
    val trusted: Boolean,
    val scanResult: String
)

enum class PolicyEngineResult {
    /** Deterministic rule fired — certain fraud, no ambiguity. */
    HIGH_CONFIDENCE_FRAUD,
    /** AI scorer flagged the message as suspicious (score ≥ 0.40). */
    AI_SUSPICIOUS,
    /** AI scorer found the message likely safe (score < 0.40). */
    AI_SAFE,
    /** Neither deterministic nor AI could reach a conclusion. */
    UNKNOWN
}

// ── Stage 2: Entity Extraction ──────────────────────────────────────

/**
 * Categories of authority/entity that scammers commonly impersonate.
 */
enum class EntityCategory {
    BANK,
    POLICE,
    CBI,
    RBI,
    GOVERNMENT,      // Income Tax, UIDAI/Aadhaar, EPFO, Customs, TRAI, IRCTC, Passport
    LEGAL,           // ED, NIA, Supreme Court, High Court, NCDRC
    DELIVERY,
    TELECOM,         // Jio, Airtel, Vi, BSNL
    UPI_PAYMENT,     // Paytm, PhonePe, Google Pay, CRED
    ECOMMERCE,       // Amazon, Flipkart
    INSURANCE,       // LIC, Star Health
    TECH_SUPPORT,
    MUTUAL_FUND,     // Groww, Zerodha, Upstox, SBI MF, HDFC MF — impersonated for investment scams
    NBFC,            // Bajaj Finance, Muthoot Finance, IIFL — fake loan offers
    CRYPTO_EXCHANGE, // WazirX, CoinDCX, ZebPay — phishing for wallet credentials
    JOB_PORTAL,      // Naukri, LinkedIn, Apna, Internshala — fake job offers
    LOTTERY_ORG,     // Fake prize committees & lucky draw organizations (never legitimate)
    UNKNOWN
}

/**
 * The claimed identity extracted from normalized message text.
 *
 * @param category the broad entity category (e.g. BANK, POLICE)
 * @param name     the specific matched entity name, uppercased (e.g. "SBI", "HDFC")
 */
data class ClaimedIdentity(
    val category: EntityCategory,
    val name: String
)

// ── Stage 3: Intent Extraction ──────────────────────────────────────

/**
 * Fraudulent action categories that scammers commonly request.
 */
enum class ScamIntent {
    SHARE_OTP,
    SHARE_CVV,
    SHARE_UPI_PIN,
    SHARE_CARD_NUMBER,
    SHARE_PIN,
    SHARE_PASSWORD,
    SHARE_BANK_DETAILS,
    SHARE_PERSONAL_INFO,
    SEND_MONEY,
    INSTALL_REMOTE_APP,
    INSTALL_APK,
    CRYPTO_PAYMENT,
    CLICK_LINK,
    CALL_NUMBER,
    SCAN_QR,
    KYC_UPDATE,
    GIFT_CARD,
    LOTTERY_CLAIM,       // "You've won", "Lucky Draw winner", "Claim your prize"
    INVESTMENT_FRAUD,    // "Guaranteed returns", "Double your money", "Trading tips"
    JOB_SCAM,           // "Work from home", "Earn daily per task", "Online job"
    LOAN_FRAUD,         // "Pre-approved loan", "Instant loan", "No documents needed"
    FAKE_REFUND         // "Refund pending", "Claim your cashback", "Tax refund"
}

/**
 * A single detected intent with its matched keyword.
 *
 * @param intent   the [ScamIntent] category
 * @param matched  the specific keyword/phrase that triggered the match
 */
data class DetectedIntent(
    val intent: ScamIntent,
    val matched: String
)

// ── Stage 4: Context Extraction ─────────────────────────────────────

/**
 * Extracted context signals from the communication and URL databases.
 * Used to provide metadata to the final deterministic policy engine.
 */
data class ExtractedContext(
    val containsUrl: Boolean,
    val urlIsTrusted: Boolean,
    val urlScanResult: String,
    val senderIsContact: Boolean,
    val senderIsKnownFraud: Boolean,
    val senderIsHistoricallySuspicious: Boolean,
    val platform: String
)

// ── Stage 5: Policy Knowledge Base & Match Engine ───────────────────

/**
 * A single policy violation: an entity claiming identity X requested
 * forbidden action Y.
 *
 * @param entityCategory the impersonated entity category
 * @param entityName     the specific matched entity name (e.g. "SBI")
 * @param violatedIntent the forbidden intent that was detected
 * @param matchedKeyword the keyword that triggered the intent match
 * @param rule           human-readable description of the violated rule
 */
data class PolicyViolation(
    val entityCategory: EntityCategory,
    val entityName: String,
    val violatedIntent: ScamIntent,
    val matchedKeyword: String,
    val rule: String
)

/**
 * The final output of the Stage 5 deterministic policy engine.
 *
 * @param decision   HIGH_CONFIDENCE_FRAUD or UNKNOWN
 * @param violations list of all policy violations found (may be empty)
 * @param reason     human-readable summary explaining the decision
 */
data class PolicyMatchResult(
    val decision: PolicyEngineResult,
    val violations: List<PolicyViolation>,
    val reason: String
)

// ── Stage 7: Decision Engine (Final Output) ─────────────────────────

/**
 * A single violation entry in the final output.
 *
 * @param policy   the violation code (e.g. "BANK_NO_OTP", "POLICE_NO_PAYMENT")
 * @param severity 100 for all deterministic policy violations
 */
data class PolicyViolationEntry(
    val policy: String,
    val severity: Int = 100
)

/**
 * The final output of the full Deterministic Policy Violation Engine.
 * This is the public-facing result that gets passed to the rest of the
 * ASE pipeline (or forwarded to Part 2 AI Risk Engine if decision is UNKNOWN).
 *
 * When [decision] is UNKNOWN, [claimedIdentity], [detectedIntents],
 * and [violations] are all null/empty.
 *
 * When [decision] is AI_SUSPICIOUS or AI_SAFE, [aiResult] contains the
 * full AI scorer output (score, model used, reasoning).
 */
data class FinalPolicyOutput(
    val decision: PolicyEngineResult,
    val claimedIdentity: ClaimedIdentity?,
    val detectedIntents: List<ScamIntent>,
    val violations: List<PolicyViolationEntry>,
    val reason: String,
    /** Populated when [decision] is [PolicyEngineResult.AI_SUSPICIOUS] or [PolicyEngineResult.AI_SAFE]. */
    val aiResult: com.example.finguard.engine.ai.AiRiskResult? = null
)

/**
 * Maps (EntityCategory, ScamIntent) pairs to human-readable violation codes.
 *
 * Format: `{ENTITY_CATEGORY}_NO_{INTENT_SUFFIX}`
 * Example: BANK + SHARE_OTP → "BANK_NO_OTP"
 */
object ViolationCodeMapper {

    private val intentSuffixes = mapOf(
        ScamIntent.SHARE_OTP            to "OTP",
        ScamIntent.SHARE_CVV            to "CVV",
        ScamIntent.SHARE_UPI_PIN        to "UPI_PIN",
        ScamIntent.SHARE_CARD_NUMBER    to "CARD_NUMBER",
        ScamIntent.SHARE_PIN            to "PIN",
        ScamIntent.SHARE_PASSWORD       to "PASSWORD",
        ScamIntent.SHARE_BANK_DETAILS   to "BANK_DETAILS",
        ScamIntent.SHARE_PERSONAL_INFO  to "PERSONAL_INFO",
        ScamIntent.SEND_MONEY           to "PAYMENT",
        ScamIntent.INSTALL_REMOTE_APP   to "REMOTE_APP",
        ScamIntent.INSTALL_APK          to "APK_INSTALL",
        ScamIntent.CRYPTO_PAYMENT       to "CRYPTO",
        ScamIntent.CLICK_LINK           to "SUSPICIOUS_LINK",
        ScamIntent.CALL_NUMBER          to "SUSPICIOUS_CALL",
        ScamIntent.SCAN_QR              to "QR_SCAN",
        ScamIntent.KYC_UPDATE           to "KYC",
        ScamIntent.GIFT_CARD            to "GIFT_CARD",
        ScamIntent.LOTTERY_CLAIM        to "LOTTERY",
        ScamIntent.INVESTMENT_FRAUD     to "INVESTMENT_FRAUD",
        ScamIntent.JOB_SCAM             to "JOB_SCAM",
        ScamIntent.LOAN_FRAUD           to "LOAN_FRAUD",
        ScamIntent.FAKE_REFUND          to "FAKE_REFUND"
    )

    /**
     * Generate the violation code for a given entity+intent pair.
     *
     * @return code like "BANK_NO_OTP", "POLICE_NO_PAYMENT"
     */
    fun code(category: EntityCategory, intent: ScamIntent): String {
        val suffix = intentSuffixes[intent] ?: intent.name
        return "${category.name}_NO_${suffix}"
    }
}
