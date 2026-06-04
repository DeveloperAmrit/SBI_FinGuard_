package com.example.finguard.engine.policy

import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/**
 * Unit tests for [DeterministicPolicyEngine] — Stage 7 full pipeline.
 *
 * These are end-to-end tests that feed raw message text into the engine
 * and verify the complete [FinalPolicyOutput] including decision, violation
 * codes, claimed identity, and detected intents.
 */
class DeterministicPolicyEngineTest {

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

    private fun createMessage(
        content: String,
        platform: String? = "TELECOM",
        type: String = "SMS",
        isContact: Boolean = false,
        isFraud: Boolean = false,
        isHistoricallySuspicious: Boolean = false
    ) = CommunicationEntity(
        id = UUID.randomUUID().toString(),
        type = type,
        platform = platform,
        senderId = "9876543210",
        senderName = null,
        content = content,
        contentUplink = null,
        contentDownlink = null,
        timestamp = System.currentTimeMillis(),
        processingStatus = "COMPLETED",
        isSuspicious = true,
        isHistoricallySuspicious = isHistoricallySuspicious,
        isContact = isContact,
        isFraud = isFraud,
        finalClassification = null,
        finalRiskScore = 0,
        centralSuspiciousId = null,
        createdAt = System.currentTimeMillis()
    )

    private fun createUrl(scanStatus: String) = UrlEntity(
        id = UUID.randomUUID().toString(),
        messageId = UUID.randomUUID().toString(),
        url = "https://example.com",
        domain = "example.com",
        scanStatus = scanStatus,
        centralSuspiciousId = null
    )

