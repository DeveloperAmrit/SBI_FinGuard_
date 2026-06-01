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
        add(IntentKeyword("one time password",         ScamIntent.SHARE_OTP))
        add(IntentKeyword("verification code",         ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp bataiye",               ScamIntent.SHARE_OTP))   // Hindi: "tell OTP"
        add(IntentKeyword("otp batao",                 ScamIntent.SHARE_OTP))   // Hindi: "tell OTP"
        add(IntentKeyword("otp bhejo",                 ScamIntent.SHARE_OTP))   // Hindi: "send OTP"
        add(IntentKeyword("otp dijiye",                ScamIntent.SHARE_OTP))   // Hindi: "give OTP"
        add(IntentKeyword("otp de dijiye",             ScamIntent.SHARE_OTP))   // Hindi: "please give OTP"
        add(IntentKeyword("otp bata dijiye",           ScamIntent.SHARE_OTP))   // Hindi: "please tell OTP"
        add(IntentKeyword("share otp",                 ScamIntent.SHARE_OTP))
        add(IntentKeyword("send otp",                  ScamIntent.SHARE_OTP))
        add(IntentKeyword("tell otp",                  ScamIntent.SHARE_OTP))
        add(IntentKeyword("enter otp",                 ScamIntent.SHARE_OTP))
        add(IntentKeyword("confirm otp",               ScamIntent.SHARE_OTP))
        add(IntentKeyword("verify otp",                ScamIntent.SHARE_OTP))
        add(IntentKeyword("provide otp",               ScamIntent.SHARE_OTP))
        add(IntentKeyword("submit otp",                ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp share",                 ScamIntent.SHARE_OTP))
        add(IntentKeyword("otp",                       ScamIntent.SHARE_OTP))

        // ── SHARE_CVV ───────────────────────────────────────────────────
        add(IntentKeyword("card verification value",   ScamIntent.SHARE_CVV))
        add(IntentKeyword("three digit code",          ScamIntent.SHARE_CVV))
        add(IntentKeyword("3 digit code",              ScamIntent.SHARE_CVV))
        add(IntentKeyword("share cvv",                 ScamIntent.SHARE_CVV))
        add(IntentKeyword("enter cvv",                 ScamIntent.SHARE_CVV))
        add(IntentKeyword("confirm cvv",               ScamIntent.SHARE_CVV))
        add(IntentKeyword("provide cvv",               ScamIntent.SHARE_CVV))
        add(IntentKeyword("cvv number",                ScamIntent.SHARE_CVV))
        add(IntentKeyword("cvv",                       ScamIntent.SHARE_CVV))

        // ── SHARE_UPI_PIN ───────────────────────────────────────────────
        add(IntentKeyword("upi pin mat batana",        ScamIntent.SHARE_UPI_PIN)) // Hindi: don't share UPI pin (phishing)
        add(IntentKeyword("upi pin batao",             ScamIntent.SHARE_UPI_PIN)) // Hindi
        add(IntentKeyword("upi pin dijiye",            ScamIntent.SHARE_UPI_PIN)) // Hindi
        add(IntentKeyword("upi pin bhejo",             ScamIntent.SHARE_UPI_PIN)) // Hindi
        add(IntentKeyword("share mpin",                ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("enter mpin",                ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("provide mpin",              ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("confirm mpin",              ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("upi pin",                   ScamIntent.SHARE_UPI_PIN))
        add(IntentKeyword("mpin",                      ScamIntent.SHARE_UPI_PIN))

        // ── SHARE_CARD_NUMBER ───────────────────────────────────────────
        add(IntentKeyword("16 digit card number",      ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("credit card number",        ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("debit card number",         ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("card number batao",         ScamIntent.SHARE_CARD_NUMBER)) // Hindi
        add(IntentKeyword("card number dijiye",        ScamIntent.SHARE_CARD_NUMBER)) // Hindi
        add(IntentKeyword("card number",               ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("card details",              ScamIntent.SHARE_CARD_NUMBER))
        add(IntentKeyword("card information",          ScamIntent.SHARE_CARD_NUMBER))

        // ── SHARE_PIN ───────────────────────────────────────────────────
        add(IntentKeyword("atm pin batao",             ScamIntent.SHARE_PIN))  // Hindi
        add(IntentKeyword("atm pin dijiye",            ScamIntent.SHARE_PIN))  // Hindi
        add(IntentKeyword("atm pin",                   ScamIntent.SHARE_PIN))
        add(IntentKeyword("bank pin",                  ScamIntent.SHARE_PIN))
        add(IntentKeyword("card pin",                  ScamIntent.SHARE_PIN))
        add(IntentKeyword("debit pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("share pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("enter pin",                 ScamIntent.SHARE_PIN))
        add(IntentKeyword("confirm pin",               ScamIntent.SHARE_PIN))
        add(IntentKeyword("provide pin",               ScamIntent.SHARE_PIN))

        // ── SHARE_PASSWORD ──────────────────────────────────────────────
        add(IntentKeyword("internet banking password", ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("net banking password",      ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("login password",            ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("login credentials",         ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("your net banking",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("share password",            ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("enter password",            ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("provide password",          ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("your password",             ScamIntent.SHARE_PASSWORD))
        add(IntentKeyword("password batao",            ScamIntent.SHARE_PASSWORD)) // Hindi

        // ── SHARE_BANK_DETAILS ──────────────────────────────────────────
        add(IntentKeyword("bank account details",      ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("share bank details",        ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("bank details dijiye",       ScamIntent.SHARE_BANK_DETAILS)) // Hindi
        add(IntentKeyword("account number batao",      ScamIntent.SHARE_BANK_DETAILS)) // Hindi
        add(IntentKeyword("bank details",              ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("account number",            ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("ifsc code",                 ScamIntent.SHARE_BANK_DETAILS))
        add(IntentKeyword("routing number",            ScamIntent.SHARE_BANK_DETAILS))

        // ── SHARE_PERSONAL_INFO ─────────────────────────────────────────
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

        // ── SEND_MONEY ──────────────────────────────────────────────────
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
        add(IntentKeyword("customs fee",                ScamIntent.SEND_MONEY))  // Delivery scam
        add(IntentKeyword("customs duty",               ScamIntent.SEND_MONEY))  // Delivery scam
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
        add(IntentKeyword("upi transfer",              ScamIntent.SEND_MONEY))
        add(IntentKeyword("send payment",              ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer amount",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("transfer money",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("send money",                ScamIntent.SEND_MONEY))
        add(IntentKeyword("wire transfer",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("neft transfer",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("rtgs transfer",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("imps transfer",             ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay immediately",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay penalty",               ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay charges",               ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay fine",                  ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay fee",                   ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay now",                   ScamIntent.SEND_MONEY))
        add(IntentKeyword("pay rs",                    ScamIntent.SEND_MONEY))
        add(IntentKeyword("processing fee",            ScamIntent.SEND_MONEY))
        add(IntentKeyword("delivery charges",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("registration fee",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("security deposit",          ScamIntent.SEND_MONEY))
        add(IntentKeyword("advance payment",           ScamIntent.SEND_MONEY))
        add(IntentKeyword("paisa bhejo",               ScamIntent.SEND_MONEY))  // Hindi: "send money"
        add(IntentKeyword("paise bhejo",               ScamIntent.SEND_MONEY))  // Hindi: "send money"
        add(IntentKeyword("paisa transfer karo",       ScamIntent.SEND_MONEY))  // Hindi
        add(IntentKeyword("paise transfer karo",       ScamIntent.SEND_MONEY))  // Hindi

        // ── INSTALL_REMOTE_APP ──────────────────────────────────────────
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

        // ── INSTALL_APK ─────────────────────────────────────────────────
        add(IntentKeyword("install apk file",          ScamIntent.INSTALL_APK))
        add(IntentKeyword("download apk file",         ScamIntent.INSTALL_APK))
        add(IntentKeyword("install this app",          ScamIntent.INSTALL_APK))
        add(IntentKeyword("download this app",         ScamIntent.INSTALL_APK))
        add(IntentKeyword("install apk",               ScamIntent.INSTALL_APK))
        add(IntentKeyword("download apk",              ScamIntent.INSTALL_APK))
        add(IntentKeyword("download app",              ScamIntent.INSTALL_APK))
        add(IntentKeyword("install app",               ScamIntent.INSTALL_APK))
        add(IntentKeyword("sideload",                  ScamIntent.INSTALL_APK))
        add(IntentKeyword("unknown sources",           ScamIntent.INSTALL_APK))  // "enable unknown sources"
        add(IntentKeyword("apk",                       ScamIntent.INSTALL_APK))

        // ── CRYPTO_PAYMENT ──────────────────────────────────────────────
        add(IntentKeyword("crypto wallet address",     ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto payment",            ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto wallet",             ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("send bitcoin",              ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("send crypto",               ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("bitcoin wallet",            ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("bitcoin",                   ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("ethereum",                  ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("usdt",                      ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("tether",                    ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("binance",                   ScamIntent.CRYPTO_PAYMENT))
        add(IntentKeyword("crypto",                    ScamIntent.CRYPTO_PAYMENT))

        // ── CLICK_LINK ──────────────────────────────────────────────────
        add(IntentKeyword("link pe click karo",        ScamIntent.CLICK_LINK))  // Hindi: click on link
        add(IntentKeyword("link pe click karein",       ScamIntent.CLICK_LINK))  // Hindi: click on link (formal)
        add(IntentKeyword("link pe jana",               ScamIntent.CLICK_LINK))  // Hindi: go to link
        add(IntentKeyword("link kholein",              ScamIntent.CLICK_LINK))  // Hindi: open link
        add(IntentKeyword("link kholo",                ScamIntent.CLICK_LINK))  // Hindi: open link
        add(IntentKeyword("neeche diye link",          ScamIntent.CLICK_LINK))  // Hindi: link given below
        add(IntentKeyword("verification link",         ScamIntent.CLICK_LINK))
        add(IntentKeyword("activation link",           ScamIntent.CLICK_LINK))
        add(IntentKeyword("login link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("follow the link",           ScamIntent.CLICK_LINK))
        add(IntentKeyword("click on link",             ScamIntent.CLICK_LINK))
        add(IntentKeyword("click on the link",         ScamIntent.CLICK_LINK))
        add(IntentKeyword("open the link",             ScamIntent.CLICK_LINK))
        add(IntentKeyword("access the link",           ScamIntent.CLICK_LINK))
        add(IntentKeyword("visit the link",            ScamIntent.CLICK_LINK))
        add(IntentKeyword("use the link",              ScamIntent.CLICK_LINK))
        add(IntentKeyword("given link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("below link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("attached link",             ScamIntent.CLICK_LINK))
        add(IntentKeyword("click here",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("click link",                ScamIntent.CLICK_LINK))
        add(IntentKeyword("click below",               ScamIntent.CLICK_LINK))
        add(IntentKeyword("tap here",                  ScamIntent.CLICK_LINK))
        add(IntentKeyword("tap link",                  ScamIntent.CLICK_LINK))
        add(IntentKeyword("open link",                 ScamIntent.CLICK_LINK))
        add(IntentKeyword("visit link",                ScamIntent.CLICK_LINK))

        // ── CALL_NUMBER ─────────────────────────────────────────────────
        // All IVR press options — scammers use press 1 through press 9
        add(IntentKeyword("contact us immediately",    ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call our executive",        ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call customer care",        ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call toll free",            ScamIntent.CALL_NUMBER))
        add(IntentKeyword("toll free number",          ScamIntent.CALL_NUMBER))
        add(IntentKeyword("helpline number",           ScamIntent.CALL_NUMBER))
        add(IntentKeyword("customer support number",   ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp us",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp now",              ScamIntent.CALL_NUMBER))
        add(IntentKeyword("whatsapp on",               ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call this number",          ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call immediately",          ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call back",                 ScamIntent.CALL_NUMBER))
        add(IntentKeyword("call now",                  ScamIntent.CALL_NUMBER))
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
        add(IntentKeyword("aap call karein",           ScamIntent.CALL_NUMBER))  // Hindi: you call
        add(IntentKeyword("humein call karein",        ScamIntent.CALL_NUMBER))  // Hindi: call us
        add(IntentKeyword("abhi call karein",          ScamIntent.CALL_NUMBER))  // Hindi: call now
        add(IntentKeyword("sampark karein",            ScamIntent.CALL_NUMBER))  // Hindi: contact us
        add(IntentKeyword("dial",                      ScamIntent.CALL_NUMBER))

        // ── SCAN_QR ─────────────────────────────────────────────────────
        add(IntentKeyword("scan this qr code",         ScamIntent.SCAN_QR))
        add(IntentKeyword("scan this code",            ScamIntent.SCAN_QR))
        add(IntentKeyword("scan qr code",              ScamIntent.SCAN_QR))
        add(IntentKeyword("scan qr",                   ScamIntent.SCAN_QR))
        add(IntentKeyword("qr code scan karo",         ScamIntent.SCAN_QR))  // Hindi
        add(IntentKeyword("qr code",                   ScamIntent.SCAN_QR))

        // ── KYC_UPDATE ──────────────────────────────────────────────────
        add(IntentKeyword("kyc verification pending",  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc not completed",         ScamIntent.KYC_UPDATE))
        add(IntentKeyword("complete your kyc",         ScamIntent.KYC_UPDATE))
        add(IntentKeyword("video kyc",                 ScamIntent.KYC_UPDATE))
        add(IntentKeyword("aadhar kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("aadhaar kyc",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("pan kyc",                   ScamIntent.KYC_UPDATE))
        add(IntentKeyword("bank kyc",                  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("upi kyc",                   ScamIntent.KYC_UPDATE))
        add(IntentKeyword("wallet kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("minimum kyc",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("full kyc",                  ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc documents",             ScamIntent.KYC_UPDATE))
        add(IntentKeyword("submit kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc complete karo",         ScamIntent.KYC_UPDATE))  // Hindi
        add(IntentKeyword("update kyc",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc verification",          ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc expired",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc update",                ScamIntent.KYC_UPDATE))
        add(IntentKeyword("complete kyc",              ScamIntent.KYC_UPDATE))
        add(IntentKeyword("reverify kyc",              ScamIntent.KYC_UPDATE))
        add(IntentKeyword("re kyc",                    ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc pending",               ScamIntent.KYC_UPDATE))
        add(IntentKeyword("ekyc",                      ScamIntent.KYC_UPDATE))
        add(IntentKeyword("kyc",                       ScamIntent.KYC_UPDATE))

        // ── GIFT_CARD ───────────────────────────────────────────────────
        add(IntentKeyword("google play gift card",     ScamIntent.GIFT_CARD))
        add(IntentKeyword("apple gift card",           ScamIntent.GIFT_CARD))
        add(IntentKeyword("amazon gift card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("itunes gift card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card code",            ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card number",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("google play card",          ScamIntent.GIFT_CARD))
        add(IntentKeyword("itunes card",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("amazon card",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("buy voucher",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("voucher code",              ScamIntent.GIFT_CARD))
        add(IntentKeyword("redeem code",               ScamIntent.GIFT_CARD))
        add(IntentKeyword("scratch card",              ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift voucher",              ScamIntent.GIFT_CARD))
        add(IntentKeyword("gift card",                 ScamIntent.GIFT_CARD))

        // ── LOTTERY_CLAIM ────────────────────────────────────────────────
        // Prize/lucky-draw scams are one of the most common in India.
        // Scammers impersonate banks, telecom, e-commerce to run fake draws.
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

        // ── INVESTMENT_FRAUD ────────────────────────────────────────────
        // Fake SEBI advisors, trading tip groups, guaranteed return schemes.
        // A key signal: real regulated entities NEVER guarantee returns.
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

        // ── JOB_SCAM ────────────────────────────────────────────────────
        // Work-from-home, WhatsApp/YouTube task scams, fake job offers.
        // Registration/joining fee = scam signal.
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

        // ── LOAN_FRAUD ──────────────────────────────────────────────────
        // Fake loan apps, pre-approved loan scams, processing-fee-before-disbursement fraud.
        // Key signal: any real bank/NBFC disburses FIRST, fees come after.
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

        // ── FAKE_REFUND ─────────────────────────────────────────────────
        // Scammers impersonate banks/e-commerce to trick users into
        // "processing" a refund by sharing OTP or paying a fee.
        add(IntentKeyword("duplicate payment refund",   ScamIntent.FAKE_REFUND))
        add(IntentKeyword("overpayment refund",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("insurance refund",           ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tax refund pending",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("tds refund pending",         ScamIntent.FAKE_REFUND))
        add(IntentKeyword("emi refund",                 ScamIntent.FAKE_REFUND))
        add(IntentKeyword("refund will be credited",    ScamIntent.FAKE_REFUND))
        add(IntentKeyword("process your refund",        ScamIntent.FAKE_REFUND))
        add(IntentKeyword("claim your refund",          ScamIntent.FAKE_REFUND))
        add(IntentKeyword("get your refund",            ScamIntent.FAKE_REFUND))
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
