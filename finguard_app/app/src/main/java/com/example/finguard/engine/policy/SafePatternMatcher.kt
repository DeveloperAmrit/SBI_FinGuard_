package com.example.finguard.engine.policy

/**
 * Stage 6 — Safe Pattern Matching (Deterministic Policy Violation Engine)
 *
 * Detects **legitimate** awareness and security reminder messages that
 * would otherwise produce false positives in the policy engine.
 *
 * Without this stage, a message like:
 *   "SBI: Never share your OTP with anyone."
 *   → Entity: BANK + Intent: SHARE_OTP → Rule 4 fires → FRAUD ❌
 *
 * With this stage the safe pattern "never share your otp with anyone" is
 * detected first, and the message is bypassed as a legitimate awareness
 * message, preventing the false positive.
 *
 * Safe patterns fall into these groups:
 *  1. **Negation patterns** — explicit "never share / do not share" warnings
 *  2. **Entity-specific warnings** — named entity awareness messages
 *  3. **Awareness / educational phrases** — general fraud-awareness content
 *  4. **Do-not-click / do-not-install** — link and app safety warnings
 *  5. **Investment fraud warnings** — covers new INVESTMENT_FRAUD intent
 *  6. **Job scam warnings** — covers new JOB_SCAM intent
 *  7. **Loan fraud warnings** — covers new LOAN_FRAUD intent
 *  8. **Lottery / prize warnings** — covers new LOTTERY_CLAIM intent
 *  9. **Refund fraud warnings** — covers new FAKE_REFUND intent
 * 10. **Hindi / Hinglish safe patterns** — vernacular awareness messages
 * 11. **Helpline references** — legitimate reporting channel mentions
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

        // ── 1. Negation patterns (credential warnings) ─────────────────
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
        add("never reveal your otp")
        add("never reveal your pin")
        add("never reveal your password")
        add("never disclose your otp")
        add("never disclose your pin")
        add("never disclose your password")
        add("do not share otp")
        add("do not share cvv")
        add("do not share upi pin")
        add("do not share pin")
        add("do not share password")
        add("do not share your otp")
        add("do not share your cvv")
        add("do not share your pin")
        add("do not share your password")
        add("do not share this pin")
        add("do not share this pin code")
        add("do not share this otp")
        add("do not share this with anyone")
        add("do not share with anyone")
        add("never share this with anyone")
        add("never share this pin")
        add("never share this otp")
        add("do not share bank details")
        add("do not share card details")
        add("do not share personal details")
        add("do not share your card number")
        add("do not share your account number")
        add("do not share your aadhaar")
        add("do not share your pan")
        add("dont share otp")
        add("dont share cvv")
        add("dont share pin")
        add("dont share your otp")
        add("dont share your password")
        add("dont share bank details")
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
        add("your otp is secret")
        add("your pin is secret")
        add("otp should never be shared")
        add("pin should never be shared")

        // ── 2. Entity-specific awareness warnings ──────────────────────
        add("rbi never asks for personal details")
        add("rbi never asks for otp")
        add("rbi never asks for money")
        add("rbi will never call you")
        add("rbi does not call individuals")
        add("sbi never asks for otp")
        add("sbi never asks for cvv")
        add("sbi will never ask for otp")
        add("hdfc never asks for otp")
        add("icici never asks for otp")
        add("police never demand money over phone")
        add("police never asks for payment")
        add("police never calls for bail over phone")
        add("police never demand money online")
        add("cbi never calls for money")
        add("cbi does not call individuals")
        add("income tax department never calls for payment")
        add("income tax never asks for otp")
        add("income tax refund does not require otp")
        add("trai does not call customers")
        add("trai never calls to disconnect")
        add("trai never threatens disconnection via sms")
        add("uidai never asks for otp")
        add("uidai never asks for biometric")
        add("aadhaar helpline never asks for biometric")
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
        add("no bank will ask for your otp")
        add("no bank employee asks for otp")
        add("genuine calls never ask for otp")
        add("sebi registered advisors do not guarantee returns")
        add("sebi never promises guaranteed returns")
        add("sebi never guarantees profit")
        add("mutual funds are subject to market risk")
        add("mutual funds do not guarantee profits")
        add("no investment guarantees fixed returns")
        add("no sebi registered advisor guarantees profit")
        add("digital arrest is not a legal concept")
        add("there is no digital arrest")
        add("no law allows digital arrest")

        // ── 3. Awareness / educational phrases ─────────────────────────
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
        add("beware of smishing")
        add("beware of vishing")
        add("beware of fake calls")
        add("beware of fake messages")
        add("beware of cybercrime")
        add("beware of cyber fraud")
        add("beware of online fraud")
        add("stay alert stay safe")
        add("stay safe from fraud")
        add("protect yourself from fraud")
        add("report fraud")
        add("report scam")
        add("report suspicious")
        add("report cyber crime")
        add("cyber crime helpline")
        add("report to 1930")           // National cybercrime helpline
        add("dial 1930")
        add("call 1930")
        add("helpline 1930")
        add("report to cybercrime gov in")
        add("national cyber crime reporting portal")
        add("cyber crime report online")

        // ── 4. Do-not-click / do-not-install warnings ──────────────────
        add("do not install unknown apps")
        add("do not install apps from unknown sources")
        add("do not install apps from outside play store")
        add("do not click on suspicious links")
        add("do not click unknown links")
        add("do not tap on unverified links")
        add("do not open suspicious attachments")
        add("never install apps from unknown")
        add("never click on unknown links")
        add("never click suspicious links")
        add("never download unknown apps")
        add("never download apps from unknown sources")
        add("never install remote access tools")
        add("never allow screen sharing")
        add("do not allow screen sharing")
        add("do not share screen")
        add("do not give remote access")
        add("never give remote access")
        add("do not install anydesk")
        add("do not install teamviewer")

        // ── 5. Investment fraud warnings ───────────────────────────────
        add("beware of fake investment schemes")
        add("beware of ponzi schemes")
        add("beware of fake trading tips")
        add("beware of fake stock tips")
        add("beware of fake trading groups")
        add("beware of fake whatsapp investment groups")
        add("beware of fake telegram channels")
        add("no one can guarantee stock market returns")
        add("no investment guarantees fixed profit")
        add("guaranteed profit is always a scam")
        add("report investment fraud to sebi")
        add("sebi investor helpline 1800")
        add("never invest based on unsolicited calls")
        add("never trust guaranteed profit claims")
        add("beware of get rich quick schemes")
        add("beware of fake ipo offers")
        add("beware of cryptocurrency scams")
        add("beware of crypto doubling scams")

        // ── 6. Job scam warnings ───────────────────────────────────────
        add("never pay to get a job")
        add("legitimate employers do not ask for fees")
        add("genuine employers never charge registration fee")
        add("beware of fake job offers")
        add("no genuine employer asks for registration fees")
        add("beware of work from home scams")
        add("no job offer requires advance payment")
        add("beware of fake online job portals")
        add("beware of task based earning scams")
        add("beware of whatsapp job scams")
        add("beware of youtube task scams")
        add("legitimate companies never ask for joining fee")

        // ── 7. Loan fraud warnings ─────────────────────────────────────
        add("no legitimate lender charges processing fee in advance")
        add("beware of fake loan apps")
        add("legitimate loans do not require advance payment")
        add("beware of predatory loan apps")
        add("rbi warns against fake loan offers")
        add("no bank charges fee before loan disbursement")
        add("beware of instant loan scams")
        add("no genuine lender asks for upfront fee")
        add("beware of pre approved loan scams")
        add("legitimate nbfc never charges upfront fee")
        add("loan processing fees are deducted from disbursement")

        // ── 8. Lottery / prize warnings ────────────────────────────────
        add("you cannot win a lottery you did not enter")
        add("legitimate lotteries do not ask for processing fees")
        add("beware of lottery scams")
        add("beware of lucky draw scams")
        add("no prize is given without entering a contest")
        add("beware of fake prize calls")
        add("beware of fake lucky draw")
        add("no genuine prize requires payment to claim")
        add("prize winners are never contacted unsolicited")
        add("if you did not enter you cannot win")
        add("beware of fake prize winner messages")
        add("no prize committee contacts you unsolicited")

        // ── 9. Refund fraud warnings ───────────────────────────────────
        add("income tax refunds are credited automatically")
        add("bank refunds do not require otp")
        add("refunds do not require payment to process")
        add("beware of fake refund calls")
        add("genuine refunds are credited directly")
        add("no processing fee is needed to receive a refund")
        add("tax refunds are processed by the government directly")

        // ── 10. Hindi / Hinglish safe patterns ─────────────────────────
        add("otp kabhi share na karein")           // Never share OTP
        add("otp kisi ko mat batao")               // Don't tell OTP to anyone
        add("otp kisi ko nahi batana")             // Don't tell OTP to anyone
        add("apna otp kisi se share na karein")    // Don't share your OTP with anyone
        add("koi bhi call aaye otp mat batana")    // No matter who calls don't share OTP
        add("bank kabhi otp nahi maangta")         // Bank never asks for OTP
        add("bank kabhi cvv nahi maangta")         // Bank never asks for CVV
        add("bank kabhi password nahi maangta")    // Bank never asks for password
        add("police kabhi phone pe paise nahi maangti")  // Police never asks for money on phone
        add("police kabhi online paise nahi maangti")    // Police never asks money online
        add("koi bhi scheme mein paisa double nahi hota") // No scheme doubles money
        add("guaranteed return fraud hota hai")    // Guaranteed return is fraud
        add("pehle kaam phir payment")             // Work first then payment (job scam awareness)
        add("naukri ke liye paisa nahi dena")      // Don't pay for a job
        add("fraud se bachein")                    // Beware of fraud
        add("cyber fraud se savdhan rahein")       // Be careful of cyber fraud
        add("online fraud se savdhan")             // Beware of online fraud
        add("thugi se bachein")                    // Beware of cheating

        // ── 11. Legitimate transaction confirmations ────────────────────
        // These are real bank transaction alerts that contain financial amounts
        // but are NOT scams. Key signals: past-tense, credited/debited, balance info.
        add("has been credited to your account")
        add("has been debited from your account")
        add("your account has been credited")
        add("your account has been debited")
        add("transaction successful")
        add("payment successful")
        add("upi transaction successful")
        add("emi debited successfully")
        add("available balance")
        add("current balance")
        add("total available limit")
        add("your transaction reference")
        add("for assistance contact")                // Real bank SMS footers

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
