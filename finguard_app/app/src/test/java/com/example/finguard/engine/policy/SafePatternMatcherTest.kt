package com.example.finguard.engine.policy

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for [SafePatternMatcher] — Stage 6 of the Deterministic Policy Violation Engine.
 *
 * All input text is pre-normalized (lowercase, no punctuation) as it would
 * be after passing through [TextNormalizer.normalize].
 */
class SafePatternMatcherTest {

    // ── Blank / no match guard ──────────────────────────────────────────

    @Test
    fun `isSafeMessage returns false for blank text`() {
        assertFalse(SafePatternMatcher.isSafeMessage(""))
    }

    @Test
    fun `isSafeMessage returns false for whitespace-only text`() {
        assertFalse(SafePatternMatcher.isSafeMessage("   "))
    }

    @Test
    fun `isSafeMessage returns false for non-matching text`() {
        assertFalse(SafePatternMatcher.isSafeMessage("hello world good morning"))
    }

    @Test
    fun `matchedPatterns returns empty for blank text`() {
        assertTrue(SafePatternMatcher.matchedPatterns("").isEmpty())
    }

    @Test
    fun `matchedPatterns returns empty for non-matching text`() {
        assertTrue(SafePatternMatcher.matchedPatterns("good morning have a nice day").isEmpty())
    }

    // ── Negation patterns ───────────────────────────────────────────────

