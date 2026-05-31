package com.example.finguard.engine.policy

/**
 * Stage 3 — Intent Extraction (Deterministic Policy Violation Engine)
 *
 * Scans **normalized** text to identify sensitive or fraudulent actions
 * that the message is requesting the user to perform (e.g. "share OTP",
 * "install AnyDesk", "send payment via bitcoin").
 *
 * Design decisions:
 *  - Input MUST be the output of [TextNormalizer.normalize].
 *  - Unlike [EntityExtractor] which returns only the first match,
 *    IntentExtractor returns **all** matched intents because a single
 *    scam message can request multiple actions (e.g. "share OTP and
 *    install AnyDesk").
 *  - Longest-match-first ordering prevents sub-phrases from shadowing
 *    longer phrases within the same intent category.
 *  - Word-boundary-aware matching avoids false positives (e.g. "pin"
 *    should not match inside "pincode" or "opinion").
 */
object IntentExtractor {

    /**
     * Internal representation of an intent keyword entry.
     */
    private data class IntentKeyword(
        val keyword: String,
        val intent: ScamIntent
    )

    // ── Intent dictionary ───────────────────────────────────────────────
    // Sorted longest-first at init for greedy matching.
    private val intentKeywords: List<IntentKeyword> = buildList {

        // ── SHARE_OTP ───────────────────────────────────────────────────
        add(IntentKeyword("one time password",       ScamIntent.SHARE_OTP))
        add(IntentKeyword("verification code",       ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp bataiye",             ScamIntent.SHARE_OTP))    // Hindi: "tell OTP"
        add(IntentKeyword("otp batao",               ScamIntent.SHARE_OTP))    // Hindi: "tell OTP"
        add(IntentKeyword("otp bhejo",               ScamIntent.SHARE_OTP))    // Hindi: "send OTP"
        add(IntentKeyword("otp dijiye",              ScamIntent.SHARE_OTP))    // Hindi: "give OTP"
        add(IntentKeyword("share otp",               ScamIntent.SHARE_OTP))
        add(IntentKeyword("send otp",                ScamIntent.SHARE_OTP))
        add(IntentKeyword("tell otp",                ScamIntent.SHARE_OTP))
        add(IntentKeyword("enter otp",               ScamIntent.SHARE_OTP))
        add(IntentKeyword("confirm otp",             ScamIntent.SHARE_OTP))
        add(IntentKeyword("verify otp",              ScamIntent.SHARE_OTP))
        add(IntentKeyword("provide otp",             ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp share",               ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp",                     ScamIntent.SHARE_OTP))

        // ── SHARE_CVV ───────────────────────────────────────────────────
        add(IntentKeyword("3 digit code",            ScamIntent.SHARE_CVV))
        add(IntentKeyword("three digit code",        ScamIntent.SHARE_CVV))
        add(IntentKeyword("card verification value", ScamIntent.SHARE_CVV))
        add(IntentKeyword("share cvv",               ScamIntent.SHARE_CVV))
        add(IntentKeyword("enter cvv",               ScamIntent.SHARE_CVV))
        add(IntentKeyword("cvv number",              ScamIntent.SHARE_CVV))
        add(IntentKeyword("cvv",                     ScamIntent.SHARE_CVV))

        // ── SHARE_UPI_PIN ───────────────────────────────────────────────
        add(IntentKeyword("upi pin",                 ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("enter mpin",              ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("share mpin",              ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("mpin",                    ScamIntent.SHARE_UPI_PIN))

        // ── SHARE_CARD_NUMBER ───────────────────────────────────────────
        add(IntentKeyword("credit card number",      ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("debit card number",       ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("16 digit card number",    ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("card number",             ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("card details",            ScamIntent.SHARE_CARD_NUMBER))

        // ── SHARE_PIN ───────────────────────────────────────────────────
        add(IntentKeyword("atm pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("bank pin",                ScamIntent.SHARE_PIN))
        add(IntentKeyword("card pin",                ScamIntent.SHARE_PIN))
        add(IntentKeyword("debit pin",               ScamIntent.SHARE_PIN))
        add(IntentKeyword("share pin",               ScamIntent.SHARE_PIN))
        add(IntentKeyword("enter pin",               ScamIntent.SHARE_PIN))

        // ── SHARE_PASSWORD ──────────────────────────────────────────────
        add(IntentKeyword("internet banking password", ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("net banking password",    ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("login password",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("login credentials",       ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("share password",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("enter password",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("your password",           ScamIntent.SHARE_PASSWORD))

        // ── SHARE_BANK_DETAILS ──────────────────────────────────────────
        add(IntentKeyword("account number",          ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("bank account details",    ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("bank details",            ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("ifsc code",               ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("share bank details",      ScamIntent.SHARE_BANK_DETAILS))

        // ── SHARE_PERSONAL_INFO ─────────────────────────────────────────
        add(IntentKeyword("aadhaar number",          ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhar number",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("pan number",              ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("date of birth",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("mothers maiden name",     ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("social security",         ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("ssn",                     ScamIntent.SHARE_PERSONAL_INFO))

        // ── SEND_MONEY ──────────────────────────────────────────────────
        add(IntentKeyword("send payment",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("upi transfer",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay fine",                ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay penalty",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay charges",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay fee",                 ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer amount",         ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer money",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("send money",              ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay immediately",         ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay now",                 ScamIntent.SEND_MONEY))
        add(IntentKeyword("wire transfer",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("neft transfer",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("rtgs transfer",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("imps transfer",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay rs",                  ScamIntent.SEND_MONEY))
        add(IntentKeyword("processing fee",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("customs fee",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("delivery charges",        ScamIntent.SEND_MONEY))
        add(IntentKeyword("registration fee",        ScamIntent.SEND_MONEY))
        add(IntentKeyword("security deposit",        ScamIntent.SEND_MONEY))
        add(IntentKeyword("advance payment",         ScamIntent.SEND_MONEY))
        add(IntentKeyword("paisa bhejo",             ScamIntent.SEND_MONEY))  // Hindi: "send money"
        add(IntentKeyword("paise bhejo",             ScamIntent.SEND_MONEY))  // Hindi: "send money"

        // ── INSTALL_REMOTE_APP ──────────────────────────────────────────
        add(IntentKeyword("anydesk",                 ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("teamviewer",              ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("rustdesk",                ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("quicksupport",            ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("quick support",           ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("ultraviewer",             ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("remote desktop",          ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("screen share app",        ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("screen sharing",          ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("remote access",           ScamIntent.INSTALL_REMOTE_APP))

        // ── INSTALL_APK ─────────────────────────────────────────────────
        add(IntentKeyword("install apk",             ScamIntent.INSTALL_APK))
        add(IntentKeyword("download apk",            ScamIntent.INSTALL_APK))
        add(IntentKeyword("download app",            ScamIntent.INSTALL_APK))
        add(IntentKeyword("install app",             ScamIntent.INSTALL_APK))
        add(IntentKeyword("sideload",                ScamIntent.INSTALL_APK))
        add(IntentKeyword("apk",                     ScamIntent.INSTALL_APK))

        // ── CRYPTO_PAYMENT ──────────────────────────────────────────────
        add(IntentKeyword("crypto payment",          ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto wallet",           ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("bitcoin",                 ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("ethereum",                ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("usdt",                    ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("tether",                  ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto",                  ScamIntent.CRYPTO_PAYMENT))

        // ── CLICK_LINK ──────────────────────────────────────────────────
        add(IntentKeyword("click here",              ScamIntent.CLICK_LINK))
        add(IntentKeyword("click link",              ScamIntent.CLICK_LINK))
        add(IntentKeyword("click below",             ScamIntent.CLICK_LINK))
        add(IntentKeyword("tap here",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("tap link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("open link",               ScamIntent.CLICK_LINK))
        add(IntentKeyword("visit link",              ScamIntent.CLICK_LINK))
        add(IntentKeyword("link pe click",           ScamIntent.CLICK_LINK))  // Hindi

        // ── CALL_NUMBER ─────────────────────────────────────────────────
        add(IntentKeyword("call this number",        ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call immediately",        ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call back",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call now",                ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 1",                 ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press l",                 ScamIntent.CALL_NUMBER))  // "press 1" after normalization (1→l)
        add(IntentKeyword("press 0",                 ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press o",                 ScamIntent.CALL_NUMBER))  // "press 0" after normalization (0→o)
        add(IntentKeyword("dial",                    ScamIntent.CALL_NUMBER))
        add(IntentKeyword("contact us immediately",  ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call toll free",          ScamIntent.CALL_NUMBER))
        add(IntentKeyword("helpline number",         ScamIntent.CALL_NUMBER))

        // ── SCAN_QR ─────────────────────────────────────────────────────
        add(IntentKeyword("scan qr code",            ScamIntent.SCAN_QR))
        add(IntentKeyword("scan qr",                 ScamIntent.SCAN_QR))
        add(IntentKeyword("qr code",                 ScamIntent.SCAN_QR))
        add(IntentKeyword("scan this code",          ScamIntent.SCAN_QR))

        // ── KYC_UPDATE ──────────────────────────────────────────────────
        add(IntentKeyword("update kyc",              ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc verification",        ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc expired",             ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc update",              ScamIntent.KYC_UPDATE))
        add(IntentKeyword("complete kyc",            ScamIntent.KYC_UPDATE))
        add(IntentKeyword("ekyc",                    ScamIntent.KYC_UPDATE))
        add(IntentKeyword("re kyc",                  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("reverify kyc",            ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc pending",             ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc",                     ScamIntent.KYC_UPDATE))

        // ── GIFT_CARD ───────────────────────────────────────────────────
        add(IntentKeyword("gift card",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift voucher",            ScamIntent.GIFT_CARD))
        add(IntentKeyword("google play card",        ScamIntent.GIFT_CARD))
        add(IntentKeyword("itunes card",             ScamIntent.GIFT_CARD))
        add(IntentKeyword("amazon card",             ScamIntent.GIFT_CARD))
        add(IntentKeyword("redeem code",             ScamIntent.GIFT_CARD))
        add(IntentKeyword("voucher code",            ScamIntent.GIFT_CARD))
        add(IntentKeyword("buy voucher",             ScamIntent.GIFT_CARD))
        add(IntentKeyword("scratch card",            ScamIntent.GIFT_CARD))

    }.sortedByDescending { it.keyword.length }  // longest-first for greedy matching

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Extract all detected scam intents from normalized text.
     *
     * A single message can contain multiple intents (e.g. "share OTP
     * and install AnyDesk"). Returns one [DetectedIntent] per distinct
     * intent category — if multiple keywords from the same category match,
     * only the longest (most specific) one is reported.
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return list of [DetectedIntent], deduplicated by category;
     *         empty list if no intents found
     */
    fun extract(normalizedText: String): List<DetectedIntent> {
        if (normalizedText.isBlank()) return emptyList()

        // Track the best (longest) match per intent category
        val bestPerCategory = mutableMapOf<ScamIntent, IntentKeyword>()

        for (entry in intentKeywords) {
            val pos = indexOfWholePhrase(normalizedText, entry.keyword)
            if (pos != -1) {
                // Keep the first match per category (longest due to sort order)
                if (entry.intent !in bestPerCategory) {
                    bestPerCategory[entry.intent] = entry
                }
            }
        }

        return bestPerCategory.map { (intent, keyword) ->
            DetectedIntent(
                intent = intent,
                matched = keyword.keyword
            )
        }
    }

    /**
     * Check if any scam intent is detected.
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return true if at least one intent is found
     */
    fun hasAnyIntent(normalizedText: String): Boolean {
        if (normalizedText.isBlank()) return false
        return intentKeywords.any { entry ->
            indexOfWholePhrase(normalizedText, entry.keyword) != -1
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Word-boundary-aware search (same logic as [EntityExtractor]).
     * Ensures "otp" matches in "share otp now" but NOT in "entropy".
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
