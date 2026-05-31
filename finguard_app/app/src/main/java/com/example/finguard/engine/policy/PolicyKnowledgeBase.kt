package com.example.finguard.engine.policy

/**
 * Stage 5 — Policy Knowledge Base (Deterministic Policy Violation Engine)
 *
 * The central truth table: maps every [EntityCategory] to the set of
 * [ScamIntent]s that no legitimate organization in that category would
 * EVER request via SMS, call, or social message.
 *
 * When entity X is impersonated and intent Y is detected, and Y is in the
 * forbidden set for X, we have HIGH_CONFIDENCE_FRAUD with no ambiguity.
 *
 * Design principles:
 *  1. **Completeness over precision** — it is better to mark an intent
 *     forbidden and rely on [SafePatternMatcher] to handle the rare
 *     legitimate edge case than to leave a gap a scammer can exploit.
 *  2. **Every entity gets CLICK_LINK + CALL_NUMBER** — real organizations
 *     in any category do not send unsolicited messages asking users to
 *     click unknown links or call unverified numbers.
 *  3. **Scam archetypes are entity-specific** — not every entity is
 *     involved in every scam type. E.g. LOAN_FRAUD is only meaningful for
 *     financial entities, LOTTERY_CLAIM for consumer-facing entities.
 *
 * Coverage: 17 entity categories × 22 intent types.
 */
object PolicyKnowledgeBase {

    /**
     * The core policy table.
     *
     * Key   = [EntityCategory] (the entity the message claims to be)
     * Value = Set of [ScamIntent] that are **never** legitimately requested
     *         by that entity category.
     */
    val forbiddenIntents: Map<EntityCategory, Set<ScamIntent>> = mapOf(

        // ── BANK ────────────────────────────────────────────────────────
        // Real banks NEVER ask for OTP, CVV, PIN, passwords over any channel.
        // They never send unsolicited links or ask users to call unverified numbers.
        // They never offer lottery prizes, instant loan disbursement with upfront fees,
        // or promise refunds that require sharing credentials.
        EntityCategory.BANK to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_CARD_NUMBER,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.SCAN_QR,
            ScamIntent.GIFT_CARD,
            ScamIntent.CLICK_LINK,          // Real banks use app/netbanking portals
            ScamIntent.CALL_NUMBER,         // Real banks use published official numbers only
            ScamIntent.LOTTERY_CLAIM,       // Banks do not run prize schemes via SMS
            ScamIntent.FAKE_REFUND,         // Banks process refunds without user action
            ScamIntent.LOAN_FRAUD           // Real banks disburse first, charge legitimately
        ),

