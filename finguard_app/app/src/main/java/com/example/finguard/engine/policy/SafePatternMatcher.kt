package com.example.finguard.engine.policy

/**
 * Stage 6 — Safe Pattern Matching (Deterministic Policy Violation Engine)
 *
 * Detects **legitimate** awareness and security reminder messages that
 * would otherwise be false-positived by the policy engine.
 *
 * Example false positive without this stage:
 *   "SBI: Never share your OTP with anyone."
 *   → Entity: BANK/SBI  +  Intent: SHARE_OTP  → Rule 3 fires → FRAUD ❌
 *
 * With this stage the safe pattern "never share otp" is detected first,
 * and the message is marked SAFE, bypassing the violation engine.
 *
 * Safe patterns fall into two groups:
 *  1. **Negation patterns** — phrases where a trusted entity explicitly
 *     warns the user NOT to share credentials (e.g. "never share otp",
 *     "do not share cvv").
 *  2. **Awareness patterns** — phrases used in educational/security
 *     awareness campaigns (e.g. "fraud awareness", "security tip",
 *     "report fraud at").
 *
 * Input MUST be the output of [TextNormalizer.normalize].
 */
object SafePatternMatcher {

    /**
     * All safe-pattern phrases, sorted longest-first.
     * A match against ANY phrase means the message is a legitimate
     * awareness/security message and should NOT be flagged as fraud.
     */
    private val safePatterns: List<String> = buildList {

        // ── Negation patterns (credential warnings) ─────────────────────
        // "Never share / do not share / don't share" variants
        add("never share your otp with anyone")
        add("never share otp with anyone")
        add("never share your otp")
        add("bank never asks for otp")
        add("bank never asks for cvv")
        add("bank never asks for pin")
        add("bank never asks for password")
        add("bank will never ask for otp")
        add("bank will never ask for cvv")
        add("bank will never ask for pin")
        add("we never ask for otp")
        add("we never ask for cvv")
        add("we never ask for pin")
        add("we never ask for password")
        add("we will never ask for otp")
        add("we will never ask for cvv")
        add("we will never ask for your password")
        add("never share otp")
        add("never share cvv")
        add("never share upi pin")
        add("never share mpin")
        add("never share pin")
        add("never share password")
        add("never share your pin")
        add("never share your cvv")
        add("never share your password")
        add("never share your upi pin")
        add("never share card details")
        add("never share bank details")
        add("never share your card number")
        add("never share your account number")
        add("never share personal details")
        add("do not share otp")
        add("do not share cvv")
        add("do not share upi pin")
        add("do not share pin")
        add("do not share password")
        add("do not share your otp")
        add("do not share your cvv")
        add("do not share your pin")
        add("do not share your password")
        add("do not share bank details")
        add("do not share card details")
        add("do not share personal details")
        add("do not share your card number")
        add("dont share otp")
        add("dont share cvv")
        add("dont share pin")
        add("dont share your otp")
        add("dont share your password")
        add("keep your otp confidential")
        add("keep your pin confidential")
        add("keep your cvv confidential")
        add("keep your password confidential")
        add("otp is confidential")
        add("pin is confidential")
        add("cvv is confidential")
        add("protect your otp")
        add("protect your pin")
        add("protect your cvv")
        add("protect your password")
        add("guard your otp")
        add("guard your pin")
        add("guard your password")

        // ── Entity-specific warnings ────────────────────────────────────
        add("rbi never asks for personal details")
        add("rbi never asks for otp")
        add("rbi will never call you")
        add("sbi never asks for otp")
        add("hdfc never asks for otp")
        add("icici never asks for otp")
        add("police never demand money over phone")
        add("police never asks for payment")
        add("cbi never calls for money")
        add("income tax department never calls for payment")
        add("income tax never asks for otp")
        add("trai does not call customers")
        add("trai never calls to disconnect")
        add("uidai never asks for otp")
        add("uidai never asks for biometric")
        add("paytm never asks for pin")
        add("phonepe never asks for upi pin")
        add("google pay never asks for pin")
        add("no bank asks for otp")
        add("no bank asks for cvv")
        add("no bank asks for pin")
        add("no bank representative will ask")
        add("no government agency asks for money")
        add("no government official will call")
        add("no police officer will demand payment")
        add("no court asks for payment over phone")

        // ── Awareness / educational phrases ─────────────────────────────
        add("fraud awareness")
        add("fraud alert do not")
        add("security reminder")
        add("security awareness")
        add("security tip")
        add("safety advisory")
        add("safety reminder")
        add("safety tip")
        add("awareness message")
        add("beware of fraud")
        add("beware of scam")
        add("beware of phishing")
        add("beware of fake calls")
        add("beware of fake messages")
        add("stay alert stay safe")
        add("report fraud")
        add("report scam")
        add("report suspicious")
        add("cyber crime helpline")
        add("report to 1930")    // National cyber crime helpline
        add("dial 1930")

        // ── Do not install / do not click warnings ──────────────────────
        add("do not install unknown apps")
        add("do not install apps from unknown sources")
        add("do not click on suspicious links")
        add("do not click unknown links")
        add("never install apps from unknown")
        add("never click on unknown links")
        add("never click suspicious links")
        add("never download unknown apps")

    }.sortedByDescending { it.length }  // longest-first for greedy matching

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Check if the normalized text matches any safe/awareness pattern.
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return `true` if the message is a legitimate awareness/security message
     */
    fun isSafeMessage(normalizedText: String): Boolean {
        if (normalizedText.isBlank()) return false
        return safePatterns.any { pattern ->
            indexOfWholePhrase(normalizedText, pattern) != -1
        }
    }

    /**
     * Return all safe patterns that matched.
     * Useful for logging/debugging why a message was marked safe.
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return list of matched safe-pattern phrases; empty if none
     */
    fun matchedPatterns(normalizedText: String): List<String> {
        if (normalizedText.isBlank()) return emptyList()
        return safePatterns.filter { pattern ->
            indexOfWholePhrase(normalizedText, pattern) != -1
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Word-boundary-aware search (same logic as [EntityExtractor]).
     */
    internal fun indexOfWholePhrase(text: String, phrase: String): Int {
        var startIndex = 0
        while (startIndex <= text.length - phrase.length) {
            val pos = text.indexOf(phrase, startIndex)
            if (pos == -1) return -1

            val beforeOk = pos == 0 || text[pos - 1] == ' '
            val afterOk  = pos + phrase.length == text.length ||
                           text[pos + phrase.length] == ' '

            if (beforeOk && afterOk) return pos
            startIndex = pos + 1
        }
        return -1
    }
}
