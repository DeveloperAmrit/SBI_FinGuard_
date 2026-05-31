package com.example.finguard.engine.policy

/**
 * Stage 2 — Entity Extraction (Deterministic Policy Violation Engine)
 *
 * Scans **normalized** text to identify the authority or organization the
 * message claims to represent.  Scam messages almost always impersonate a
 * trusted entity (bank, police, government body, delivery service, or tech
 * support) to lend credibility.
 *
 * Design decisions:
 *  - Input MUST be the output of [TextNormalizer.normalize] (lowercase,
 *    no punctuation, homoglyphs resolved, etc.).
 *  - Multi-word phrases are matched first (longest-match-first) so that
 *    "reserve bank of india" is matched as RBI rather than "bank" → BANK.
 *  - When multiple entities match, the **first** match by position in the
 *    text wins — scammers typically state the impersonated entity early.
 *  - Returns [ClaimedIdentity] with category + display name, or `null`
 *    if no known entity is detected.
 */
object EntityExtractor {

    /**
     * Internal representation of a keyword entry.
     *
     * @param keyword    the normalized keyword/phrase to search for
     * @param category   the [EntityCategory] it belongs to
     * @param displayName  a human-friendly name used in the output
     *                     (e.g. "SBI", "Reserve Bank of India")
     */
    private data class EntityKeyword(
        val keyword: String,
        val category: EntityCategory,
        val displayName: String
    )