    // ═══════════════════════════════════════════════════════════════════
    //  Decision Examples from Spec
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `Example 1 - SBI support share OTP = HIGH_CONFIDENCE_FRAUD + BANK_NO_OTP`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI support: share your OTP immediately",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertNotNull(output.claimedIdentity)
        assertEquals(EntityCategory.BANK, output.claimedIdentity!!.category)
        assertEquals("SBI", output.claimedIdentity!!.name)
        assertTrue(output.detectedIntents.contains(ScamIntent.SHARE_OTP))
        assertTrue(output.violations.any { it.policy == "BANK_NO_OTP" })
        assertEquals(100, output.violations.first { it.policy == "BANK_NO_OTP" }.severity)
    }

    @Test
    fun `Example 2 - Never share OTP awareness = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Never share your OTP with anyone",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
        assertNull(output.claimedIdentity)
        assertTrue(output.detectedIntents.isEmpty())
        assertTrue(output.violations.isEmpty())
    }

    @Test
    fun `Example 3 - Cyber Cell pay fine via UPI = HIGH_CONFIDENCE_FRAUD + POLICE_NO_PAYMENT`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Cyber Cell: pay fine via UPI immediately",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertNotNull(output.claimedIdentity)
        assertEquals(EntityCategory.POLICE, output.claimedIdentity!!.category)
        assertTrue(output.violations.any { it.policy == "POLICE_NO_PAYMENT" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline: BANK Scams
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `BANK + OTP scam - full output verification`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Your SBI account is blocked! Share OTP immediately to unblock.",
            ctx(platform = "sms")
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.BANK, output.claimedIdentity?.category)
        assertEquals("SBI", output.claimedIdentity?.name)
        assertTrue(ScamIntent.SHARE_OTP in output.detectedIntents)
        assertTrue(output.violations.any { it.policy == "BANK_NO_OTP" })
        assertTrue(output.violations.all { it.severity == 100 })
        assertTrue(output.reason.contains("Policy violation"))
    }

    @Test
    fun `BANK + CVV scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "HDFC Bank: Enter your CVV to verify your card.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "BANK_NO_CVV" })
    }

    @Test
    fun `BANK + UPI PIN scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "ICICI Bank: Share your UPI PIN to process your refund.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "BANK_NO_UPI_PIN" })
    }

    @Test
    fun `BANK + remote app scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI Technical Dept: Install AnyDesk for account recovery.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "BANK_NO_REMOTE_APP" })
    }

    @Test
    fun `BANK + multi-credential harvest scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "HDFC Bank: Share your card number, CVV, and OTP for refund.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.size >= 3)
        assertTrue(output.violations.any { it.policy == "BANK_NO_OTP" })
        assertTrue(output.violations.any { it.policy == "BANK_NO_CVV" })
        assertTrue(output.violations.any { it.policy == "BANK_NO_CARD_NUMBER" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline: POLICE / LAW ENFORCEMENT Scams
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `POLICE + payment scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "This is Cyber Cell. Your Aadhaar is linked to money laundering. " +
            "Pay fine of Rs.50000 immediately.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.POLICE, output.claimedIdentity?.category)
        assertTrue(output.violations.any { it.policy == "POLICE_NO_PAYMENT" })
    }

    @Test
    fun `CBI + crypto payment scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "CBI Notice: Your bank accounts are under investigation. " +
            "Send Bitcoin payment to clear charges.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.CBI, output.claimedIdentity?.category)
        assertTrue(output.violations.any { it.policy == "CBI_NO_CRYPTO" })
    }

    @Test
    fun `POLICE + remote app scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Crime Branch: Install TeamViewer for digital arrest verification.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "POLICE_NO_REMOTE_APP" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline: GOVERNMENT Scams
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `GOVERNMENT + OTP scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Income Tax Department: Share OTP to process your refund of Rs.15000.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.GOVERNMENT, output.claimedIdentity?.category)
        assertTrue(output.violations.any { it.policy == "GOVERNMENT_NO_OTP" })
    }

    @Test
    fun `GOVERNMENT + payment scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "TRAI: Your sim will be disconnected. Pay fine of Rs.2000 to keep active.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "GOVERNMENT_NO_PAYMENT" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline: DELIVERY / TECH_SUPPORT Scams
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `DELIVERY + crypto scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "FedEx: Illegal parcel seized by customs. Pay Bitcoin to settle.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.DELIVERY, output.claimedIdentity?.category)
        assertTrue(output.violations.any { it.policy == "DELIVERY_NO_CRYPTO" })
    }

    @Test
    fun `TECH_SUPPORT + remote app + gift card scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Microsoft Support: Your PC is infected! Install AnyDesk now. " +
            "Buy a Google Play card to pay for the cleanup service.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.TECH_SUPPORT, output.claimedIdentity?.category)
        assertTrue(output.violations.any { it.policy == "TECH_SUPPORT_NO_REMOTE_APP" })
        assertTrue(output.violations.any { it.policy == "TECH_SUPPORT_NO_GIFT_CARD" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Full Pipeline: UPI / ECOMMERCE / INSURANCE
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `UPI_PAYMENT + QR scan scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Paytm: Scan QR code to receive your cashback of Rs.500.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "UPI_PAYMENT_NO_QR_SCAN" })
    }

    @Test
    fun `ECOMMERCE + CVV scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Amazon Customer Care: Enter your CVV to process refund for order #12345.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "ECOMMERCE_NO_CVV" })
    }

    @Test
    fun `INSURANCE + OTP scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "LIC: Share OTP to claim your policy bonus of Rs.50000.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "INSURANCE_NO_OTP" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Safe Pattern Bypass (Stage 6 integration)
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `safe pattern - SBI awareness message = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI: Never share your OTP with anyone. Bank never asks for OTP.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
        assertNull(output.claimedIdentity)
        assertTrue(output.violations.isEmpty())
    }

    @Test
    fun `safe pattern - HDFC CVV awareness = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "HDFC Bank Alert: Do not share CVV or PIN with anyone.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `safe pattern - RBI awareness = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "RBI: We never ask for OTP, PIN, or password. Beware of fraud.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `safe pattern - police awareness = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Police Advisory: Police never demand money over phone. Report fraud at 1930.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `safe pattern - cyber crime helpline = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Report fraud at 1930. Cyber Crime Helpline. Stay alert, stay safe.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Known Fraud / Malicious URL Overrides
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `known fraud sender overrides everything`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Hello, how are you?",  // harmless text
            ctx(senderIsKnownFraud = true)
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "KNOWN_FRAUD_SIGNAL" })
    }

    @Test
    fun `malicious URL overrides everything`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Check this out",  // harmless text
            ctx(containsUrl = true, urlScanResult = "malicious")
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "KNOWN_FRAUD_SIGNAL" })
    }

    @Test
    fun `known fraud sender overrides safe pattern`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI: Never share your OTP with anyone.",
            ctx(senderIsKnownFraud = true)
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  UNKNOWN Scenarios (forwarded to AI Risk Engine)
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `no entity + no intent = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Hello, how are you doing today?",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
        assertTrue(output.violations.isEmpty())
    }

    @Test
    fun `entity but no forbidden intent = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Dear SBI customer, please update your KYC before 31st March.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `intent but no entity = UNKNOWN`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Please share OTP to verify your identity.",
            ctx()
        )

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  DB Entity Integration (CommunicationEntity + UrlEntity)
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `DB integration - scam message with no URL`() {
        val message = createMessage(
            content = "SBI support: share your OTP immediately",
            isContact = false,
            isFraud = false
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "BANK_NO_OTP" })
    }

    @Test
    fun `DB integration - scam message with malicious URL`() {
        val message = createMessage(
            content = "HDFC: Click here to update your account",
            isContact = false,
            isFraud = false
        )
        val url = createUrl("MALICIOUS")

        val output = DeterministicPolicyEngine.evaluate(message, url)

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
    }

    @Test
    fun `DB integration - known fraud sender`() {
        val message = createMessage(
            content = "Hello, how are you?",
            isFraud = true
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
    }

    @Test
    fun `DB integration - historically suspicious sender is NOT automatic fraud`() {
        val message = createMessage(
            content = "Check this offer!",
            isHistoricallySuspicious = true
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        // Being historically suspicious does NOT mean fraud — forward to AI
        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `DB integration - safe awareness message`() {
        val message = createMessage(
            content = "SBI: Never share your OTP with anyone. Bank never asks for OTP.",
            isContact = false
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `DB integration - legitimate message = UNKNOWN`() {
        val message = createMessage(
            content = "Your account balance is Rs.15000. Thank you for banking with SBI.",
            isContact = false
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        assertEquals(PolicyEngineResult.UNKNOWN, output.decision)
    }

    @Test
    fun `DB integration - WhatsApp scam`() {
        val message = createMessage(
            content = "I am from Income Tax Dept. Share OTP to get refund of Rs.50000.",
            platform = "WHATSAPP",
            type = "SOCIAL_MEDIA"
        )

        val output = DeterministicPolicyEngine.evaluate(message, null)

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertTrue(output.violations.any { it.policy == "GOVERNMENT_NO_OTP" })
    }

    // ═══════════════════════════════════════════════════════════════════
    //  ViolationCodeMapper Unit Tests
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `violation code - BANK_NO_OTP`() {
        assertEquals("BANK_NO_OTP",
            ViolationCodeMapper.code(EntityCategory.BANK, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `violation code - BANK_NO_CVV`() {
        assertEquals("BANK_NO_CVV",
            ViolationCodeMapper.code(EntityCategory.BANK, ScamIntent.SHARE_CVV))
    }

    @Test
    fun `violation code - BANK_NO_UPI_PIN`() {
        assertEquals("BANK_NO_UPI_PIN",
            ViolationCodeMapper.code(EntityCategory.BANK, ScamIntent.SHARE_UPI_PIN))
    }

    @Test
    fun `violation code - POLICE_NO_PAYMENT`() {
        assertEquals("POLICE_NO_PAYMENT",
            ViolationCodeMapper.code(EntityCategory.POLICE, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `violation code - CBI_NO_CRYPTO`() {
        assertEquals("CBI_NO_CRYPTO",
            ViolationCodeMapper.code(EntityCategory.CBI, ScamIntent.CRYPTO_PAYMENT))
    }

    @Test
    fun `violation code - TECH_SUPPORT_NO_REMOTE_APP`() {
        assertEquals("TECH_SUPPORT_NO_REMOTE_APP",
            ViolationCodeMapper.code(EntityCategory.TECH_SUPPORT, ScamIntent.INSTALL_REMOTE_APP))
    }

    @Test
    fun `violation code - GOVERNMENT_NO_PAYMENT`() {
        assertEquals("GOVERNMENT_NO_PAYMENT",
            ViolationCodeMapper.code(EntityCategory.GOVERNMENT, ScamIntent.SEND_MONEY))
    }

    @Test
    fun `violation code - DELIVERY_NO_CRYPTO`() {
        assertEquals("DELIVERY_NO_CRYPTO",
            ViolationCodeMapper.code(EntityCategory.DELIVERY, ScamIntent.CRYPTO_PAYMENT))
    }

    @Test
    fun `violation code - INSURANCE_NO_OTP`() {
        assertEquals("INSURANCE_NO_OTP",
            ViolationCodeMapper.code(EntityCategory.INSURANCE, ScamIntent.SHARE_OTP))
    }

    @Test
    fun `violation code - UPI_PAYMENT_NO_QR_SCAN`() {
        assertEquals("UPI_PAYMENT_NO_QR_SCAN",
            ViolationCodeMapper.code(EntityCategory.UPI_PAYMENT, ScamIntent.SCAN_QR))
    }

    @Test
    fun `violation code - ECOMMERCE_NO_REMOTE_APP`() {
        assertEquals("ECOMMERCE_NO_REMOTE_APP",
            ViolationCodeMapper.code(EntityCategory.ECOMMERCE, ScamIntent.INSTALL_REMOTE_APP))
    }

    @Test
    fun `violation code - TELECOM_NO_GIFT_CARD`() {
        assertEquals("TELECOM_NO_GIFT_CARD",
            ViolationCodeMapper.code(EntityCategory.TELECOM, ScamIntent.GIFT_CARD))
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Complex Real-World Scenarios
    // ═══════════════════════════════════════════════════════════════════

    @Test
    fun `complex - digital arrest scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "This is CBI. Your Aadhaar number is being used for money laundering. " +
            "A warrant has been issued. Install AnyDesk for verification. " +
            "Pay Rs.200000 via UPI to settle the case.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.CBI, output.claimedIdentity?.category)
        // Should detect multiple violations: payment + remote app
        assertTrue(output.violations.size >= 2)
    }

    @Test
    fun `complex - phishing with leet speak`() {
        // Note: 1→l in the leet map, so we use @ and 0 substitutions instead
        // "SBI B@NK" → "sbi bank" after normalization
        val output = DeterministicPolicyEngine.evaluate(
            "SBI B@NK: Y0ur @cc0unt is bl0ck3d! Sh@r3 0TP imm3di@t3ly!",
            ctx()
        )

        // Normalizer turns @→a, 0→o, 3→e: "sbi bank your account is blocked share otp immediately"
        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
    }

    @Test
    fun `complex - Hindi scam message`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI se bol rahe hain. Aapka khata block ho gaya hai. OTP bhejo turant.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        assertEquals(EntityCategory.BANK, output.claimedIdentity?.category)
        assertTrue(ScamIntent.SHARE_OTP in output.detectedIntents)
    }

    @Test
    fun `complex - Narcotics Bureau parcel scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "Narcotics Bureau: Drugs found in your FedEx parcel from Thailand. " +
            "Pay settlement of Rs.100000 in Bitcoin or face 10 years imprisonment.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
        // Should detect DELIVERY entity (FedEx) + CRYPTO_PAYMENT + SEND_MONEY
    }

    @Test
    fun `complex - WhatsApp investment scam`() {
        val output = DeterministicPolicyEngine.evaluate(
            "SBI Mutual Funds: Guaranteed 500% return! " +
            "Send payment of Rs.10000 to join. Use Bitcoin for faster processing.",
            ctx()
        )

        assertEquals(PolicyEngineResult.HIGH_CONFIDENCE_FRAUD, output.decision)
    }
}
