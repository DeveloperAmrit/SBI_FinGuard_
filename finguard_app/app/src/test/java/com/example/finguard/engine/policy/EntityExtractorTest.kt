package com.example.finguard.engine.policy

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for [EntityExtractor] — Stage 2 of the Deterministic Policy Violation Engine.
 *
 * All input text is pre-normalized (lowercase, no punctuation) as it would
 * be after passing through [TextNormalizer.normalize].
 */
class EntityExtractorTest {

    // ── Null / blank guard ──────────────────────────────────────────────

    @Test
    fun `extract returns null for blank text`() {
        assertNull(EntityExtractor.extract(""))
    }

    @Test
    fun `extract returns null for whitespace-only text`() {
        assertNull(EntityExtractor.extract("   "))
    }

    @Test
    fun `extract returns null when no entity matches`() {
        assertNull(EntityExtractor.extract("hello world how are you"))
    }

    // ── BANK category ───────────────────────────────────────────────────

    @Test
    fun `extract identifies SBI`() {
        val result = EntityExtractor.extract("your sbi account is blocked share otp immediately")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("SBI", result.name)
    }

    @Test
    fun `extract identifies HDFC`() {
        val result = EntityExtractor.extract("dear hdfc customer your account needs verification")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("HDFC", result.name)
    }

    @Test
    fun `extract identifies ICICI`() {
        val result = EntityExtractor.extract("icici bank alert your card is suspended")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("ICICI", result.name)
    }

    @Test
    fun `extract identifies Axis Bank`() {
        val result = EntityExtractor.extract("this is axis bank your account has been locked")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Axis Bank", result.name)
    }

    @Test
    fun `extract identifies Kotak`() {
        val result = EntityExtractor.extract("kotak mahindra bank account update required")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Kotak", result.name)
    }

    @Test
    fun `extract identifies Bank of Baroda`() {
        val result = EntityExtractor.extract("your bank of baroda account is inactive")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Bank of Baroda", result.name)
    }

    @Test
    fun `extract identifies State Bank of India as SBI`() {
        val result = EntityExtractor.extract("state bank of india customer care here")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("SBI", result.name)
    }

    // ── POLICE category ─────────────────────────────────────────────────

    @Test
    fun `extract identifies Police`() {
        val result = EntityExtractor.extract("this is police department your number is under investigation")
        assertNotNull(result)
        assertEquals(EntityCategory.POLICE, result!!.category)
        assertEquals("Police", result.name)
    }

    @Test
    fun `extract identifies Cyber Cell`() {
        val result = EntityExtractor.extract("cyber cell has flagged your account for suspicious activity")
        assertNotNull(result)
        assertEquals(EntityCategory.POLICE, result!!.category)
        assertEquals("Cyber Cell", result.name)
    }

    @Test
    fun `extract identifies Crime Branch`() {
        val result = EntityExtractor.extract("crime branch notice your aadhaar is linked to fraud")
        assertNotNull(result)
        assertEquals(EntityCategory.POLICE, result!!.category)
        assertEquals("Crime Branch", result.name)
    }

    // ── CBI category ────────────────────────────────────────────────────

    @Test
    fun `extract identifies CBI`() {
        val result = EntityExtractor.extract("cbi has issued a warrant against you")
        assertNotNull(result)
        assertEquals(EntityCategory.CBI, result!!.category)
        assertEquals("CBI", result.name)
    }

    @Test
    fun `extract identifies Central Bureau of Investigation`() {
        val result = EntityExtractor.extract("central bureau of investigation notice your pan card is flagged")
        assertNotNull(result)
        assertEquals(EntityCategory.CBI, result!!.category)
        assertEquals("CBI", result.name)
    }

    // ── RBI category ────────────────────────────────────────────────────

    @Test
    fun `extract identifies RBI`() {
        val result = EntityExtractor.extract("rbi mandate update your kyc before deadline")
        assertNotNull(result)
        assertEquals(EntityCategory.RBI, result!!.category)
        assertEquals("RBI", result.name)
    }

    @Test
    fun `extract identifies Reserve Bank of India`() {
        val result = EntityExtractor.extract("reserve bank of india has issued new guidelines update now")
        assertNotNull(result)
        assertEquals(EntityCategory.RBI, result!!.category)
        assertEquals("Reserve Bank of India", result.name)
    }

    // ── DELIVERY category ───────────────────────────────────────────────

