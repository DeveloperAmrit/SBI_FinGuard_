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
 *  - **Dual matching engine**:
 *    1. **ComboRules** — combinatorial action×object word-set pairings
 *       with a proximity window. Generates matches from Cartesian products
 *       (e.g. {transfer,send,bhejo} × {money,funds,paisa} = 9 pairings
 *       from one rule). Covers 13 intent categories.
 *    2. **IntentKeywords** — hardcoded exact phrases for fixed/idiomatic
 *       patterns that don't decompose into action+object (e.g. "customs
 *       clearance fee", "congratulations you have won", proper nouns).
 *  - Longest-match-first ordering in keywords prevents sub-phrases from
 *    shadowing longer phrases within the same intent category.
 *  - Word-boundary-aware matching avoids false positives (e.g. "pin"
 *    should not match inside "pincode" or "opinion").
 *
 * Intent categories (22 total):
 *  Credential sharing  : SHARE_OTP, SHARE_CVV, SHARE_UPI_PIN, SHARE_CARD_NUMBER,
 *                        SHARE_PIN, SHARE_PASSWORD, SHARE_BANK_DETAILS, SHARE_PERSONAL_INFO
 *  Financial actions   : SEND_MONEY, CRYPTO_PAYMENT, SCAN_QR, GIFT_CARD
 *  App/link actions    : INSTALL_REMOTE_APP, INSTALL_APK, CLICK_LINK, CALL_NUMBER
 *  Identity/compliance : KYC_UPDATE
 *  Scam archetypes     : LOTTERY_CLAIM, INVESTMENT_FRAUD, JOB_SCAM, LOAN_FRAUD, FAKE_REFUND
 */
object IntentExtractor {

    // ═══════════════════════════════════════════════════════════════════
    //  DATA CLASSES
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Internal representation of an intent keyword entry (exact phrase match).
     */
    private data class IntentKeyword(
        val keyword: String,
        val intent: ScamIntent
    )

    /**
     * Combinatorial word-set rule. Matches when any word from [word1Set]
     * appears within [maxGap] words before any word from [word2Set].
     *
     * If [reversible] is true, the reverse order (word2 before word1)
     * also triggers a match — useful for Hindi where verb often comes last
     * (e.g. "paisa bhejo" vs "bhejo paisa").
     *
     * @param word1Set   first word set (typically action verbs)
     * @param word2Set   second word set (typically object nouns)
     * @param intent     the [ScamIntent] to fire on match
     * @param reversible if true, word2+word1 order also matches
     * @param maxGap     maximum number of intervening words allowed (default 4)
     */
    private data class ComboRule(
        val word1Set: Set<String>,
        val word2Set: Set<String>,
        val intent: ScamIntent,
        val reversible: Boolean = false,
        val maxGap: Int = 4
    )

    // ═══════════════════════════════════════════════════════════════════
    //  COMBO RULES — Combinatorial action×object pairings
    // ═══════════════════════════════════════════════════════════════════

    // ── Shared action-word sets (reused across multiple intents) ─────

    /** English: share/send/tell/enter/provide/submit/confirm/verify/update */
    private val ACTIONS_SHARE_EN = setOf(
        "share", "send", "tell", "enter", "provide", "submit", "confirm", "verify", "update"
    )

    /** Hindi: tell/send/give (informal + formal) */
    private val ACTIONS_SHARE_HI = setOf(
        "batao", "bataiye", "bhejo", "dijiye", "de dijiye", "bata dijiye"
    )

    /** Combined English + Hindi share actions */
    private val ACTIONS_SHARE_ALL = ACTIONS_SHARE_EN + ACTIONS_SHARE_HI

    /** English: transfer/send/pay/deliver */
    private val ACTIONS_SEND_EN = setOf(
        "transfer", "send", "pay", "deliver"
    )

    /** Hindi: send/do transfer */
    private val ACTIONS_SEND_HI = setOf(
        "bhejo", "karo"
    )

    /** Combined English + Hindi send/pay actions */
    private val ACTIONS_SEND_ALL = ACTIONS_SEND_EN + ACTIONS_SEND_HI

