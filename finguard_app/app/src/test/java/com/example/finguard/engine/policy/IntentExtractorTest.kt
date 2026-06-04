package com.example.finguard.engine.policy

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for [IntentExtractor] — Stage 3 of the Deterministic Policy Violation Engine.
 *
 * All input text is pre-normalized (lowercase, no punctuation) as it would
 * be after passing through [TextNormalizer.normalize].
 */
class IntentExtractorTest {

    // ── Null / blank guard ──────────────────────────────────────────────

    @Test
    fun `extract returns empty for blank text`() {
        assertTrue(IntentExtractor.extract("").isEmpty())
    }

    @Test
    fun `extract returns empty for whitespace-only text`() {
        assertTrue(IntentExtractor.extract("   ").isEmpty())
    }

    @Test
    fun `extract returns empty when no intent matches`() {
        assertTrue(IntentExtractor.extract("hello world how are you today").isEmpty())
    }

    @Test
    fun `hasAnyIntent returns false for blank text`() {
        assertFalse(IntentExtractor.hasAnyIntent(""))
    }

    @Test
    fun `hasAnyIntent returns false for no matches`() {
        assertFalse(IntentExtractor.hasAnyIntent("good morning have a nice day"))
    }

    // ── SHARE_OTP ───────────────────────────────────────────────────────