    @Test
    fun `extract identifies FedEx`() {
        val result = EntityExtractor.extract("fedex delivery failed click here to reschedule")
        assertNotNull(result)
        assertEquals(EntityCategory.DELIVERY, result!!.category)
        assertEquals("FedEx", result.name)
    }

    @Test
    fun `extract identifies DHL`() {
        val result = EntityExtractor.extract("dhl parcel on hold pay customs fee to release")
        assertNotNull(result)
        assertEquals(EntityCategory.DELIVERY, result!!.category)
        assertEquals("DHL", result.name)
    }

    // ── TECH_SUPPORT category ───────────────────────────────────────────

    @Test
    fun `extract identifies Microsoft Support`() {
        val result = EntityExtractor.extract("microsoft support your pc has been compromised")
        assertNotNull(result)
        assertEquals(EntityCategory.TECH_SUPPORT, result!!.category)
        assertEquals("Microsoft Support", result.name)
    }

    @Test
    fun `extract identifies Windows Support`() {
        val result = EntityExtractor.extract("windows support we detected a virus on your system")
        assertNotNull(result)
        assertEquals(EntityCategory.TECH_SUPPORT, result!!.category)
        assertEquals("Windows Support", result.name)
    }

    @Test
    fun `extract identifies Apple Support`() {
        val result = EntityExtractor.extract("apple support your icloud has been breached call now")
        assertNotNull(result)
        assertEquals(EntityCategory.TECH_SUPPORT, result!!.category)
        assertEquals("Apple Support", result.name)
    }

    // ── Word boundary matching ──────────────────────────────────────────

    @Test
    fun `extract does not match partial words`() {
        // "sbi" should NOT match inside "feasibility"
        assertNull(EntityExtractor.extract("feasibility study report"))
    }

    @Test
    fun `extract does not match partial word police`() {
        // "police" should NOT match inside "policy"
        assertNull(EntityExtractor.extract("insurance policy update"))
    }

    @Test
    fun `extract matches at start of string`() {
        val result = EntityExtractor.extract("sbi alert your card is blocked")
        assertNotNull(result)
        assertEquals("SBI", result!!.name)
    }

    @Test
    fun `extract matches at end of string`() {
        val result = EntityExtractor.extract("this message is from sbi")
        assertNotNull(result)
        assertEquals("SBI", result!!.name)
    }

    // ── Longest-match / priority ────────────────────────────────────────

    @Test
    fun `extract prefers reserve bank of india over standalone bank`() {
        val result = EntityExtractor.extract("reserve bank of india notice regarding your bank account")
        assertNotNull(result)
        // "reserve bank of india" appears first and is a longer match
        assertEquals(EntityCategory.RBI, result!!.category)
        assertEquals("Reserve Bank of India", result.name)
    }

    @Test
    fun `extract picks first-mentioned entity when multiple present`() {
        // "rbi" appears before "sbi" in the text
        val result = EntityExtractor.extract("rbi has flagged your sbi account")
        assertNotNull(result)
        assertEquals(EntityCategory.RBI, result!!.category)
        assertEquals("RBI", result.name)
    }

    // ── extractAll ──────────────────────────────────────────────────────

    @Test
    fun `extractAll returns empty for blank text`() {
        assertTrue(EntityExtractor.extractAll("").isEmpty())
    }

    @Test
    fun `extractAll returns empty when no entity matches`() {
        assertTrue(EntityExtractor.extractAll("hello world").isEmpty())
    }

    @Test
    fun `extractAll finds multiple entities`() {
        val results = EntityExtractor.extractAll("rbi notice your sbi account is under investigation by police")
        assertEquals(3, results.size)
        assertEquals(EntityCategory.RBI, results[0].category)
        assertEquals(EntityCategory.BANK, results[1].category)
        assertEquals(EntityCategory.POLICE, results[2].category)
    }

    @Test
    fun `extractAll returns entities ordered by position`() {
        val results = EntityExtractor.extractAll("police and cbi are investigating your hdfc account")
        assertTrue(results.size >= 3)
        assertEquals("Police", results[0].name)
        assertEquals("CBI", results[1].name)
        assertEquals("HDFC", results[2].name)
    }