        // ── POLICE ──────────────────────────────────────────────────────
        // Real police NEVER demand money via phone, never ask you to install
        // screen-sharing apps, never send links for "digital arrest" or bail payment.
        // "Digital arrest" is entirely a scam concept with no legal basis.
        EntityCategory.POLICE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,          // Police never send clickable payment links
            ScamIntent.CALL_NUMBER          // Real police are reachable on published numbers (100, 1930)
        ),

        // ── CBI ─────────────────────────────────────────────────────────
        // CBI does not call citizens to demand payment, credentials, or remote access.
        // All CBI contact is via official summons/letters, never phone/SMS.
        EntityCategory.CBI to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER
        ),

        // ── RBI ─────────────────────────────────────────────────────────
        // RBI does NOT contact individuals directly. It sets policy for banks.
        // It does not issue OTPs, demand money, ask users to share credentials,
        // promise guaranteed investment returns, or send prize notifications.
        EntityCategory.RBI to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.INVESTMENT_FRAUD     // RBI/SEBI never promise guaranteed returns
        ),

        // ── GOVERNMENT ──────────────────────────────────────────────────
        // Income Tax, UIDAI, EPFO, Customs, TRAI, IRCTC, Passport, NPS, PM schemes —
        // none of these contact citizens via unsolicited calls/SMS to demand credentials,
        // money, or remote access. Tax refunds are processed directly, not via links.
        EntityCategory.GOVERNMENT to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,          // Govt portals are accessed directly, not via SMS links
            ScamIntent.CALL_NUMBER,
            ScamIntent.LOTTERY_CLAIM,       // No govt body runs prize schemes via SMS
            ScamIntent.LOAN_FRAUD,          // Govt loan schemes don't charge upfront processing fees
            ScamIntent.FAKE_REFUND          // Tax refunds are processed automatically
        ),

        // ── LEGAL ───────────────────────────────────────────────────────
        // ED, NIA, Courts, Narcotics, CID — legal bodies issue formal notices,
        // never demand payment or credentials via phone/SMS. "Digital arrest"
        // threats via phone/WhatsApp have no legal basis.
        EntityCategory.LEGAL to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER
        ),

        // ── DELIVERY ────────────────────────────────────────────────────
        // Real couriers charge ONLY the sender, not the recipient.
        // They NEVER ask recipients for OTP, credentials, or payment to release parcels.
        // "Customs clearance fee" / "delivery charge" requests are always scams.
        EntityCategory.DELIVERY to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // KEY GAP FIXED: couriers don't demand payment from recipients
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,          // Real tracking is via official apps/website
            ScamIntent.CALL_NUMBER
        ),

        // ── TELECOM ─────────────────────────────────────────────────────
        // Jio, Airtel, Vi, BSNL — The "SIM disconnection" scam is extremely common.
        // Real telecom providers NEVER disconnect SIM over unsolicited calls or ask
        // users to pay via UPI link or share credentials to "save" their number.
        EntityCategory.TELECOM to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER
        ),

        // ── UPI_PAYMENT ─────────────────────────────────────────────────
        // Real Paytm/PhonePe/GPay/CRED never ask for PIN/CVV via SMS/call,
        // never ask to install remote apps, never run prize schemes requiring payment.
        // Fake "cashback claim" links are a major vector.
        EntityCategory.UPI_PAYMENT to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // UPI apps don't ask you to SEND money to claim rewards
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.LOTTERY_CLAIM,       // UPI apps don't run lucky draws via SMS
            ScamIntent.FAKE_REFUND,         // Real cashback is credited automatically
            ScamIntent.JOB_SCAM             // UPI apps don't offer earning opportunities
        ),

        // ── ECOMMERCE ───────────────────────────────────────────────────
        // Amazon/Flipkart/Zomato/Swiggy never ask for OTP/CVV via call/SMS,
        // never demand advance payment for "order release", never run prize schemes
        // requiring a processing fee.
        EntityCategory.ECOMMERCE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // KEY GAP FIXED: fake "customs/order fees"
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.LOTTERY_CLAIM,       // E-commerce "lucky customer" prize scams
            ScamIntent.FAKE_REFUND          // Real refunds don't require OTP/payment
        ),

        // ── INSURANCE ───────────────────────────────────────────────────
        // LIC/Star Health/HDFC Life never ask for OTP/PIN via SMS/call,
        // never demand "processing fees" or "nominee registration fees" before paying claims.
        EntityCategory.INSURANCE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // KEY GAP FIXED: "nominee fee" / "claim processing fee"
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.FAKE_REFUND          // Real insurance claims follow formal process
        ),

        // ── TECH_SUPPORT ────────────────────────────────────────────────
        // The "Microsoft/Apple/antivirus" support scam hallmark is:
        // install a remote access tool, then demand gift cards or crypto.
        // All of these are forbidden for any legitimate tech support.
        EntityCategory.TECH_SUPPORT to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER
        ),

        // ── MUTUAL_FUND ─────────────────────────────────────────────────
        // SEBI-regulated AMCs and investment platforms never guarantee returns,
        // never ask for credentials via call/SMS, never run lottery schemes.
        // "Guaranteed returns" from anyone claiming to be an AMC is always fraud.
        EntityCategory.MUTUAL_FUND to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.INVESTMENT_FRAUD,    // The defining scam for MUTUAL_FUND impersonation
            ScamIntent.LOTTERY_CLAIM,       // Real AMCs don't run prize schemes
            ScamIntent.FAKE_REFUND          // Real fund redemptions are via formal process
        ),

        // ── NBFC ────────────────────────────────────────────────────────
        // Non-banking lenders (Bajaj Finance, Muthoot, etc.) never charge
        // processing fees BEFORE disbursement. Real NBFCs follow RBI guidelines
        // and deduct fees from disbursement, not collect upfront.
        EntityCategory.NBFC to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.LOAN_FRAUD,          // The defining scam for NBFC impersonation
            ScamIntent.FAKE_REFUND
        ),

        // ── CRYPTO_EXCHANGE ─────────────────────────────────────────────
        // Real crypto exchanges never ask for credentials via SMS/call,
        // never promise "doubling" of funds, never ask users to send crypto
        // to an "official" wallet to unlock an account.
        EntityCategory.CRYPTO_EXCHANGE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // Fake "deposit to unlock" scam
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.INVESTMENT_FRAUD,    // Fake crypto doubling / guaranteed profit
            ScamIntent.LOTTERY_CLAIM        // Fake "selected for crypto airdrop" scam
        ),

        // ── JOB_PORTAL ──────────────────────────────────────────────────
        // Real job portals never charge registration fees, never ask for
        // bank details, never ask candidates to pay to secure a job offer.
        // Any job offer that requires payment is a scam.
        EntityCategory.JOB_PORTAL to setOf(
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SEND_MONEY,          // "Registration fee" / "security deposit"
            ScamIntent.INSTALL_APK,         // Fake job app
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.JOB_SCAM,            // The defining scam for JOB_PORTAL impersonation
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD
        ),

        // ── LOTTERY_ORG ─────────────────────────────────────────────────
        // These organizations do not legitimately exist.
        // Any contact from a "prize committee" or "lucky draw department"
        // is 100% fraudulent. ALL intents from this entity are forbidden
        // because the entity itself is illegitimate.
        EntityCategory.LOTTERY_ORG to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SHARE_PERSONAL_INFO,
            ScamIntent.SEND_MONEY,          // "Processing fee to release prize"
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR,
            ScamIntent.CLICK_LINK,
            ScamIntent.CALL_NUMBER,
            ScamIntent.LOTTERY_CLAIM,       // Core scam type for this entity
            ScamIntent.FAKE_REFUND,
            ScamIntent.KYC_UPDATE           // "KYC required to release prize"
        )
    )

    /**
     * Check whether the given [intent] is forbidden for the given [entityCategory].
     */
    fun isForbidden(entityCategory: EntityCategory, intent: ScamIntent): Boolean {
        return forbiddenIntents[entityCategory]?.contains(intent) == true
    }

    /**
     * Return all forbidden intents for a given entity category.
     * Useful for logging/debugging what rules apply to a detected entity.
     */
    fun getForbiddenIntents(entityCategory: EntityCategory): Set<ScamIntent> {
        return forbiddenIntents[entityCategory] ?: emptySet()
    }
}