    // ── Entity dictionary ───────────────────────────────────────────────
    // Sorted longest-first at init so multi-word phrases are checked before
    // their single-word sub-components (e.g. "reserve bank of india" before "bank").
    private val entityKeywords: List<EntityKeyword> = buildList {

        // ── BANK ────────────────────────────────────────────────────────
        // Major Indian banks + common international banks used in scams
        add(EntityKeyword("state bank of india",     EntityCategory.BANK, "SBI"))
        add(EntityKeyword("sbi",                     EntityCategory.BANK, "SBI"))
        add(EntityKeyword("hdfc",                    EntityCategory.BANK, "HDFC"))
        add(EntityKeyword("icici",                   EntityCategory.BANK, "ICICI"))
        add(EntityKeyword("axis bank",               EntityCategory.BANK, "Axis Bank"))
        add(EntityKeyword("kotak mahindra",          EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("kotak",                   EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("bank of baroda",          EntityCategory.BANK, "Bank of Baroda"))
        add(EntityKeyword("punjab national bank",    EntityCategory.BANK, "PNB"))
        add(EntityKeyword("pnb",                     EntityCategory.BANK, "PNB"))
        add(EntityKeyword("canara bank",             EntityCategory.BANK, "Canara Bank"))
        add(EntityKeyword("union bank of india",     EntityCategory.BANK, "Union Bank"))
        add(EntityKeyword("union bank",              EntityCategory.BANK, "Union Bank"))
        add(EntityKeyword("bank of india",           EntityCategory.BANK, "Bank of India"))
        add(EntityKeyword("indian bank",             EntityCategory.BANK, "Indian Bank"))
        add(EntityKeyword("central bank of india",   EntityCategory.BANK, "Central Bank of India"))
        add(EntityKeyword("idbi",                    EntityCategory.BANK, "IDBI"))
        add(EntityKeyword("yes bank",                EntityCategory.BANK, "Yes Bank"))
        add(EntityKeyword("indusind",                EntityCategory.BANK, "IndusInd"))
        add(EntityKeyword("bandhan bank",            EntityCategory.BANK, "Bandhan Bank"))
        add(EntityKeyword("federal bank",            EntityCategory.BANK, "Federal Bank"))
        add(EntityKeyword("idfc first",              EntityCategory.BANK, "IDFC First"))
        add(EntityKeyword("rbl bank",                EntityCategory.BANK, "RBL Bank"))
        add(EntityKeyword("punjab and sind bank",    EntityCategory.BANK, "Punjab & Sind Bank"))
        add(EntityKeyword("indian overseas bank",    EntityCategory.BANK, "IOB"))
        add(EntityKeyword("iob",                     EntityCategory.BANK, "IOB"))
        add(EntityKeyword("uco bank",                EntityCategory.BANK, "UCO Bank"))
        add(EntityKeyword("citibank",                EntityCategory.BANK, "Citibank"))
        add(EntityKeyword("standard chartered",      EntityCategory.BANK, "Standard Chartered"))
        add(EntityKeyword("hsbc",                    EntityCategory.BANK, "HSBC"))

        // ── POLICE ──────────────────────────────────────────────────────
        add(EntityKeyword("cyber crime",             EntityCategory.POLICE, "Cyber Crime"))
        add(EntityKeyword("cyber cell",              EntityCategory.POLICE, "Cyber Cell"))
        add(EntityKeyword("cyber police",            EntityCategory.POLICE, "Cyber Police"))
        add(EntityKeyword("crime branch",            EntityCategory.POLICE, "Crime Branch"))
        add(EntityKeyword("police station",          EntityCategory.POLICE, "Police"))
        add(EntityKeyword("police",                  EntityCategory.POLICE, "Police"))

        // ── CBI ─────────────────────────────────────────────────────────
        add(EntityKeyword("central bureau of investigation", EntityCategory.CBI, "CBI"))
        add(EntityKeyword("cbi",                     EntityCategory.CBI, "CBI"))

        // ── RBI ─────────────────────────────────────────────────────────
        add(EntityKeyword("reserve bank of india",   EntityCategory.RBI, "Reserve Bank of India"))
        add(EntityKeyword("rbi",                     EntityCategory.RBI, "RBI"))
        add(EntityKeyword("sebi",                    EntityCategory.RBI, "SEBI"))
        // SEBI categorized under RBI as a financial regulator

        // ── GOVERNMENT ──────────────────────────────────────────────────
        // Tax, identity, pension, regulatory bodies
        add(EntityKeyword("income tax department",   EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("income tax",              EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("it department",           EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("uidai",                   EntityCategory.GOVERNMENT, "UIDAI"))
        add(EntityKeyword("aadhaar",                 EntityCategory.GOVERNMENT, "Aadhaar/UIDAI"))
        add(EntityKeyword("aadhar",                  EntityCategory.GOVERNMENT, "Aadhaar/UIDAI"))  // common misspelling
        add(EntityKeyword("epfo",                    EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("provident fund",          EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("employees provident",     EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("gst department",          EntityCategory.GOVERNMENT, "GST Dept"))
        add(EntityKeyword("gst",                     EntityCategory.GOVERNMENT, "GST Dept"))
        add(EntityKeyword("customs department",      EntityCategory.GOVERNMENT, "Customs"))
        add(EntityKeyword("customs",                 EntityCategory.GOVERNMENT, "Customs"))
        add(EntityKeyword("trai",                    EntityCategory.GOVERNMENT, "TRAI"))
        add(EntityKeyword("telecom regulatory",      EntityCategory.GOVERNMENT, "TRAI"))
        add(EntityKeyword("irctc",                   EntityCategory.GOVERNMENT, "IRCTC"))
        add(EntityKeyword("passport office",         EntityCategory.GOVERNMENT, "Passport Office"))
        add(EntityKeyword("passport seva",           EntityCategory.GOVERNMENT, "Passport Office"))
        add(EntityKeyword("pan card",                EntityCategory.GOVERNMENT, "PAN"))
        add(EntityKeyword("digilocker",              EntityCategory.GOVERNMENT, "DigiLocker"))

        // ── LEGAL ───────────────────────────────────────────────────────
        // Legal/investigative bodies scammers use for fear tactics
        add(EntityKeyword("enforcement directorate", EntityCategory.LEGAL, "ED"))
        add(EntityKeyword("national investigation agency", EntityCategory.LEGAL, "NIA"))
        add(EntityKeyword("nia",                     EntityCategory.LEGAL, "NIA"))
        add(EntityKeyword("supreme court",           EntityCategory.LEGAL, "Supreme Court"))
        add(EntityKeyword("high court",              EntityCategory.LEGAL, "High Court"))
        add(EntityKeyword("consumer court",          EntityCategory.LEGAL, "Consumer Court"))
        add(EntityKeyword("ncdrc",                   EntityCategory.LEGAL, "NCDRC"))
        add(EntityKeyword("lokpal",                  EntityCategory.LEGAL, "Lokpal"))
        add(EntityKeyword("narcotics bureau",        EntityCategory.LEGAL, "Narcotics Bureau"))
        add(EntityKeyword("narcotics",               EntityCategory.LEGAL, "Narcotics Bureau"))

        // ── DELIVERY / COURIER ──────────────────────────────────────────
        add(EntityKeyword("fedex",                   EntityCategory.DELIVERY, "FedEx"))
        add(EntityKeyword("dhl",                     EntityCategory.DELIVERY, "DHL"))
        add(EntityKeyword("bluedart",                EntityCategory.DELIVERY, "BlueDart"))
        add(EntityKeyword("blue dart",               EntityCategory.DELIVERY, "BlueDart"))
        add(EntityKeyword("dtdc",                    EntityCategory.DELIVERY, "DTDC"))
        add(EntityKeyword("india post",              EntityCategory.DELIVERY, "India Post"))
        add(EntityKeyword("delhivery",               EntityCategory.DELIVERY, "Delhivery"))
        add(EntityKeyword("ecom express",            EntityCategory.DELIVERY, "Ecom Express"))

        // ── TELECOM ─────────────────────────────────────────────────────
        add(EntityKeyword("reliance jio",            EntityCategory.TELECOM, "Jio"))
        add(EntityKeyword("jio",                     EntityCategory.TELECOM, "Jio"))
        add(EntityKeyword("airtel",                  EntityCategory.TELECOM, "Airtel"))
        add(EntityKeyword("bharti airtel",           EntityCategory.TELECOM, "Airtel"))
        add(EntityKeyword("vodafone",                EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("vi",                      EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("bsnl",                    EntityCategory.TELECOM, "BSNL"))

        // ── UPI / PAYMENT ───────────────────────────────────────────────
        add(EntityKeyword("paytm",                   EntityCategory.UPI_PAYMENT, "Paytm"))
        add(EntityKeyword("phonepe",                 EntityCategory.UPI_PAYMENT, "PhonePe"))
        add(EntityKeyword("phone pe",                EntityCategory.UPI_PAYMENT, "PhonePe"))
        add(EntityKeyword("google pay",              EntityCategory.UPI_PAYMENT, "Google Pay"))
        add(EntityKeyword("gpay",                    EntityCategory.UPI_PAYMENT, "Google Pay"))
        add(EntityKeyword("cred",                    EntityCategory.UPI_PAYMENT, "CRED"))
        add(EntityKeyword("razorpay",                EntityCategory.UPI_PAYMENT, "Razorpay"))
        add(EntityKeyword("bhim",                    EntityCategory.UPI_PAYMENT, "BHIM"))
        add(EntityKeyword("mobikwik",                EntityCategory.UPI_PAYMENT, "MobiKwik"))

        // ── ECOMMERCE ───────────────────────────────────────────────────
        add(EntityKeyword("amazon",                  EntityCategory.ECOMMERCE, "Amazon"))
        add(EntityKeyword("flipkart",                EntityCategory.ECOMMERCE, "Flipkart"))
        add(EntityKeyword("myntra",                  EntityCategory.ECOMMERCE, "Myntra"))
        add(EntityKeyword("meesho",                  EntityCategory.ECOMMERCE, "Meesho"))
        add(EntityKeyword("snapdeal",                EntityCategory.ECOMMERCE, "Snapdeal"))
        add(EntityKeyword("olx",                     EntityCategory.ECOMMERCE, "OLX"))

        // ── INSURANCE ───────────────────────────────────────────────────
        add(EntityKeyword("life insurance corporation", EntityCategory.INSURANCE, "LIC"))
        add(EntityKeyword("lic",                     EntityCategory.INSURANCE, "LIC"))
        add(EntityKeyword("star health",             EntityCategory.INSURANCE, "Star Health"))
        add(EntityKeyword("max life",                EntityCategory.INSURANCE, "Max Life"))
        add(EntityKeyword("bajaj allianz",           EntityCategory.INSURANCE, "Bajaj Allianz"))

        // ── TECH SUPPORT ────────────────────────────────────────────────
        add(EntityKeyword("microsoft support",       EntityCategory.TECH_SUPPORT, "Microsoft Support"))
        add(EntityKeyword("windows support",         EntityCategory.TECH_SUPPORT, "Windows Support"))
        add(EntityKeyword("apple support",           EntityCategory.TECH_SUPPORT, "Apple Support"))
        add(EntityKeyword("google support",          EntityCategory.TECH_SUPPORT, "Google Support"))
        add(EntityKeyword("samsung support",         EntityCategory.TECH_SUPPORT, "Samsung Support"))
        add(EntityKeyword("antivirus support",       EntityCategory.TECH_SUPPORT, "Antivirus Support"))

    }.sortedByDescending { it.keyword.length }  // longest-first for greedy matching

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Extract the claimed identity from normalized text.
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return [ClaimedIdentity] if a known entity is found, `null` otherwise
     */
    fun extract(normalizedText: String): ClaimedIdentity? {
        if (normalizedText.isBlank()) return null

        // Track the earliest match position so the first-mentioned entity wins
        var bestMatch: EntityKeyword? = null
        var bestPosition = Int.MAX_VALUE

        for (entry in entityKeywords) {
            val pos = indexOfWholePhrase(normalizedText, entry.keyword)
            if (pos != -1 && pos < bestPosition) {
                bestPosition = pos
                bestMatch = entry
            }
        }

        return bestMatch?.let {
            ClaimedIdentity(
                category = it.category,
                name = it.displayName
            )
        }
    }

    /**
     * Extract **all** claimed identities from normalized text.
     *
     * Useful for messages that impersonate multiple entities, e.g.
     * "This is RBI. Your SBI account is blocked."
     *
     * @param normalizedText output of [TextNormalizer.normalize]
     * @return list of [ClaimedIdentity], ordered by position in text;
     *         empty list if none found
     */
    fun extractAll(normalizedText: String): List<ClaimedIdentity> {
        if (normalizedText.isBlank()) return emptyList()

        val matches = mutableListOf<Pair<Int, EntityKeyword>>()

        for (entry in entityKeywords) {
            val pos = indexOfWholePhrase(normalizedText, entry.keyword)
            if (pos != -1) {
                // Avoid duplicates: skip if a longer keyword in the same category
                // already covers this position range
                val dominated = matches.any { (existingPos, existingEntry) ->
                    existingEntry.category == entry.category &&
                    existingPos <= pos &&
                    existingPos + existingEntry.keyword.length >= pos + entry.keyword.length
                }
                if (!dominated) {
                    matches.add(pos to entry)
                }
            }
        }

        return matches
            .sortedBy { it.first }
            .map { (_, entry) ->
                ClaimedIdentity(
                    category = entry.category,
                    name = entry.displayName
                )
            }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Word-boundary-aware search.  Ensures "sbi" matches in
     * "your sbi account" but NOT in "feasibility".
     *
     * Since the input is already normalized (lowercase, no punctuation),
     * word boundaries are simply spaces or string start/end.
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

            // Move past this occurrence to search further
            startIndex = pos + 1
        }
        return -1
    }
}