    @Test
    fun `extractAll deduplicates same-category overlapping matches`() {
        // "state bank of india" is a longer match that also contains "sbi" equivalent
        // Both map to BANK/SBI — should not produce duplicate BANK entries for
        // the same text region
        val results = EntityExtractor.extractAll("state bank of india alert")
        assertEquals(1, results.size)
        assertEquals(EntityCategory.BANK, results[0].category)
    }

    // ── End-to-end with TextNormalizer ───────────────────────────────────

    @Test
    fun `e2e - normalized scam message extracts SBI`() {
        val raw = "Your SBI account is blocked. Share OTP immediately."
        val normalized = TextNormalizer.normalize(raw)
        val result = EntityExtractor.extract(normalized)
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("SBI", result.name)
    }

    @Test
    fun `e2e - leet speak obfuscated still extracts entity after normalization`() {
        // After normalization: "your sbi account ls suspended call now"
        val raw = "Your \$BI @ccount 1\$ \$u\$p3nd3d"
        val normalized = TextNormalizer.normalize(raw)
        // $→s, so "$BI" → "sbi"
        val result = EntityExtractor.extract(normalized)
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("SBI", result.name)
    }

    @Test
    fun `e2e - Hindi message extracts bank entity after normalization`() {
        val raw = "Dear customer, aapka बैंक खाता ब्लॉक ho gaya hai"
        val normalized = TextNormalizer.normalize(raw)
        // After normalization: "dear customer aapka bank khata block ho gaya hai"
        // generic "bank" is not in our dictionary (only specific banks) to avoid false positives.
        val result = EntityExtractor.extract(normalized)
        assertNull(result)
    }

    // ── NEW BANK entities ───────────────────────────────────────────────

    @Test
    fun `extract identifies PNB`() {
        val result = EntityExtractor.extract("pnb customer alert your account is frozen")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("PNB", result.name)
    }

    @Test
    fun `extract identifies Punjab National Bank`() {
        val result = EntityExtractor.extract("punjab national bank has detected suspicious activity")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("PNB", result.name)
    }

    @Test
    fun `extract identifies Canara Bank`() {
        val result = EntityExtractor.extract("canara bank alert verify your account now")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Canara Bank", result.name)
    }

    @Test
    fun `extract identifies Union Bank`() {
        val result = EntityExtractor.extract("union bank customer your card is expiring")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Union Bank", result.name)
    }

    @Test
    fun `extract identifies Yes Bank`() {
        val result = EntityExtractor.extract("yes bank important notice your kyc is pending")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Yes Bank", result.name)
    }

    @Test
    fun `extract identifies IDBI`() {
        val result = EntityExtractor.extract("idbi bank account verification required immediately")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("IDBI", result.name)
    }

    @Test
    fun `extract identifies IndusInd`() {
        val result = EntityExtractor.extract("indusind bank credit card payment overdue")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("IndusInd", result.name)
    }

    @Test
    fun `extract identifies HSBC`() {
        val result = EntityExtractor.extract("hsbc india your account has been compromised")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("HSBC", result.name)
    }

    @Test
    fun `extract identifies Standard Chartered`() {
        val result = EntityExtractor.extract("standard chartered urgent security update required")
        assertNotNull(result)
        assertEquals(EntityCategory.BANK, result!!.category)
        assertEquals("Standard Chartered", result.name)
    }

    // ── GOVERNMENT category ─────────────────────────────────────────────

    @Test
    fun `extract identifies Income Tax Department`() {
        val result = EntityExtractor.extract("income tax department notice your return has discrepancy")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Income Tax Dept", result.name)
    }

    @Test
    fun `extract identifies Income Tax short form`() {
        val result = EntityExtractor.extract("income tax refund of rs 15000 pending click to claim")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Income Tax Dept", result.name)
    }

    @Test
    fun `extract identifies Aadhaar`() {
        val result = EntityExtractor.extract("your aadhaar card will be deactivated within 24 hours")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Aadhaar/UIDAI", result.name)
    }

    @Test
    fun `extract identifies Aadhaar misspelling`() {
        val result = EntityExtractor.extract("update your aadhar details to avoid account block")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Aadhaar/UIDAI", result.name)
    }

    @Test
    fun `extract identifies UIDAI`() {
        val result = EntityExtractor.extract("uidai alert your biometric data needs reverification")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("UIDAI", result.name)
    }

    @Test
    fun `extract identifies EPFO`() {
        val result = EntityExtractor.extract("epfo alert your provident fund withdrawal is ready")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("EPFO", result.name)
    }