    /** English: install/download */
    private val ACTIONS_INSTALL = setOf(
        "install", "download", "sideload"
    )

    /** English: click/tap/open/visit/follow/access */
    private val ACTIONS_CLICK_EN = setOf(
        "click", "tap", "open", "visit", "follow", "access"
    )

    /** Hindi: click/open/go to */
    private val ACTIONS_CLICK_HI = setOf(
        "karo", "karein", "kholo", "kholein", "jana"
    )

    /** English: call/dial/contact */
    private val ACTIONS_CALL_EN = setOf(
        "call", "dial", "contact"
    )

    /** English: update/complete/submit/reverify */
    private val ACTIONS_KYC = setOf(
        "update", "complete", "submit", "reverify", "verify"
    )

    /** English: buy/send/share/redeem */
    private val ACTIONS_GIFT = setOf(
        "buy", "send", "share", "redeem", "purchase"
    )

    /** English: claim/get/process */
    private val ACTIONS_REFUND = setOf(
        "claim", "get", "process"
    )

    /** English: scan */
    private val ACTIONS_SCAN = setOf("scan")

    // ── The combo rules ─────────────────────────────────────────────

    private val comboRules: List<ComboRule> = listOf(

        // ── SHARE_OTP ───────────────────────────────────────────────
        // action(share,send,tell,...) × object(otp,one time password,verification code)
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf("otp", "one time password", "verification code"),
            intent = ScamIntent.SHARE_OTP,
            reversible = true  // "otp bhejo", "otp share" etc.
        ),