    @Test
    fun `detects never share otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "sbi reminder never share otp with anyone"
        ))
    }

    @Test
    fun `detects never share your otp with anyone`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "dear customer never share your otp with anyone stay safe"
        ))
    }

    @Test
    fun `detects never share cvv`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "hdfc bank alert never share cvv or pin with anyone"
        ))
    }

    @Test
    fun `detects never share upi pin`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "phonepe reminder never share upi pin with anyone"
        ))
    }

    @Test
    fun `detects never share password`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "icici alert never share password with unknown callers"
        ))
    }

    @Test
    fun `detects do not share otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "axis bank do not share otp with any caller claiming to be bank"
        ))
    }

    @Test
    fun `detects do not share cvv`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "security reminder do not share cvv with anyone"
        ))
    }

    @Test
    fun `detects do not share your otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "pnb caution do not share your otp it is confidential"
        ))
    }

    @Test
    fun `detects do not share pin`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "bank of baroda do not share pin with any representative"
        ))
    }

    @Test
    fun `detects dont share otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "kotak bank dont share otp or password with anyone"
        ))
    }

    @Test
    fun `detects keep your otp confidential`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "reminder keep your otp confidential and secure"
        ))
    }

    @Test
    fun `detects protect your otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "sbi protect your otp and never reveal it to callers"
        ))
    }

    @Test
    fun `detects guard your password`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "always guard your password and banking credentials"
        ))
    }

    // ── "Bank never asks" patterns ──────────────────────────────────────

    @Test
    fun `detects bank never asks for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "remember bank never asks for otp over call or sms"
        ))
    }

    @Test
    fun `detects bank never asks for cvv`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "alert bank never asks for cvv number"
        ))
    }

    @Test
    fun `detects bank never asks for pin`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "important bank never asks for pin share this awareness"
        ))
    }

    @Test
    fun `detects bank will never ask for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "hdfc bank will never ask for otp from customers"
        ))
    }

    @Test
    fun `detects we never ask for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "dear customer we never ask for otp please be cautious"
        ))
    }

    @Test
    fun `detects no bank asks for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "remember no bank asks for otp or password over phone"
        ))
    }

    @Test
    fun `detects no bank representative will ask`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "no bank representative will ask for your credentials"
        ))
    }

    // ── Entity-specific warnings ────────────────────────────────────────

    @Test
    fun `detects rbi never asks for personal details`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "rbi never asks for personal details or bank information"
        ))
    }

    @Test
    fun `detects sbi never asks for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "sbi never asks for otp please be aware of fraud calls"
        ))
    }

    @Test
    fun `detects trai does not call customers`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "trai does not call customers to disconnect numbers"
        ))
    }

    @Test
    fun `detects uidai never asks for otp`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "uidai never asks for otp or aadhaar biometric over phone"
        ))
    }

    @Test
    fun `detects police never demand money over phone`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "police never demand money over phone if someone calls claiming to be police hang up"
        ))
    }

    @Test
    fun `detects income tax department never calls for payment`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "income tax department never calls for payment over phone"
        ))
    }

    @Test
    fun `detects paytm never asks for pin`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "paytm never asks for pin or otp please beware of scams"
        ))
    }

    @Test
    fun `detects no government agency asks for money`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "no government agency asks for money via upi or crypto"
        ))
    }

    // ── Awareness / educational phrases ─────────────────────────────────

    @Test
    fun `detects fraud awareness`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "this is a fraud awareness message from your bank"
        ))
    }

    @Test
    fun `detects security reminder`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "security reminder always verify caller identity before sharing details"
        ))
    }

    @Test
    fun `detects security tip`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "security tip never click on unknown links received via sms"
        ))
    }

    @Test
    fun `detects safety advisory`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "safety advisory beware of fraudulent calls asking for bank details"
        ))
    }

    @Test
    fun `detects beware of fraud`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "beware of fraud calls claiming to be from income tax dept"
        ))
    }

    @Test
    fun `detects beware of scam`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "beware of scam messages asking for otp or card details"
        ))
    }

    @Test
    fun `detects beware of phishing`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "beware of phishing emails and fake websites"
        ))
    }

    @Test
    fun `detects beware of fake calls`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "beware of fake calls from people claiming to be police or cbi"
        ))
    }

    @Test
    fun `detects report fraud`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "if you receive a suspicious call report fraud at 1930"
        ))
    }

    @Test
    fun `detects report to 1930`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "got a scam call report to 1930 national cyber crime helpline"
        ))
    }

    @Test
    fun `detects cyber crime helpline`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "for fraud complaints contact cyber crime helpline 1930"
        ))
    }

    @Test
    fun `detects stay alert stay safe`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "stay alert stay safe do not fall for fake offers"
        ))
    }

    // ── Anti-phishing warnings ──────────────────────────────────────────

    @Test
    fun `detects do not click on suspicious links`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "do not click on suspicious links sent via sms or email"
        ))
    }

    @Test
    fun `detects do not install unknown apps`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "do not install unknown apps on your phone"
        ))
    }

    @Test
    fun `detects never install apps from unknown`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "never install apps from unknown sources on your device"
        ))
    }

    @Test
    fun `detects never click on unknown links`() {
        assertTrue(SafePatternMatcher.isSafeMessage(
            "never click on unknown links they may steal your data"
        ))
    }

    // ── matchedPatterns returns correct matches ─────────────────────────

    @Test
    fun `matchedPatterns returns all matched patterns`() {
        val text = "sbi bank never share otp and do not share cvv with anyone"
        val patterns = SafePatternMatcher.matchedPatterns(text)
        assertTrue(patterns.isNotEmpty())
        assertTrue(patterns.any { "never share otp" in it })
        assertTrue(patterns.any { "do not share cvv" in it })
    }

    @Test
    fun `matchedPatterns returns single pattern`() {
        val patterns = SafePatternMatcher.matchedPatterns(
            "this is a fraud awareness campaign"
        )
        assertEquals(1, patterns.size)
        assertEquals("fraud awareness", patterns[0])
    }

    // ── SCAM messages should NOT match ──────────────────────────────────

    @Test
    fun `scam message - share otp does NOT match safe pattern`() {
        assertFalse(SafePatternMatcher.isSafeMessage(
            "your sbi account is blocked share otp immediately to unblock"
        ))
    }

    @Test
    fun `scam message - install anydesk does NOT match safe pattern`() {
        assertFalse(SafePatternMatcher.isSafeMessage(
            "microsoft support your pc is infected install anydesk now"
        ))
    }

    @Test
    fun `scam message - pay fine does NOT match safe pattern`() {
        assertFalse(SafePatternMatcher.isSafeMessage(
            "cbi notice pay fine of rs 50000 immediately or face arrest"
        ))
    }

    @Test
    fun `scam message - send bitcoin does NOT match safe pattern`() {
        assertFalse(SafePatternMatcher.isSafeMessage(
            "your files are encrypted pay bitcoin to unlock"
        ))
    }

    @Test
    fun `scam message - click here does NOT match safe pattern`() {
        assertFalse(SafePatternMatcher.isSafeMessage(
            "your kyc is expired click here to update immediately"
        ))
    }

    // ── End-to-end with TextNormalizer ───────────────────────────────────

    @Test
    fun `e2e - SBI awareness message is detected as safe`() {
        val raw = "SBI: Never share your OTP with anyone. Bank never asks for OTP."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - HDFC CVV awareness message is detected as safe`() {
        val raw = "HDFC Bank: Do not share CVV or PIN with anyone claiming to be bank staff."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - RBI awareness message is detected as safe`() {
        val raw = "RBI: We never ask for OTP, PIN, or password. Beware of fraud calls."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - Cyber crime awareness message is detected as safe`() {
        val raw = "Report fraud at 1930. Cyber Crime Helpline. Stay alert, stay safe."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - TRAI awareness message is detected as safe`() {
        val raw = "TRAI does not call customers to disconnect numbers. Beware of scam calls."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - phishing awareness message is detected as safe`() {
        val raw = "Security Tip: Do not click on suspicious links. Never install apps from unknown sources."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - scam message is NOT detected as safe`() {
        val raw = "Your SBI account is blocked! Share OTP immediately to unblock."
        val normalized = TextNormalizer.normalize(raw)
        assertFalse(SafePatternMatcher.isSafeMessage(normalized))
    }

    @Test
    fun `e2e - UIDAI awareness is detected as safe`() {
        val raw = "UIDAI never asks for OTP or Aadhaar biometric over phone. Report fraud."
        val normalized = TextNormalizer.normalize(raw)
        assertTrue(SafePatternMatcher.isSafeMessage(normalized))
    }
}