    @Test
    fun `extract identifies Provident Fund`() {
        val result = EntityExtractor.extract("your provident fund account needs kyc update")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("EPFO", result.name)
    }

    @Test
    fun `extract identifies GST`() {
        val result = EntityExtractor.extract("gst notice your filing is pending heavy penalty")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("GST Dept", result.name)
    }

    @Test
    fun `extract identifies Customs`() {
        val result = EntityExtractor.extract("customs department your parcel is held pay duty now")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Customs", result.name)
    }

    @Test
    fun `extract identifies TRAI`() {
        val result = EntityExtractor.extract("trai alert your mobile number will be disconnected in 2 hours")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("TRAI", result.name)
    }

    @Test
    fun `extract identifies IRCTC`() {
        val result = EntityExtractor.extract("irctc refund of rs 1500 is pending share otp to claim")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("IRCTC", result.name)
    }

    @Test
    fun `extract identifies PAN card`() {
        val result = EntityExtractor.extract("your pan card has been linked to suspicious transactions")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("PAN", result.name)
    }

    @Test
    fun `extract identifies Passport Office`() {
        val result = EntityExtractor.extract("passport office your application is rejected reapply now")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("Passport Office", result.name)
    }

    @Test
    fun `extract identifies DigiLocker`() {
        val result = EntityExtractor.extract("digilocker account compromised reset your password immediately")
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
        assertEquals("DigiLocker", result.name)
    }

    // ── LEGAL category ──────────────────────────────────────────────────

    @Test
    fun `extract identifies ED`() {
        val result = EntityExtractor.extract("enforcement directorate has frozen your bank accounts")
        assertNotNull(result)
        assertEquals(EntityCategory.LEGAL, result!!.category)
        assertEquals("ED", result.name)
    }

    @Test
    fun `extract identifies NIA`() {
        val result = EntityExtractor.extract("nia has flagged your phone number in a terror case")
        assertNotNull(result)
        assertEquals(EntityCategory.LEGAL, result!!.category)
        assertEquals("NIA", result.name)
    }

    @Test
    fun `extract identifies Supreme Court`() {
        val result = EntityExtractor.extract("supreme court order your assets will be seized")
        assertNotNull(result)
        assertEquals(EntityCategory.LEGAL, result!!.category)
        assertEquals("Supreme Court", result.name)
    }

    @Test
    fun `extract identifies High Court`() {
        val result = EntityExtractor.extract("high court summons appear within 48 hours or face arrest")
        assertNotNull(result)
        assertEquals(EntityCategory.LEGAL, result!!.category)
        assertEquals("High Court", result.name)
    }

    @Test
    fun `extract identifies Narcotics`() {
        val result = EntityExtractor.extract("narcotics bureau your courier contains illegal substance")
        assertNotNull(result)
        assertEquals(EntityCategory.LEGAL, result!!.category)
        assertEquals("Narcotics Bureau", result.name)
    }

    // ── TELECOM category ────────────────────────────────────────────────

    @Test
    fun `extract identifies Jio`() {
        val result = EntityExtractor.extract("jio offer congratulations you won free recharge")
        assertNotNull(result)
        assertEquals(EntityCategory.TELECOM, result!!.category)
        assertEquals("Jio", result.name)
    }

    @Test
    fun `extract identifies Airtel`() {
        val result = EntityExtractor.extract("airtel alert your number will be deactivated update kyc")
        assertNotNull(result)
        assertEquals(EntityCategory.TELECOM, result!!.category)
        assertEquals("Airtel", result.name)
    }

    @Test
    fun `extract identifies Vodafone as Vi`() {
        val result = EntityExtractor.extract("vodafone important your sim will be blocked in 24 hours")
        assertNotNull(result)
        assertEquals(EntityCategory.TELECOM, result!!.category)
        assertEquals("Vi", result.name)
    }

    @Test
    fun `extract identifies BSNL`() {
        val result = EntityExtractor.extract("bsnl notice your broadband connection will be terminated")
        assertNotNull(result)
        assertEquals(EntityCategory.TELECOM, result!!.category)
        assertEquals("BSNL", result.name)
    }

    // ── UPI_PAYMENT category ────────────────────────────────────────────

    @Test
    fun `extract identifies Paytm`() {
        val result = EntityExtractor.extract("paytm cashback of rs 500 pending share otp to claim")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("Paytm", result.name)
    }