        // ── SHARE_CVV ───────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf("cvv", "card verification value", "three digit code", "3 digit code", "cvv number"),
            intent = ScamIntent.SHARE_CVV,
            reversible = true
        ),

        // ── SHARE_UPI_PIN ───────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf("upi pin", "mpin"),
            intent = ScamIntent.SHARE_UPI_PIN,
            reversible = true
        ),

        // ── SHARE_CARD_NUMBER ───────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf(
                "card number", "card details", "card information",
                "credit card number", "debit card number", "16 digit card number"
            ),
            intent = ScamIntent.SHARE_CARD_NUMBER,
            reversible = true
        ),

        // ── SHARE_PIN ───────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf("atm pin", "bank pin", "card pin", "debit pin"),
            intent = ScamIntent.SHARE_PIN,
            reversible = true
        ),

        // ── SHARE_PASSWORD ──────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf(
                "password", "login password", "login credentials",
                "internet banking password", "net banking password"
            ),
            intent = ScamIntent.SHARE_PASSWORD,
            reversible = true
        ),

        // ── SHARE_BANK_DETAILS ──────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SHARE_ALL,
            word2Set = setOf(
                "bank details", "bank account details", "account number",
                "ifsc code", "routing number"
            ),
            intent = ScamIntent.SHARE_BANK_DETAILS,
            reversible = true
        ),

        // ── SEND_MONEY (Family 1: action-first) ────────────────────
        // "transfer money", "send funds", "pay amount", "bhejo paisa"
        ComboRule(
            word1Set = ACTIONS_SEND_ALL,
            word2Set = setOf(
                "money", "fund", "funds", "amount", "paisa", "paise",
                "pasia", "payment", "credit", "fee", "charges"
            ),
            intent = ScamIntent.SEND_MONEY,
            reversible = true  // "paisa bhejo", "paise transfer"
        ),
        // ── SEND_MONEY (Family 2: domain-specific reversed) ────────
        // "upi transfer", "challan payment", "upi payment"
        ComboRule(
            word1Set = setOf("upi", "challan", "neft", "rtgs", "imps"),
            word2Set = setOf("transfer", "payment", "bhejo", "deliver", "karo"),
            intent = ScamIntent.SEND_MONEY,
            reversible = true
        ),
        // ── SEND_MONEY (Family 3: pay + urgency/scam targets) ──────
        // "pay immediately", "pay penalty", "pay fine", "pay now"
        ComboRule(
            word1Set = setOf("pay"),
            word2Set = setOf(
                "immediately", "penalty", "charges", "fine", "fee",
                "now", "rs"
            ),
            intent = ScamIntent.SEND_MONEY,
            reversible = false
        ),

        // ── INSTALL_APK ─────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_INSTALL,
            word2Set = setOf("apk", "app", "apk file", "this app"),
            intent = ScamIntent.INSTALL_APK,
            reversible = false
        ),

        // ── CRYPTO_PAYMENT ──────────────────────────────────────────
        ComboRule(
            word1Set = setOf("send", "pay", "transfer", "buy"),
            word2Set = setOf("bitcoin", "crypto", "ethereum", "usdt", "tether"),
            intent = ScamIntent.CRYPTO_PAYMENT,
            reversible = true
        ),

        // ── CLICK_LINK ──────────────────────────────────────────────
        // "click link", "open the link", "tap here"
        ComboRule(
            word1Set = ACTIONS_CLICK_EN,
            word2Set = setOf("link", "here", "below", "the link"),
            intent = ScamIntent.CLICK_LINK,
            reversible = false
        ),
        // Hindi click: "link pe click karo", "link kholo"
        ComboRule(
            word1Set = setOf("link"),
            word2Set = ACTIONS_CLICK_HI,
            intent = ScamIntent.CLICK_LINK,
            reversible = true
        ),

        // ── CALL_NUMBER ─────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_CALL_EN,
            word2Set = setOf(
                "now", "immediately", "this number", "back",
                "toll free", "customer care", "our executive"
            ),
            intent = ScamIntent.CALL_NUMBER,
            reversible = false
        ),
        // Hindi call: "humein call karein", "abhi call karein"
        ComboRule(
            word1Set = setOf("call", "sampark"),
            word2Set = setOf("karein", "karo", "kijiye"),
            intent = ScamIntent.CALL_NUMBER,
            reversible = true
        ),

        // ── SCAN_QR ─────────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_SCAN,
            word2Set = setOf("qr", "qr code", "this qr code", "this code"),
            intent = ScamIntent.SCAN_QR,
            reversible = false
        ),
        // Hindi: "qr code scan karo"
        ComboRule(
            word1Set = setOf("qr code", "qr"),
            word2Set = setOf("scan karo", "karo"),
            intent = ScamIntent.SCAN_QR,
            reversible = false
        ),

        // ── KYC_UPDATE ──────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_KYC + setOf("karo"),
            word2Set = setOf("kyc", "ekyc", "your kyc", "kyc documents"),
            intent = ScamIntent.KYC_UPDATE,
            reversible = true  // "kyc complete karo", "kyc update"
        ),

        // ── GIFT_CARD ───────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_GIFT,
            word2Set = setOf(
                "gift card", "voucher", "voucher code", "redeem code",
                "scratch card", "gift voucher"
            ),
            intent = ScamIntent.GIFT_CARD,
            reversible = false
        ),

        // ── FAKE_REFUND ─────────────────────────────────────────────
        ComboRule(
            word1Set = ACTIONS_REFUND,
            word2Set = setOf("refund", "your refund", "cashback"),
            intent = ScamIntent.FAKE_REFUND,
            reversible = false
        )
    )

    // ═══════════════════════════════════════════════════════════════════
    //  HARDCODED KEYWORDS — Fixed/idiomatic phrases only
    // ═══════════════════════════════════════════════════════════════════
    // These are phrases that do NOT decompose into action+object pairs,
    // or standalone single-word triggers. ComboRules handle the rest.

    private val intentKeywords: List<IntentKeyword> = buildList {

        // ── SHARE_OTP (standalone trigger) ──────────────────────────
        add(IntentKeyword("otp",                       ScamIntent.SHARE_OTP))

        // ── SHARE_CVV (standalone trigger) ──────────────────────────
        add(IntentKeyword("cvv",                       ScamIntent.SHARE_CVV))

        // ── SHARE_UPI_PIN (standalone trigger) ─────────────────────
        add(IntentKeyword("upi pin mat batana",        ScamIntent.SHARE_UPI_PIN)) // Hindi: don't share UPI pin (reverse psychology phishing)
        add(IntentKeyword("upi pin",                   ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("mpin",                      ScamIntent.SHARE_UPI_PIN))

        // ── SHARE_PIN (needs word-boundary care — not covered by combo) ─
        // "share pin" / "enter pin" without qualifier could false-positive,
        // but the combo rule requires atm/bank/card/debit prefix.
        // Keep these as explicit phrases for the generic "pin" case.
        add(IntentKeyword("share pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("enter pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("confirm pin",               ScamIntent.SHARE_PIN))
        add(IntentKeyword("provide pin",               ScamIntent.SHARE_PIN))

        // ── SHARE_PASSWORD (idiomatic phrases) ─────────────────────
        add(IntentKeyword("your net banking",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("your password",             ScamIntent.SHARE_PASSWORD))

        // ── SHARE_BANK_DETAILS ──────────────────────────────────────
        // (all covered by combo rules — no hardcoded needed)

        // ── SHARE_PERSONAL_INFO (hardcoded only — noun phrases) ────
        add(IntentKeyword("money laundering scheme",   ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("money laundering",          ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhaar card number",       ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhar card number",        ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhaar number",            ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhar number",             ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("pan card number",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("pan number",                ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("date of birth",             ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("mothers maiden name",       ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("social security",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("voter id number",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("voter id",                  ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("driving licence number",    ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("driving licence",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("driving license",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("passport number",           ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("share personal details",    ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("personal information",      ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("personal details",          ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("identity proof",            ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("id proof",                  ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("selfie with id",            ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("photo id",                  ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhaar",                   ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("aadhar",                    ScamIntent.SHARE_PERSONAL_INFO))
        add(IntentKeyword("ssn",                       ScamIntent.SHARE_PERSONAL_INFO))

        // ── SEND_MONEY (scam-fee domain nouns — not action+object) ─
        add(IntentKeyword("transfer all your funds",   ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer all funds",        ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer your money",       ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer your funds",       ScamIntent.SEND_MONEY))
        add(IntentKeyword("move your money",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("secure reserve",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("secure account",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("safe account",              ScamIntent.SEND_MONEY))
        add(IntentKeyword("safety account",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("customs clearance fee",     ScamIntent.SEND_MONEY))  // Delivery scam
        add(IntentKeyword("customs fee",               ScamIntent.SEND_MONEY))  // Delivery scam
        add(IntentKeyword("customs duty",              ScamIntent.SEND_MONEY))  // Delivery scam
        add(IntentKeyword("clearing charges",          ScamIntent.SEND_MONEY))  // Delivery scam
        add(IntentKeyword("bail amount",               ScamIntent.SEND_MONEY))  // Police scam
        add(IntentKeyword("bail money",                ScamIntent.SEND_MONEY))  // Police scam
        add(IntentKeyword("court fee",                 ScamIntent.SEND_MONEY))  // Legal scam
        add(IntentKeyword("stamp duty",                ScamIntent.SEND_MONEY))  // Legal scam
        add(IntentKeyword("verification fee",          ScamIntent.SEND_MONEY))  // Generic
        add(IntentKeyword("activation fee",            ScamIntent.SEND_MONEY))  // Generic
        add(IntentKeyword("membership fee",            ScamIntent.SEND_MONEY))  // Generic
        add(IntentKeyword("nominee fee",               ScamIntent.SEND_MONEY))  // Insurance scam
        add(IntentKeyword("token amount",              ScamIntent.SEND_MONEY))  // Generic
        add(IntentKeyword("refundable deposit",        ScamIntent.SEND_MONEY))  // Generic
        add(IntentKeyword("challan payment",           ScamIntent.SEND_MONEY))  // Traffic/police scam
        add(IntentKeyword("e challan",                 ScamIntent.SEND_MONEY))  // Traffic scam
        add(IntentKeyword("wire transfer",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("processing fee",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("delivery charges",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("registration fee",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("security deposit",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("advance payment",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("paisa transfer karo",       ScamIntent.SEND_MONEY))  // Hindi
        add(IntentKeyword("paise transfer karo",       ScamIntent.SEND_MONEY))  // Hindi

        // ── INSTALL_REMOTE_APP (proper nouns — hardcoded only) ─────
        add(IntentKeyword("screen sharing app",        ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("remote desktop app",        ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("screen share app",          ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("anydesk app",               ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("teamviewer app",            ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("remote desktop",            ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("screen sharing",            ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("remote access",             ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("quick support",             ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("quicksupport",              ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("ultraviewer",               ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("rustdesk",                  ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("teamviewer",                ScamIntent.INSTALL_REMOTE_APP))
        add(IntentKeyword("anydesk",                   ScamIntent.INSTALL_REMOTE_APP))

        // ── INSTALL_APK (standalone + idiomatic) ───────────────────
        add(IntentKeyword("unknown sources",           ScamIntent.INSTALL_APK))  // "enable unknown sources"
        add(IntentKeyword("apk",                       ScamIntent.INSTALL_APK))

        // ── CRYPTO_PAYMENT (standalone coin/platform names) ────────
        add(IntentKeyword("crypto wallet address",     ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto payment",            ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto wallet",             ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("bitcoin wallet",            ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("bitcoin",                   ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("ethereum",                  ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("usdt",                      ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("tether",                    ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("binance",                   ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto",                    ScamIntent.CRYPTO_PAYMENT))

        // ── CLICK_LINK (idiomatic compound phrases) ────────────────
        add(IntentKeyword("neeche diye link",          ScamIntent.CLICK_LINK))  // Hindi: link given below
        add(IntentKeyword("verification link",         ScamIntent.CLICK_LINK))
        add(IntentKeyword("activation link",           ScamIntent.CLICK_LINK))
        add(IntentKeyword("login link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("given link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("below link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("attached link",             ScamIntent.CLICK_LINK))

        // ── CALL_NUMBER (IVR press options + idiomatic) ────────────
        add(IntentKeyword("toll free number",          ScamIntent.CALL_NUMBER))
        add(IntentKeyword("helpline number",           ScamIntent.CALL_NUMBER))
        add(IntentKeyword("customer support number",   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp us",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp now",              ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp on",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("aap call karein",           ScamIntent.CALL_NUMBER))  // Hindi: you call
        add(IntentKeyword("humein call karein",        ScamIntent.CALL_NUMBER))  // Hindi: call us
        add(IntentKeyword("abhi call karein",          ScamIntent.CALL_NUMBER))  // Hindi: call now
        add(IntentKeyword("sampark karein",            ScamIntent.CALL_NUMBER))  // Hindi: contact us
        add(IntentKeyword("press star",                ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press hash",                ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press pound",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 9",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 8",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 7",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 6",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 5",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 4",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 3",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 2",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press 1",                   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("press l",                   ScamIntent.CALL_NUMBER))  // "press 1" after 1→l normalization
        add(IntentKeyword("press o",                   ScamIntent.CALL_NUMBER))  // "press 0" after 0→o normalization
        add(IntentKeyword("dial",                      ScamIntent.CALL_NUMBER))

        // ── SCAN_QR (standalone) ────────────────────────────────────
        add(IntentKeyword("qr code",                   ScamIntent.SCAN_QR))

        // ── KYC_UPDATE (noun-phrase patterns) ──────────────────────
        add(IntentKeyword("kyc verification pending",  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc not completed",         ScamIntent.KYC_UPDATE))
        add(IntentKeyword("video kyc",                 ScamIntent.KYC_UPDATE))
        add(IntentKeyword("aadhar kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("aadhaar kyc",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("pan kyc",                   ScamIntent.KYC_UPDATE))
        add(IntentKeyword("bank kyc",                  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("upi kyc",                   ScamIntent.KYC_UPDATE))
        add(IntentKeyword("wallet kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("minimum kyc",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("full kyc",                  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc verification",          ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc expired",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc pending",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("re kyc",                    ScamIntent.KYC_UPDATE))
        add(IntentKeyword("ekyc",                      ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc",                       ScamIntent.KYC_UPDATE))

        // ── GIFT_CARD (brand-specific + standalone) ─────────────────
        add(IntentKeyword("google play gift card",     ScamIntent.GIFT_CARD))
        add(IntentKeyword("apple gift card",           ScamIntent.GIFT_CARD))
        add(IntentKeyword("amazon gift card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("itunes gift card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card code",            ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card number",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("google play card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("itunes card",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("amazon card",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift voucher",              ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card",                 ScamIntent.GIFT_CARD))
        add(IntentKeyword("redeem code",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("scratch card",              ScamIntent.GIFT_CARD))
        add(IntentKeyword("voucher code",              ScamIntent.GIFT_CARD))

        // ── LOTTERY_CLAIM (hardcoded only — sentence-level patterns) ─
        add(IntentKeyword("congratulations you have won", ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("congratulations you won",   ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you have been selected as", ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you have been selected",    ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("selected as lucky winner",  ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you are the lucky winner",  ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lucky draw winner",         ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lucky draw result",         ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("jackpot winner",            ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lottery winner",            ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you have won",              ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you ve won",                ScamIntent.LOTTERY_CLAIM))  // post-normalization
        add(IntentKeyword("you won",                   ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("claim your prize",          ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("claim your reward",         ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("claim your cash",           ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("claim prize",               ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("claim reward",              ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("prize claim",               ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("prize money",               ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("bumper prize",              ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("grand prize",               ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("cash prize",                ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("special reward",            ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lucky customer",            ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lucky winner",              ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("lucky draw",                ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("you won rs",                ScamIntent.LOTTERY_CLAIM))
        add(IntentKeyword("aap ne jeeta",              ScamIntent.LOTTERY_CLAIM))  // Hindi: you won
        add(IntentKeyword("inaam jeeta",               ScamIntent.LOTTERY_CLAIM))  // Hindi: won a prize
        add(IntentKeyword("inam jeeta",                ScamIntent.LOTTERY_CLAIM))  // alternate
        add(IntentKeyword("inaam claim",               ScamIntent.LOTTERY_CLAIM))  // Hindi: claim prize

        // ── INVESTMENT_FRAUD (hardcoded only — compound phrases) ────
        add(IntentKeyword("guaranteed monthly returns",  ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("guaranteed fixed returns",    ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("guaranteed daily profit",     ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("guaranteed returns",          ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("guaranteed profit",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("guaranteed income",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("100 percent profit",          ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("risk free investment",        ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("double your investment",      ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("double your money",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("triple your money",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("sure shot profit",            ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("sure shot returns",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("fixed monthly returns",       ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("high roi",                    ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("high daily returns",          ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("high returns",                ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("earn daily profit",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("daily profit",                ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("stock market tips",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("stock tips",                  ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("intraday tips",               ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("option trading tips",         ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("trading tips",                ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("share market tips",           ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("join trading group",          ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("join investment group",       ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("investment opportunity",      ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("ipo allotment",               ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("forex trading",               ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("crypto profit",               ScamIntent.INVESTMENT_FRAUD))
        add(IntentKeyword("paisa double",                ScamIntent.INVESTMENT_FRAUD))  // Hindi: money double

        // ── JOB_SCAM (hardcoded only — compound phrases) ────────────
        add(IntentKeyword("earn money from home",       ScamIntent.JOB_SCAM))
        add(IntentKeyword("work from home job",         ScamIntent.JOB_SCAM))
        add(IntentKeyword("earn from home",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("work from home",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("part time job opportunity",  ScamIntent.JOB_SCAM))
        add(IntentKeyword("part time job",              ScamIntent.JOB_SCAM))
        add(IntentKeyword("part time work",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("earn per task",              ScamIntent.JOB_SCAM))
        add(IntentKeyword("task based earning",         ScamIntent.JOB_SCAM))
        add(IntentKeyword("task based income",          ScamIntent.JOB_SCAM))
        add(IntentKeyword("earn daily",                 ScamIntent.JOB_SCAM))
        add(IntentKeyword("online job",                 ScamIntent.JOB_SCAM))
        add(IntentKeyword("online task",                ScamIntent.JOB_SCAM))
        add(IntentKeyword("typing job",                 ScamIntent.JOB_SCAM))
        add(IntentKeyword("data entry job",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("youtube task",               ScamIntent.JOB_SCAM))
        add(IntentKeyword("youtube subscribe task",     ScamIntent.JOB_SCAM))
        add(IntentKeyword("like and subscribe",         ScamIntent.JOB_SCAM))
        add(IntentKeyword("whatsapp task",              ScamIntent.JOB_SCAM))
        add(IntentKeyword("instagram task",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("no experience required",     ScamIntent.JOB_SCAM))
        add(IntentKeyword("no experience needed",       ScamIntent.JOB_SCAM))
        add(IntentKeyword("salary per day",             ScamIntent.JOB_SCAM))
        add(IntentKeyword("daily salary",               ScamIntent.JOB_SCAM))
        add(IntentKeyword("earn rs per task",           ScamIntent.JOB_SCAM))
        add(IntentKeyword("joining fee",                ScamIntent.JOB_SCAM))  // Fake jobs always charge joining fee
        add(IntentKeyword("registration charges",       ScamIntent.JOB_SCAM))
        add(IntentKeyword("ghar baithe kamao",          ScamIntent.JOB_SCAM))  // Hindi: earn sitting at home
        add(IntentKeyword("ghar se kaam",               ScamIntent.JOB_SCAM))  // Hindi: work from home
        add(IntentKeyword("ghar par kaam",              ScamIntent.JOB_SCAM))  // Hindi: work at home
        add(IntentKeyword("freelance job",              ScamIntent.JOB_SCAM))

        // ── LOAN_FRAUD (hardcoded only — compound phrases) ──────────
        add(IntentKeyword("pre approved personal loan", ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("pre approved loan",          ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("instant personal loan",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("instant business loan",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("instant loan approved",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("instant loan",               ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan approved for you",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan approved",              ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan offer",                 ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("no documents required",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("no documentation needed",    ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("zero interest loan",         ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("zero percent interest",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan disbursement fee",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan processing fee",        ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan approval fee",          ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("loan insurance premium",     ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("credit line approved",       ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("credit limit approved",      ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("emergency loan",             ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("same day loan",              ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("quick loan",                 ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("aadhar loan",                ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("aadhaar loan",               ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("pan card loan",              ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("emi waiver",                 ScamIntent.LOAN_FRAUD))
        add(IntentKeyword("tatkaal loan",               ScamIntent.LOAN_FRAUD))  // Hindi: immediate loan

        // ── FAKE_REFUND (domain-specific noun phrases) ──────────────
        add(IntentKeyword("duplicate payment refund",   ScamIntent.FAKE_REFUND))
        add(IntentKeyword("overpayment refund",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("insurance refund",           ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tax refund pending",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tds refund pending",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("emi refund",                 ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund will be credited",    ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund processing fee",      ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund processing",          ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund pending",             ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund amount",              ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund of rs",               ScamIntent.FAKE_REFUND))
        add(IntentKeyword("cashback pending",           ScamIntent.FAKE_REFUND))
        add(IntentKeyword("cashback claim",             ScamIntent.FAKE_REFUND))
        add(IntentKeyword("get cashback",               ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tds refund",                 ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tax refund",                 ScamIntent.FAKE_REFUND))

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
     * Uses a dual engine:
     *  1. **ComboRules** — combinatorial action×object matching with
     *     proximity window (checked first, broader coverage).
     *  2. **IntentKeywords** — exact phrase matching for fixed/idiomatic
     *     patterns (checked second, overlays combo results).
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return list of [DetectedIntent], deduplicated by category;
     *         empty list if no intents found
     */
    fun extract(normalizedText: String): List<DetectedIntent> {
        if (normalizedText.isBlank()) return emptyList()

        // Track the best match per intent category
        val bestPerCategory = mutableMapOf<ScamIntent, String>()

        // ── Pass 1: Combo rules (broader coverage) ──────────────────
        for (rule in comboRules) {
            if (rule.intent in bestPerCategory) continue  // already matched by an earlier rule
            val matched = matchComboRule(normalizedText, rule)
            if (matched != null) {
                bestPerCategory[rule.intent] = matched
            }
        }

        // ── Pass 2: Hardcoded keywords (longest-first, specific) ────
        for (entry in intentKeywords) {
            val pos = indexOfWholePhrase(normalizedText, entry.keyword)
            if (pos != -1) {
                // Only override combo match if hardcoded keyword is longer
                // (more specific), or if no combo match exists yet.
                val existing = bestPerCategory[entry.intent]
                if (existing == null || entry.keyword.length > existing.length) {
                    bestPerCategory[entry.intent] = entry.keyword
                }
            }
        }

        return bestPerCategory.map { (intent, matched) ->
            DetectedIntent(
                intent = intent,
                matched = matched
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

        // Quick check: combo rules first (often broader matches)
        for (rule in comboRules) {
            if (matchComboRule(normalizedText, rule) != null) return true
        }

        // Fallback: hardcoded keywords
        return intentKeywords.any { entry ->
            indexOfWholePhrase(normalizedText, entry.keyword) != -1
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL — Combo Rule Matching
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Attempts to match a [ComboRule] against the given text.
     *
     * Searches for any word from [ComboRule.word1Set] appearing within
     * [ComboRule.maxGap] words before any word from [ComboRule.word2Set].
     * If [ComboRule.reversible], also checks word2 before word1.
     *
     * Multi-word phrases in word sets (e.g. "upi pin") are matched as
     * contiguous whole phrases, then treated as a single "token position"
     * for gap calculation.
     *
     * @return the matched phrase pair (e.g. "transfer money") or null
     */
    private fun matchComboRule(text: String, rule: ComboRule): String? {
        // Find all positions of word1Set phrases in text
        val word1Hits = findAllPhrasePositions(text, rule.word1Set)
        if (word1Hits.isEmpty() && !rule.reversible) return null

        val word2Hits = findAllPhrasePositions(text, rule.word2Set)
        if (word2Hits.isEmpty()) return null

        if (word1Hits.isEmpty() && rule.reversible) {
            // Only reversed direction possible — but word1Hits is empty
            return null
        }

        // Check forward direction: word1 before word2 within maxGap
        for ((w1Phrase, _, w1End) in word1Hits) {
            for ((w2Phrase, w2Start, _) in word2Hits) {
                if (w2Start > w1End) {
                    val gap = countWordsBetween(text, w1End, w2Start)
                    if (gap <= rule.maxGap) {
                        return "$w1Phrase $w2Phrase"
                    }
                }
            }
        }

        // Check reverse direction if allowed: word2 before word1
        if (rule.reversible) {
            for ((w2Phrase, _, w2End) in word2Hits) {
                for ((w1Phrase, w1Start, _) in word1Hits) {
                    if (w1Start > w2End) {
                        val gap = countWordsBetween(text, w2End, w1Start)
                        if (gap <= rule.maxGap) {
                            return "$w2Phrase $w1Phrase"
                        }
                    }
                }
            }
        }

        return null
    }

    /**
     * A phrase hit: the matched phrase, its start position, and end position in the text.
     */
    private data class PhraseHit(
        val phrase: String,
        val start: Int,
        val end: Int  // exclusive: position after last char of phrase
    )

    /**
     * Find all word-boundary-aware occurrences of any phrase from [phrases]
     * in [text]. Returns them sorted by position.
     */
    private fun findAllPhrasePositions(text: String, phrases: Set<String>): List<PhraseHit> {
        val hits = mutableListOf<PhraseHit>()
        for (phrase in phrases) {
            var searchFrom = 0
            while (searchFrom <= text.length - phrase.length) {
                val pos = indexOfWholePhrase(text, phrase, searchFrom)
                if (pos == -1) break
                hits.add(PhraseHit(phrase, pos, pos + phrase.length))
                searchFrom = pos + 1
            }
        }
        return hits.sortedBy { it.start }
    }

    /**
     * Count the number of whitespace-separated words between two positions
     * in the text. Used to enforce the proximity window.
     *
     * @param text the full text
     * @param afterEnd position after the end of the first phrase (exclusive)
     * @param beforeStart position where the second phrase starts
     * @return number of words in the gap (0 if adjacent with only spaces)
     */
    private fun countWordsBetween(text: String, afterEnd: Int, beforeStart: Int): Int {
        if (afterEnd >= beforeStart) return 0
        val gap = text.substring(afterEnd, beforeStart).trim()
        if (gap.isEmpty()) return 0
        return gap.split(' ').count { it.isNotEmpty() }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL — Word-Boundary Phrase Search
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Word-boundary-aware search (same logic as [EntityExtractor]).
     * Ensures "otp" matches in "share otp now" but NOT in "entropy".
     *
     * @param text   the text to search in
     * @param phrase the phrase to search for
     * @param fromIndex starting position for the search (default 0)
     * @return the position of the match, or -1 if not found
     */
    internal fun indexOfWholePhrase(text: String, phrase: String, fromIndex: Int = 0): Int {
        var startIndex = fromIndex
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
