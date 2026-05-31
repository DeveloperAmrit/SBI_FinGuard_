package com.example.finguard.engine.policy

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for [PolicyMatchEngine] — Stage 5 decision engine.
 *
 * Tests are organized by the rule that fires:
 *   Rule 1: Known fraud sender
 *   Rule 2: Malicious URL
 *   Rule 3: Entity + forbidden intent
 *   Rule 4: Context-boosted suspicion
 *   Rule 5: Fallthrough → UNKNOWN
 */
class PolicyMatchEngineTest {

    // ── Helpers ─────────────────────────────────────────────────────────

    private fun ctx(
        containsUrl: Boolean = false,
        urlIsTrusted: Boolean = false,
        urlScanResult: String = "unknown",
        senderIsContact: Boolean = false,
        senderIsKnownFraud: Boolean = false,
        platform: String = "sms"
    ) = ExtractedContext(
        containsUrl = containsUrl,
        urlIsTrusted = urlIsTrusted,
        urlScanResult = urlScanResult,
        senderIsContact = senderIsContact,
        senderIsKnownFraud = senderIsKnownFraud,
        platform = platform
    )

    private fun sbi() = ClaimedIdentity(EntityCategory.BANK, "SBI")
    private fun police() = ClaimedIdentity(EntityCategory.POLICE, "Police")
    private fun cbi() = ClaimedIdentity(EntityCategory.CBI, "CBI")
    private fun rbi() = ClaimedIdentity(EntityCategory.RBI, "RBI")
    private fun govt() = ClaimedIdentity(EntityCategory.GOVERNMENT, "Income Tax Dept")
    private fun legal() = ClaimedIdentity(EntityCategory.LEGAL, "ED")
    private fun delivery() = ClaimedIdentity(EntityCategory.DELIVERY, "FedEx")
    private fun telecom() = ClaimedIdentity(EntityCategory.TELECOM, "Jio")
    private fun upi() = ClaimedIdentity(EntityCategory.UPI_PAYMENT, "Paytm")
    private fun ecom() = ClaimedIdentity(EntityCategory.ECOMMERCE, "Amazon")
    private fun insurance() = ClaimedIdentity(EntityCategory.INSURANCE, "LIC")
    private fun techSupport() = ClaimedIdentity(EntityCategory.TECH_SUPPORT, "Microsoft Support")

    private fun otpIntent() = DetectedIntent(ScamIntent.SHARE_OTP, "share otp")
    private fun cvvIntent() = DetectedIntent(ScamIntent.SHARE_CVV, "cvv")
    private fun upiPinIntent() = DetectedIntent(ScamIntent.SHARE_UPI_PIN, "upi pin")
    private fun moneyIntent() = DetectedIntent(ScamIntent.SEND_MONEY, "pay fine")
    private fun remoteAppIntent() = DetectedIntent(ScamIntent.INSTALL_REMOTE_APP, "anydesk")
    private fun apkIntent() = DetectedIntent(ScamIntent.INSTALL_APK, "install apk")
    private fun cryptoIntent() = DetectedIntent(ScamIntent.CRYPTO_PAYMENT, "bitcoin")
    private fun giftCardIntent() = DetectedIntent(ScamIntent.GIFT_CARD, "gift card")
    private fun kycIntent() = DetectedIntent(ScamIntent.KYC_UPDATE, "update kyc")
    private fun clickLinkIntent() = DetectedIntent(ScamIntent.CLICK_LINK, "click here")
    private fun callIntent() = DetectedIntent(ScamIntent.CALL_NUMBER, "call now")
    private fun qrIntent() = DetectedIntent(ScamIntent.SCAN_QR, "scan qr code")
    private fun passwordIntent() = DetectedIntent(ScamIntent.SHARE_PASSWORD, "login password")
    private fun bankDetailsIntent() = DetectedIntent(ScamIntent.SHARE_BANK_DETAILS, "account number")