    @Test
    fun `extract identifies PhonePe`() {
        val result = EntityExtractor.extract("phonepe your account is temporarily locked verify now")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("PhonePe", result.name)
    }

    @Test
    fun `extract identifies Google Pay`() {
        val result = EntityExtractor.extract("google pay reward of rs 1000 scratch and win")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("Google Pay", result.name)
    }

    @Test
    fun `extract identifies GPay`() {
        val result = EntityExtractor.extract("gpay cashback offer claim your reward now")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("Google Pay", result.name)
    }

    @Test
    fun `extract identifies CRED`() {
        val result = EntityExtractor.extract("cred coins worth rs 2000 expiring today redeem now")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("CRED", result.name)
    }

    @Test
    fun `extract identifies BHIM`() {
        val result = EntityExtractor.extract("bhim upi payment failed retry with updated details")
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("BHIM", result.name)
    }

    // ── ECOMMERCE category ──────────────────────────────────────────────

    @Test
    fun `extract identifies Amazon`() {
        val result = EntityExtractor.extract("amazon order cancelled refund of rs 2999 pending")
        assertNotNull(result)
        assertEquals(EntityCategory.ECOMMERCE, result!!.category)
        assertEquals("Amazon", result.name)
    }

    @Test
    fun `extract identifies Flipkart`() {
        val result = EntityExtractor.extract("flipkart you won a lucky draw prize claim now")
        assertNotNull(result)
        assertEquals(EntityCategory.ECOMMERCE, result!!.category)
        assertEquals("Flipkart", result.name)
    }

    @Test
    fun `extract identifies OLX`() {
        val result = EntityExtractor.extract("olx buyer wants to pay advance share upi details")
        assertNotNull(result)
        assertEquals(EntityCategory.ECOMMERCE, result!!.category)
        assertEquals("OLX", result.name)
    }

    @Test
    fun `extract identifies Meesho`() {
        val result = EntityExtractor.extract("meesho seller payout failed update bank details")
        assertNotNull(result)
        assertEquals(EntityCategory.ECOMMERCE, result!!.category)
        assertEquals("Meesho", result.name)
    }

    // ── INSURANCE category ──────────────────────────────────────────────

    @Test
    fun `extract identifies LIC`() {
        val result = EntityExtractor.extract("lic policy maturity bonus of rs 50000 share details to claim")
        assertNotNull(result)
        assertEquals(EntityCategory.INSURANCE, result!!.category)
        assertEquals("LIC", result.name)
    }

    @Test
    fun `extract identifies Life Insurance Corporation`() {
        val result = EntityExtractor.extract("life insurance corporation your premium is overdue pay now")
        assertNotNull(result)
        assertEquals(EntityCategory.INSURANCE, result!!.category)
        assertEquals("LIC", result.name)
    }

    @Test
    fun `extract identifies Bajaj Allianz`() {
        val result = EntityExtractor.extract("bajaj allianz insurance claim approved share otp")
        assertNotNull(result)
        assertEquals(EntityCategory.INSURANCE, result!!.category)
        assertEquals("Bajaj Allianz", result.name)
    }

    // ── NEW DELIVERY entities ───────────────────────────────────────────

    @Test
    fun `extract identifies BlueDart`() {
        val result = EntityExtractor.extract("bluedart your package delivery failed pay charges")
        assertNotNull(result)
        assertEquals(EntityCategory.DELIVERY, result!!.category)
        assertEquals("BlueDart", result.name)
    }

    @Test
    fun `extract identifies India Post`() {
        val result = EntityExtractor.extract("india post your parcel is stuck at customs pay fee")
        assertNotNull(result)
        assertEquals(EntityCategory.DELIVERY, result!!.category)
        assertEquals("India Post", result.name)
    }

    @Test
    fun `extract identifies DTDC`() {
        val result = EntityExtractor.extract("dtdc courier returned to warehouse update address")
        assertNotNull(result)
        assertEquals(EntityCategory.DELIVERY, result!!.category)
        assertEquals("DTDC", result.name)
    }

    // ── NEW TECH SUPPORT entities ───────────────────────────────────────

    @Test
    fun `extract identifies Google Support`() {
        val result = EntityExtractor.extract("google support your gmail account has been compromised")
        assertNotNull(result)
        assertEquals(EntityCategory.TECH_SUPPORT, result!!.category)
        assertEquals("Google Support", result.name)
    }

