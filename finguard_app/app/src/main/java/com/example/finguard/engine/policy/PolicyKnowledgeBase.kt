package com.example.finguard.engine.policy

/**
 * Stage 5 — Policy Knowledge Base (Deterministic Policy Violation Engine)
 *
 * Contains the mapping of **entity categories → forbidden intents**.
 * No legitimate organization of a given category would ever ask a user
 * to perform the listed actions.  When a message impersonates entity X
 * and requests action Y that is forbidden for X, we have a deterministic
 * HIGH_CONFIDENCE_FRAUD signal.
 *
 * The knowledge base is expanded to cover all 12 entity categories and
 * all 17 intent types, with real-world scam pattern reasoning documented
 * for each entry.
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
        // Real banks NEVER ask for OTP/CVV/PIN/passwords over SMS/call.
        // They never ask you to install remote apps or sideload APKs.
        EntityCategory.BANK to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_CARD_NUMBER,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.SCAN_QR,
            ScamIntent.GIFT_CARD
        ),

        // ── POLICE ──────────────────────────────────────────────────────
        // Real police never demand money via UPI/crypto/gift cards,
        // never ask you to install screen-sharing apps.
        EntityCategory.POLICE to setOf(
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SCAN_QR
        ),

        // ── CBI ─────────────────────────────────────────────────────────
        // Same as police — CBI does not call citizens to demand payment.
        EntityCategory.CBI to setOf(
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SCAN_QR
        ),

        // ── RBI ─────────────────────────────────────────────────────────
        // RBI never contacts individuals to demand OTP, money, or credentials.
        EntityCategory.RBI to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── GOVERNMENT ──────────────────────────────────────────────────
        // Income Tax, UIDAI, EPFO, Customs, TRAI, IRCTC, Passport —
        // none of them call/SMS to demand credentials, money, or remote access.
        EntityCategory.GOVERNMENT to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── LEGAL ───────────────────────────────────────────────────────
        // ED, NIA, courts, narcotics — legal bodies never demand payment
        // over phone/SMS, never ask for credentials.
        EntityCategory.LEGAL to setOf(
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SCAN_QR
        ),

        // ── DELIVERY ────────────────────────────────────────────────────
        // Real couriers never ask for OTP/CVV/UPI PIN, never demand
        // crypto/gift-card payments, never ask to install remote apps.
        EntityCategory.DELIVERY to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── TELECOM ─────────────────────────────────────────────────────
        // Jio/Airtel/Vi/BSNL never ask for financial credentials,
        // never demand crypto/gift-card payments.
        EntityCategory.TELECOM to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SEND_MONEY,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── UPI_PAYMENT ─────────────────────────────────────────────────
        // Real Paytm/PhonePe/GPay never ask for PIN/CVV via SMS/call,
        // never ask to install remote apps or send crypto.
        EntityCategory.UPI_PAYMENT to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── ECOMMERCE ───────────────────────────────────────────────────
        // Amazon/Flipkart never ask for OTP/CVV/UPI PIN via call/SMS,
        // never demand crypto/gift-card payments for "order issues".
        EntityCategory.ECOMMERCE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.SCAN_QR
        ),

        // ── INSURANCE ───────────────────────────────────────────────────
        // LIC/Star Health never ask for OTP/CVV/PIN, never demand
        // crypto or gift-card payments for "claim processing".
        EntityCategory.INSURANCE to setOf(
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.INSTALL_APK,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SCAN_QR
        ),

        // ── TECH_SUPPORT ────────────────────────────────────────────────
        // Scam tech support hallmark: installing remote access tools
        // and demanding crypto/gift-card payment.
        EntityCategory.TECH_SUPPORT to setOf(
            ScamIntent.INSTALL_REMOTE_APP,
            ScamIntent.CRYPTO_PAYMENT,
            ScamIntent.GIFT_CARD,
            ScamIntent.SHARE_OTP,
            ScamIntent.SHARE_CVV,
            ScamIntent.SHARE_UPI_PIN,
            ScamIntent.SHARE_PIN,
            ScamIntent.SHARE_PASSWORD,
            ScamIntent.SHARE_BANK_DETAILS,
            ScamIntent.SEND_MONEY,
            ScamIntent.SCAN_QR
        )
    )

    /**
     * Check whether the given [intent] is forbidden for the given [entityCategory].
     */
    fun isForbidden(entityCategory: EntityCategory, intent: ScamIntent): Boolean {
        return forbiddenIntents[entityCategory]?.contains(intent) == true
    }
}