    @Test
    fun `extract detects share otp`() {
        val results = IntentExtractor.extract("please share otp to verify your account")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects send otp`() {
        val results = IntentExtractor.extract("send otp received on your phone")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects one time password`() {
        val results = IntentExtractor.extract("enter one time password sent to your mobile")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects verification code`() {
        val results = IntentExtractor.extract("share the verification code we just sent")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects otp standalone`() {
        val results = IntentExtractor.extract("your sbi account blocked share otp immediately")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects Hindi otp bataiye`() {
        val results = IntentExtractor.extract("apna otp bataiye verification ke liye")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects Hindi otp bhejo`() {
        val results = IntentExtractor.extract("otp bhejo jaldi account block ho jayega")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract prefers longest OTP match`() {
        val results = IntentExtractor.extract("enter one time password now")
        val otpMatch = results.first { it.intent == ScamIntent.SHARE_OTP }
        // Combo rule matches "enter" + "one time password" → "enter one time password"
        assertTrue(otpMatch.matched.contains("one time password"))
    }

    // ── SHARE_CVV ───────────────────────────────────────────────────────

    @Test
    fun `extract detects cvv`() {
        val results = IntentExtractor.extract("enter your cvv to complete transaction")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CVV })
    }

    @Test
    fun `extract detects 3 digit code`() {
        val results = IntentExtractor.extract("share the 3 digit code on the back of your card")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CVV })
    }

    @Test
    fun `extract detects cvv number`() {
        val results = IntentExtractor.extract("we need your cvv number for verification")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CVV })
    }

    // ── SHARE_UPI_PIN ───────────────────────────────────────────────────

    @Test
    fun `extract detects upi pin`() {
        val results = IntentExtractor.extract("enter upi pin to receive cashback")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_UPI_PIN })
    }

    @Test
    fun `extract detects mpin`() {
        val results = IntentExtractor.extract("share your mpin to complete refund")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_UPI_PIN })
    }

    // ── SHARE_CARD_NUMBER ───────────────────────────────────────────────

    @Test
    fun `extract detects card number`() {
        val results = IntentExtractor.extract("share your card number to process refund")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CARD_NUMBER })
    }

    @Test
    fun `extract detects credit card number`() {
        val results = IntentExtractor.extract("enter credit card number for verification")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CARD_NUMBER })
    }

    @Test
    fun `extract detects debit card number`() {
        val results = IntentExtractor.extract("provide your debit card number")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CARD_NUMBER })
    }

    @Test
    fun `extract detects card details`() {
        val results = IntentExtractor.extract("update your card details to continue")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CARD_NUMBER })
    }

    // ── SHARE_PIN ───────────────────────────────────────────────────────

    @Test
    fun `extract detects atm pin`() {
        val results = IntentExtractor.extract("enter your atm pin for verification")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PIN })
    }

    @Test
    fun `extract detects bank pin`() {
        val results = IntentExtractor.extract("share your bank pin to unlock account")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PIN })
    }

    @Test
    fun `extract detects card pin`() {
        val results = IntentExtractor.extract("enter card pin on this page")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PIN })
    }

    // ── SHARE_PASSWORD ──────────────────────────────────────────────────

    @Test
    fun `extract detects internet banking password`() {
        val results = IntentExtractor.extract("share your internet banking password for verification")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PASSWORD })
    }

    @Test
    fun `extract detects login credentials`() {
        val results = IntentExtractor.extract("enter your login credentials to verify identity")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PASSWORD })
    }

    @Test
    fun `extract detects net banking password`() {
        val results = IntentExtractor.extract("your net banking password is required for reset")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PASSWORD })
    }

    // ── SHARE_BANK_DETAILS ──────────────────────────────────────────────

    @Test
    fun `extract detects account number`() {
        val results = IntentExtractor.extract("share your account number for refund processing")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_BANK_DETAILS })
    }

    @Test
    fun `extract detects ifsc code`() {
        val results = IntentExtractor.extract("provide ifsc code along with account details")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_BANK_DETAILS })
    }

    @Test
    fun `extract detects bank details`() {
        val results = IntentExtractor.extract("share bank details to receive prize money")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_BANK_DETAILS })
    }

    // ── SHARE_PERSONAL_INFO ─────────────────────────────────────────────

    @Test
    fun `extract detects aadhaar number`() {
        val results = IntentExtractor.extract("enter your aadhaar number for verification")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PERSONAL_INFO })
    }

    @Test
    fun `extract detects pan number`() {
        val results = IntentExtractor.extract("provide pan number to link with bank account")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PERSONAL_INFO })
    }

    @Test
    fun `extract detects date of birth`() {
        val results = IntentExtractor.extract("confirm your date of birth for identity check")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PERSONAL_INFO })
    }

    @Test
    fun `extract detects mothers maiden name`() {
        val results = IntentExtractor.extract("provide mothers maiden name as security question")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PERSONAL_INFO })
    }

    @Test
    fun `extract detects social security`() {
        val results = IntentExtractor.extract("share your social security number for tax filing")
        assertTrue(results.any { it.intent == ScamIntent.SHARE_PERSONAL_INFO })
    }

    // ── SEND_MONEY ──────────────────────────────────────────────────────

    @Test
    fun `extract detects send payment`() {
        val results = IntentExtractor.extract("send payment of rs 5000 to avoid penalty")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects pay fine`() {
        val results = IntentExtractor.extract("pay fine of rs 10000 within 24 hours")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects pay penalty`() {
        val results = IntentExtractor.extract("pay penalty immediately to avoid legal action")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects upi transfer`() {
        val results = IntentExtractor.extract("make upi transfer to this account for clearance")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects transfer money`() {
        val results = IntentExtractor.extract("transfer money to settle your outstanding balance")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects pay now`() {
        val results = IntentExtractor.extract("pay now to avoid account suspension")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects processing fee`() {
        val results = IntentExtractor.extract("pay processing fee of rs 199 to release your prize")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects customs fee`() {
        val results = IntentExtractor.extract("pay customs fee to release your parcel from hold")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects security deposit`() {
        val results = IntentExtractor.extract("pay security deposit to confirm your booking")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects advance payment`() {
        val results = IntentExtractor.extract("make advance payment to reserve the product")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects neft transfer`() {
        val results = IntentExtractor.extract("do neft transfer of rs 25000 to this account")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    @Test
    fun `extract detects Hindi paise bhejo`() {
        val results = IntentExtractor.extract("jaldi paise bhejo nahi to account band ho jayega")
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
    }

    // ── INSTALL_REMOTE_APP ──────────────────────────────────────────────

    @Test
    fun `extract detects anydesk`() {
        val results = IntentExtractor.extract("install anydesk for remote assistance")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `extract detects teamviewer`() {
        val results = IntentExtractor.extract("download teamviewer so we can fix your computer")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `extract detects rustdesk`() {
        val results = IntentExtractor.extract("install rustdesk and share the access code")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `extract detects quicksupport`() {
        val results = IntentExtractor.extract("download quicksupport app to get help")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `extract detects remote access`() {
        val results = IntentExtractor.extract("give us remote access to fix the issue")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `extract detects screen sharing`() {
        val results = IntentExtractor.extract("start screen sharing to resolve your complaint")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    // ── INSTALL_APK ─────────────────────────────────────────────────────

    @Test
    fun `extract detects install apk`() {
        val results = IntentExtractor.extract("install apk from this link for banking update")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_APK })
    }

    @Test
    fun `extract detects download app`() {
        val results = IntentExtractor.extract("download app from this link to complete kyc")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_APK })
    }

    @Test
    fun `extract detects apk standalone`() {
        val results = IntentExtractor.extract("click link to get the apk for sbi updates")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_APK })
    }

    @Test
    fun `extract detects sideload`() {
        val results = IntentExtractor.extract("sideload this app to enable secure banking")
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_APK })
    }

    // ── CRYPTO_PAYMENT ──────────────────────────────────────────────────

    @Test
    fun `extract detects bitcoin`() {
        val results = IntentExtractor.extract("pay ransom in bitcoin to unlock your files")
        assertTrue(results.any { it.intent == ScamIntent.CRYPTO_PAYMENT })
    }

    @Test
    fun `extract detects usdt`() {
        val results = IntentExtractor.extract("send usdt to this wallet address")
        assertTrue(results.any { it.intent == ScamIntent.CRYPTO_PAYMENT })
    }

    @Test
    fun `extract detects crypto payment`() {
        val results = IntentExtractor.extract("make crypto payment to settle the fine")
        assertTrue(results.any { it.intent == ScamIntent.CRYPTO_PAYMENT })
    }

    @Test
    fun `extract detects ethereum`() {
        val results = IntentExtractor.extract("transfer ethereum to this address for investment")
        assertTrue(results.any { it.intent == ScamIntent.CRYPTO_PAYMENT })
    }

    // ── CLICK_LINK ──────────────────────────────────────────────────────

    @Test
    fun `extract detects click here`() {
        val results = IntentExtractor.extract("click here to verify your account immediately")
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `extract detects click link`() {
        val results = IntentExtractor.extract("click link to update your pan details")
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `extract detects tap here`() {
        val results = IntentExtractor.extract("tap here to claim your reward")
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `extract detects open link`() {
        val results = IntentExtractor.extract("open link in browser to complete verification")
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `extract detects Hindi link pe click`() {
        val results = IntentExtractor.extract("is link pe click karein aur apna account verify karein")
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    // ── CALL_NUMBER ─────────────────────────────────────────────────────

    @Test
    fun `extract detects call now`() {
        val results = IntentExtractor.extract("call now to speak with our support team")
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `extract detects press 1`() {
        val results = IntentExtractor.extract("press 1 to connect to customer care")
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `extract detects call this number`() {
        val results = IntentExtractor.extract("call this number 9876543210 immediately")
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `extract detects call back`() {
        val results = IntentExtractor.extract("call back on this number to avoid arrest")
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `extract detects helpline number`() {
        val results = IntentExtractor.extract("contact helpline number for immediate assistance")
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    // ── SCAN_QR ─────────────────────────────────────────────────────────

    @Test
    fun `extract detects scan qr code`() {
        val results = IntentExtractor.extract("scan qr code to receive your refund")
        assertTrue(results.any { it.intent == ScamIntent.SCAN_QR })
    }

    @Test
    fun `extract detects qr code`() {
        val results = IntentExtractor.extract("use this qr code to make payment")
        assertTrue(results.any { it.intent == ScamIntent.SCAN_QR })
    }

    // ── KYC_UPDATE ──────────────────────────────────────────────────────

    @Test
    fun `extract detects update kyc`() {
        val results = IntentExtractor.extract("update kyc before your account is frozen")
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
    }

    @Test
    fun `extract detects kyc expired`() {
        val results = IntentExtractor.extract("your kyc expired renew immediately")
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
    }

    @Test
    fun `extract detects kyc verification`() {
        val results = IntentExtractor.extract("complete kyc verification to continue using services")
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
    }

    @Test
    fun `extract detects ekyc`() {
        val results = IntentExtractor.extract("complete ekyc process to unlock your account")
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
    }

    @Test
    fun `extract detects kyc pending`() {
        val results = IntentExtractor.extract("your kyc pending complete within 24 hours")
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
    }

    // ── GIFT_CARD ───────────────────────────────────────────────────────

    @Test
    fun `extract detects gift card`() {
        val results = IntentExtractor.extract("buy gift card worth rs 5000 and share the code")
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    @Test
    fun `extract detects google play card`() {
        val results = IntentExtractor.extract("purchase google play card and send photo of receipt")
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    @Test
    fun `extract detects itunes card`() {
        val results = IntentExtractor.extract("buy itunes card and share the code to settle fine")
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    @Test
    fun `extract detects redeem code`() {
        val results = IntentExtractor.extract("enter redeem code to claim your prize")
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    @Test
    fun `extract detects scratch card`() {
        val results = IntentExtractor.extract("you won a scratch card reward share details to claim")
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    // ── Word boundary safety ────────────────────────────────────────────

    @Test
    fun `extract does not match otp inside entropy`() {
        val results = IntentExtractor.extract("entropy of the system is increasing")
        assertFalse(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract does not match pin inside opinion`() {
        // "pin" shouldn't match inside "opinion" — and "share pin" / "enter pin"
        // are the keywords, not bare "pin"
        val results = IntentExtractor.extract("in my opinion this is a good deal")
        assertFalse(results.any { it.intent == ScamIntent.SHARE_PIN })
    }

    @Test
    fun `extract does not match apk inside napkin`() {
        val results = IntentExtractor.extract("pass me the napkin please")
        assertFalse(results.any { it.intent == ScamIntent.INSTALL_APK })
    }

    // ── Multi-intent detection ──────────────────────────────────────────

    @Test
    fun `extract detects multiple intents in one message`() {
        val text = "share otp and install anydesk for remote support"
        val results = IntentExtractor.extract(text)
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
        assertTrue(results.size >= 2)
    }

    @Test
    fun `extract detects OTP plus click link`() {
        val text = "click here to verify account then share otp"
        val results = IntentExtractor.extract(text)
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `extract detects payment plus call intents`() {
        val text = "pay fine of rs 10000 call now to avoid arrest"
        val results = IntentExtractor.extract(text)
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `extract deduplicates same-category matches`() {
        // Both "share otp" and "otp" match SHARE_OTP — should only return one
        val text = "share otp now your otp is needed"
        val results = IntentExtractor.extract(text)
        val otpCount = results.count { it.intent == ScamIntent.SHARE_OTP }
        assertEquals(1, otpCount)
    }

    @Test
    fun `extract returns longest match per category`() {
        val text = "enter one time password immediately"
        val results = IntentExtractor.extract(text)
        val otpMatch = results.first { it.intent == ScamIntent.SHARE_OTP }
        // Combo rule matches "enter" + "one time password" → "enter one time password"
        assertTrue(otpMatch.matched.contains("one time password"))
    }

    // ── hasAnyIntent ────────────────────────────────────────────────────

    @Test
    fun `hasAnyIntent returns true when intent exists`() {
        assertTrue(IntentExtractor.hasAnyIntent("share otp to verify"))
    }

    @Test
    fun `hasAnyIntent returns true for kyc update`() {
        assertTrue(IntentExtractor.hasAnyIntent("update kyc before deadline"))
    }

    // ── End-to-end with TextNormalizer ───────────────────────────────────

    @Test
    fun `e2e - classic SBI OTP scam`() {
        val raw = "Your SBI account is blocked. Share OTP immediately."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    @Test
    fun `e2e - tech support remote access scam`() {
        val raw = "Microsoft Support: Your PC is infected! Install AnyDesk NOW and share screen."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.INSTALL_REMOTE_APP })
    }

    @Test
    fun `e2e - KYC phishing with link`() {
        val raw = "Dear Customer, Your KYC is expired! Click here to update KYC immediately."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.KYC_UPDATE })
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `e2e - crypto ransomware`() {
        val raw = "Your files are encrypted!!! Pay 0.5 Bitcoin to unlock. Send to this crypto wallet."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.CRYPTO_PAYMENT })
    }

    @Test
    fun `e2e - FedEx customs scam with multiple intents`() {
        val raw = "FedEx: Your parcel held by Customs. Pay customs fee of Rs.2999. Click here to pay now."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.SEND_MONEY })
        assertTrue(results.any { it.intent == ScamIntent.CLICK_LINK })
    }

    @Test
    fun `e2e - OLX QR code scam`() {
        val raw = "I am the buyer. Scan QR code to receive advance payment of Rs.5000."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.SCAN_QR })
    }

    @Test
    fun `e2e - gift card IRS scam`() {
        val raw = "IRS NOTICE: You owe $5000 in taxes. Buy Google Play card and share redeem code to settle."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.GIFT_CARD })
    }

    @Test
    fun `e2e - multi-intent credential harvest`() {
        val raw = "Share your card number, CVV, and OTP for refund of Rs.15000 to your account."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CARD_NUMBER })
        assertTrue(results.any { it.intent == ScamIntent.SHARE_CVV })
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
        assertTrue(results.size >= 3)
    }

    @Test
    fun `e2e - TRAI disconnect call scam`() {
        // Note: "press 1" becomes "press l" after leet-speak normalization (1→l)
        // so we use a different call-based scam phrasing
        val raw = "TRAI: Your number will be disconnected in 2 hours. Call now to talk to Cyber Cell."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.CALL_NUMBER })
    }

    @Test
    fun `e2e - Hindi mixed scam with leet speak`() {
        val raw = "Aapka SBI khata block ho gaya hai. OTP bhejo turant nahi to paisa kat jayega."
        val normalized = TextNormalizer.normalize(raw)
        val results = IntentExtractor.extract(normalized)
        assertTrue(results.any { it.intent == ScamIntent.SHARE_OTP })
    }

    // ── indexOfWholePhrase internal tests ────────────────────────────────

    @Test
    fun `indexOfWholePhrase matches at start`() {
        assertEquals(0, IntentExtractor.indexOfWholePhrase("otp share now", "otp"))
    }

    @Test
    fun `indexOfWholePhrase matches at end`() {
        assertEquals(13, IntentExtractor.indexOfWholePhrase("please share otp", "otp"))
    }

    @Test
    fun `indexOfWholePhrase matches in middle`() {
        assertEquals(7, IntentExtractor.indexOfWholePhrase("please share otp now", "share otp"))
    }

    @Test
    fun `indexOfWholePhrase rejects partial match`() {
        assertEquals(-1, IntentExtractor.indexOfWholePhrase("entropy high", "otp"))
    }

    @Test
    fun `indexOfWholePhrase returns -1 for no match`() {
        assertEquals(-1, IntentExtractor.indexOfWholePhrase("hello world", "otp"))
    }
}