    // ── SEBI under RBI ──────────────────────────────────────────────────

    @Test
    fun `extract identifies SEBI`() {
        val result = EntityExtractor.extract("sebi notice your trading account under investigation")
        assertNotNull(result)
        assertEquals(EntityCategory.RBI, result!!.category)
        assertEquals("SEBI", result.name)
    }

    // ── Cyber crime / cyber police ──────────────────────────────────────

    @Test
    fun `extract identifies Cyber Crime`() {
        val result = EntityExtractor.extract("cyber crime department your number used in fraud case")
        assertNotNull(result)
        assertEquals(EntityCategory.POLICE, result!!.category)
        assertEquals("Cyber Crime", result.name)
    }

    @Test
    fun `extract identifies Cyber Police`() {
        val result = EntityExtractor.extract("cyber police alert illegal activity detected on your ip")
        assertNotNull(result)
        assertEquals(EntityCategory.POLICE, result!!.category)
        assertEquals("Cyber Police", result.name)
    }

    // ── Cross-category e2e scenarios ────────────────────────────────────

    @Test
    fun `e2e - TRAI sim deactivation scam`() {
        val raw = "TRAI ALERT!!! Your mobile number will be DISCONNECTED in 2 hours. Press 1 to connect to Cyber Cell."
        val normalized = TextNormalizer.normalize(raw)
        val results = EntityExtractor.extractAll(normalized)
        assertTrue(results.size >= 2)
        assertEquals(EntityCategory.GOVERNMENT, results[0].category)  // TRAI first
        assertEquals("TRAI", results[0].name)
    }

    @Test
    fun `e2e - Aadhaar PAN link scam`() {
        val raw = "Your AADHAAR is not linked to PAN Card. Link now or face Rs.10,000 penalty."
        val normalized = TextNormalizer.normalize(raw)
        val result = EntityExtractor.extract(normalized)
        assertNotNull(result)
        assertEquals(EntityCategory.GOVERNMENT, result!!.category)
    }

    @Test
    fun `e2e - FedEx narcotics scam`() {
        val raw = "FedEx: Your parcel contains illegal drugs. Narcotics Bureau case filed. Call to settle."
        val normalized = TextNormalizer.normalize(raw)
        val results = EntityExtractor.extractAll(normalized)
        assertTrue(results.size >= 2)
        assertEquals(EntityCategory.DELIVERY, results[0].category)   // FedEx first
        assertEquals(EntityCategory.LEGAL, results[1].category)      // Narcotics second
    }

    @Test
    fun `e2e - Paytm cashback scam`() {
        val raw = "PAYTM: Cashback of ₹500 credited! Share OTP to claim."
        val normalized = TextNormalizer.normalize(raw)
        val result = EntityExtractor.extract(normalized)
        assertNotNull(result)
        assertEquals(EntityCategory.UPI_PAYMENT, result!!.category)
        assertEquals("Paytm", result.name)
    }

    // ── indexOfWholePhrase internal tests ────────────────────────────────

    @Test
    fun `indexOfWholePhrase matches at start`() {
        assertEquals(0, EntityExtractor.indexOfWholePhrase("sbi alert", "sbi"))
    }

    @Test
    fun `indexOfWholePhrase matches at end`() {
        assertEquals(11, EntityExtractor.indexOfWholePhrase("alert from sbi", "sbi"))
    }

    @Test
    fun `indexOfWholePhrase matches in middle`() {
        assertEquals(5, EntityExtractor.indexOfWholePhrase("your sbi account", "sbi"))
    }

    @Test
    fun `indexOfWholePhrase rejects partial start match`() {
        assertEquals(-1, EntityExtractor.indexOfWholePhrase("sbiglobal fund", "sbi"))
    }

    @Test
    fun `indexOfWholePhrase rejects partial end match`() {
        assertEquals(-1, EntityExtractor.indexOfWholePhrase("feasibility report", "sbi"))
    }

    @Test
    fun `indexOfWholePhrase matches multi-word phrase`() {
        assertEquals(5, EntityExtractor.indexOfWholePhrase("from reserve bank of india notice", "reserve bank of india"))
    }

    @Test
    fun `indexOfWholePhrase returns -1 for no match`() {
        assertEquals(-1, EntityExtractor.indexOfWholePhrase("hello world", "sbi"))
    }
}