    // ═══════════════════════════════════════════════════════════════════
    //  Rule 1: Known Fraud Sender
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `Rule 1 - known fraud sender is always HIGH_CONFIDENCE_FRAUD`() {
        val result = PolicyMatchEngine.evaluate(
            entity = null,
            intents = emptyList(),
            context = ctx(senderIsKnownFraud = true)
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertTrue(result.reason.contains("known fraud"))
    }

    @Test
    fun `Rule 1 - known fraud sender overrides even if no entity or intent`() {
        val result = PolicyMatchEngine.evaluate(
            entity = null,
            intents = emptyList(),
            context = ctx(senderIsKnownFraud = true, senderIsContact = true)
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Rule 2: Malicious URL
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `Rule 2 - malicious URL is HIGH_CONFIDENCE_FRAUD`() {
        val result = PolicyMatchEngine.evaluate(
            entity = null,
            intents = emptyList(),
            context = ctx(containsUrl = true, urlScanResult = "malicious")
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertTrue(result.reason.contains("malicious"))
    }

    @Test
    fun `Rule 2 - pending URL is NOT flagged by Rule 2`() {
        val result = PolicyMatchEngine.evaluate(
            entity = null,
            intents = emptyList(),
            context = ctx(containsUrl = true, urlScanResult = "pending")
        )
        // No entity or intents → UNKNOWN, not fraud
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Rule 3: Entity + Forbidden Intent (Policy Violations)
    // ═══════════════════════════════════════════════════════════════════

    // ── BANK ────────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - BANK + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertEquals(1, result.violations.size)
        assertEquals(ScamIntent.SHARE_OTP, result.violations[0].violatedIntent)
        assertEquals("SBI", result.violations[0].entityName)
    }

    @Test
    fun `Rule 3 - BANK + SHARE_CVV = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(cvvIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - BANK + SHARE_UPI_PIN = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(upiPinIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - BANK + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - BANK + INSTALL_APK = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(apkIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - BANK + KYC_UPDATE = UNKNOWN (legitimate)`() {
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(kycIntent()), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
        assertTrue(result.violations.isEmpty())
    }

    @Test
    fun `Rule 3 - BANK + multiple forbidden intents = FRAUD with multiple violations`() {
        val result = PolicyMatchEngine.evaluate(
            sbi(),
            listOf(otpIntent(), cvvIntent(), remoteAppIntent()),
            ctx()
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertEquals(3, result.violations.size)
    }

    // ── POLICE ──────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - POLICE + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(police(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - POLICE + CRYPTO_PAYMENT = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(police(), listOf(cryptoIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - POLICE + GIFT_CARD = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(police(), listOf(giftCardIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── CBI ─────────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - CBI + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(cbi(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - CBI + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(cbi(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── RBI ─────────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - RBI + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(rbi(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - RBI + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(rbi(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── GOVERNMENT ──────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - GOVERNMENT + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(govt(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - GOVERNMENT + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(govt(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - GOVERNMENT + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(govt(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── LEGAL ───────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - LEGAL + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(legal(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - LEGAL + GIFT_CARD = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(legal(), listOf(giftCardIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── DELIVERY ────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - DELIVERY + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(delivery(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - DELIVERY + CRYPTO_PAYMENT = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(delivery(), listOf(cryptoIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── TELECOM ─────────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - TELECOM + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(telecom(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - TELECOM + SEND_MONEY = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(telecom(), listOf(moneyIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── UPI_PAYMENT ─────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - UPI_PAYMENT + SHARE_UPI_PIN = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(upi(), listOf(upiPinIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - UPI_PAYMENT + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(upi(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── ECOMMERCE ───────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - ECOMMERCE + SHARE_CVV = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(ecom(), listOf(cvvIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - ECOMMERCE + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(ecom(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── INSURANCE ───────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - INSURANCE + SHARE_OTP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(insurance(), listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - INSURANCE + CRYPTO_PAYMENT = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(insurance(), listOf(cryptoIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ── TECH_SUPPORT ────────────────────────────────────────────────────

    @Test
    fun `Rule 3 - TECH_SUPPORT + INSTALL_REMOTE_APP = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(techSupport(), listOf(remoteAppIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - TECH_SUPPORT + CRYPTO_PAYMENT = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(techSupport(), listOf(cryptoIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 3 - TECH_SUPPORT + GIFT_CARD = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(techSupport(), listOf(giftCardIntent()), ctx())
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Rule 4: Context-Boosted Suspicion
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `Rule 4 - entity + high-risk intent + untrusted URL + non-contact = FRAUD`() {
        val result = PolicyMatchEngine.evaluate(
            entity = sbi(),
            intents = listOf(kycIntent(), otpIntent()),  // OTP is high-risk
            context = ctx(
                containsUrl = true,
                urlIsTrusted = false,
                urlScanResult = "pending",
                senderIsContact = false
            )
        )
        // OTP is forbidden for BANK, so Rule 3 fires first
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `Rule 4 - entity + password intent + untrusted URL + non-contact = FRAUD`() {
        // Use entity that doesn't forbid SHARE_PASSWORD in Rule 3
        // Actually all entities forbid it, so let's test via context boosting
        // by using a scenario where the entity is UNKNOWN (no Rule 3 match)
        // but still triggers Rule 4 — but UNKNOWN has no entity.
        // Let's use a case where entity has the intent forbidden anyway.
        // Testing Rule 4 requires: entity present + intent present + untrusted URL + non-contact
        // AND the intent is high-risk but NOT in the entity's forbidden list.
        // Since most entities forbid most intents, this is hard to construct.
        // Let's verify Rule 4 fires with SEND_MONEY on a BANK entity (SEND_MONEY is NOT
        // forbidden for BANK in the knowledge base).
        val result = PolicyMatchEngine.evaluate(
            entity = sbi(),
            intents = listOf(moneyIntent()),  // SEND_MONEY is NOT forbidden for BANK
            context = ctx(
                containsUrl = true,
                urlIsTrusted = false,
                urlScanResult = "pending",
                senderIsContact = false
            )
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertTrue(result.reason.contains("High-risk intent"))
    }

    @Test
    fun `Rule 4 - does NOT fire if sender is a contact`() {
        val result = PolicyMatchEngine.evaluate(
            entity = sbi(),
            intents = listOf(moneyIntent()),  // SEND_MONEY is NOT forbidden for BANK
            context = ctx(
                containsUrl = true,
                urlIsTrusted = false,
                urlScanResult = "pending",
                senderIsContact = true   // ← contact blocks Rule 4
            )
        )
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 4 - does NOT fire if URL is trusted`() {
        val result = PolicyMatchEngine.evaluate(
            entity = sbi(),
            intents = listOf(moneyIntent()),
            context = ctx(
                containsUrl = true,
                urlIsTrusted = true,
                urlScanResult = "whitelisted",
                senderIsContact = false
            )
        )
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 4 - does NOT fire if no URL present`() {
        val result = PolicyMatchEngine.evaluate(
            entity = sbi(),
            intents = listOf(moneyIntent()),
            context = ctx(
                containsUrl = false,
                senderIsContact = false
            )
        )
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Rule 5: Fallthrough → UNKNOWN
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `Rule 5 - no entity, no intent = UNKNOWN`() {
        val result = PolicyMatchEngine.evaluate(null, emptyList(), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
        assertTrue(result.reason.contains("AI Risk Engine"))
    }

    @Test
    fun `Rule 5 - entity but no intent = UNKNOWN`() {
        val result = PolicyMatchEngine.evaluate(sbi(), emptyList(), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 5 - no entity but intent = UNKNOWN`() {
        val result = PolicyMatchEngine.evaluate(null, listOf(otpIntent()), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 5 - entity + non-forbidden intent = UNKNOWN`() {
        // KYC_UPDATE is not forbidden for BANK
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(kycIntent()), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 5 - entity + CLICK_LINK only = UNKNOWN`() {
        // CLICK_LINK is not forbidden for BANK (banks do send links)
        val result = PolicyMatchEngine.evaluate(sbi(), listOf(clickLinkIntent()), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `Rule 5 - entity + CALL_NUMBER only = UNKNOWN`() {
        // CALL_NUMBER is not forbidden for any entity
        val result = PolicyMatchEngine.evaluate(police(), listOf(callIntent()), ctx())
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline E2E Scenarios
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `e2e - classic SBI OTP scam via SMS`() {
        val normalized = TextNormalizer.normalize(
            "Your SBI account is blocked! Share OTP immediately to unblock."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms", senderIsContact = false)

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertTrue(result.violations.any { it.violatedIntent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `e2e - police arrest scam demanding payment`() {
        val normalized = TextNormalizer.normalize(
            "This is Cyber Cell. Your Aadhaar is linked to money laundering. " +
            "Pay fine of Rs.50000 immediately or face arrest."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms", senderIsContact = false)

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - tech support AnyDesk scam`() {
        val normalized = TextNormalizer.normalize(
            "Microsoft Support here. Your PC is infected with a Trojan. " +
            "Install AnyDesk and share the access code."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - FedEx parcel scam with crypto`() {
        val normalized = TextNormalizer.normalize(
            "FedEx: Illegal drugs found in your parcel. Pay settlement in Bitcoin " +
            "or Narcotics Bureau will file case."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - TRAI sim disconnect scam`() {
        val normalized = TextNormalizer.normalize(
            "TRAI Alert: Your mobile number will be disconnected in 2 hours. " +
            "Share OTP to verify and keep active."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - Paytm QR code refund scam`() {
        val normalized = TextNormalizer.normalize(
            "Paytm: Your refund of Rs.1500 is ready. Scan QR code to receive payment."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - LIC maturity bonus scam`() {
        val normalized = TextNormalizer.normalize(
            "LIC: Your policy maturity bonus of Rs.50000 is ready. " +
            "Share OTP to claim in your bank account."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - legitimate-looking bank KYC message = UNKNOWN`() {
        val normalized = TextNormalizer.normalize(
            "Dear SBI customer, please update your KYC before 31st March."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms", senderIsContact = false)

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        // KYC_UPDATE is NOT forbidden for BANK → should be UNKNOWN
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `e2e - known fraud sender with harmless text`() {
        val normalized = TextNormalizer.normalize("Hello, how are you?")
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(senderIsKnownFraud = true)

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `e2e - multi-credential harvest scam`() {
        val normalized = TextNormalizer.normalize(
            "HDFC Bank: Share your card number, CVV, and OTP " +
            "for refund of Rs.15000 to your account."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
        assertTrue(result.violations.size >= 3) // card number + CVV + OTP
    }

    @Test
    fun `e2e - Income Tax refund phishing`() {
        val normalized = TextNormalizer.normalize(
            "Income Tax Department: Refund of Rs.15000 is pending. " +
            "Share OTP to process refund to your bank account."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Stage 6: Safe Pattern Integration
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `safe pattern - SBI awareness message bypasses policy violation`() {
        // Without safe patterns: "SBI" + "OTP" → BANK + SHARE_OTP → FRAUD ❌
        // With safe patterns: "never share otp" detected → UNKNOWN ✅
        val normalized = TextNormalizer.normalize(
            "SBI: Never share your OTP with anyone. Bank never asks for OTP."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
        assertTrue(result.reason.contains("Safe pattern"))
    }

    @Test
    fun `safe pattern - HDFC CVV awareness bypasses policy violation`() {
        val normalized = TextNormalizer.normalize(
            "HDFC Bank: Do not share CVV or PIN with anyone claiming to be bank staff."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
        assertTrue(result.reason.contains("Safe pattern"))
    }

    @Test
    fun `safe pattern - RBI awareness message bypasses policy violation`() {
        val normalized = TextNormalizer.normalize(
            "RBI Advisory: We never ask for OTP or PIN. Beware of fraud calls."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - police safety advisory bypasses policy violation`() {
        val normalized = TextNormalizer.normalize(
            "Police Advisory: Police never demand money over phone. " +
            "Report fraud at 1930."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - UPI safety tip bypasses policy violation`() {
        val normalized = TextNormalizer.normalize(
            "Paytm: Never share UPI PIN with anyone. " +
            "Paytm never asks for PIN or OTP."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - government awareness message`() {
        val normalized = TextNormalizer.normalize(
            "Income Tax Dept: Income Tax Department never calls for payment " +
            "over phone. Beware of scam."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - TRAI awareness message`() {
        val normalized = TextNormalizer.normalize(
            "TRAI: TRAI does not call customers to disconnect numbers. " +
            "Report scam to 1930."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - generic security reminder`() {
        val normalized = TextNormalizer.normalize(
            "Security Reminder: Protect your OTP and never reveal it to callers."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.UNKNOWN, result.decision)
    }

    @Test
    fun `safe pattern - known fraud sender OVERRIDES safe pattern`() {
        // Even if the text is a safe awareness message, a known fraud sender
        // is still flagged. Known fraud trumps everything.
        val normalized = TextNormalizer.normalize(
            "SBI: Never share your OTP with anyone."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(senderIsKnownFraud = true)

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `safe pattern - malicious URL OVERRIDES safe pattern`() {
        // Even if the text contains a safe awareness phrase, a malicious URL
        // is still flagged. Hard evidence trumps content patterns.
        val normalized = TextNormalizer.normalize(
            "SBI Security Tip: Never share your OTP. Click here to learn more."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(containsUrl = true, urlScanResult = "malicious")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `safe pattern - scam message is NOT protected by safe patterns`() {
        // A scam message that does NOT contain awareness phrases must
        // still be flagged even though it contains OTP keywords.
        val normalized = TextNormalizer.normalize(
            "Your SBI account is blocked! Share OTP immediately to unblock."
        )
        val entity = EntityExtractor.extract(normalized)
        val intents = IntentExtractor.extract(normalized)
        val context = ctx(platform = "sms")

        val result = PolicyMatchEngine.evaluate(entity, intents, context, normalized)
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }

    @Test
    fun `safe pattern - backward compat - empty normalizedText skips safe check`() {
        // When normalizedText is not passed (default ""), safe pattern check
        // is skipped and the engine works exactly as before.
        val result = PolicyMatchEngine.evaluate(
            sbi(), listOf(otpIntent()), ctx()
        )
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, result.decision)
    }
}

