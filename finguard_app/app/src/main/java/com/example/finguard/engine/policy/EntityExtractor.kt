package com.example.finguard.engine.policy

/**
 * Stage 2 — Entity Extraction (Deterministic Policy Violation Engine)
 *
 * Scans **normalized** text to identify the authority or organization the
 * message claims to represent.  Scam messages almost always impersonate a
 * trusted entity (bank, police, government body, delivery service, tech
 * support, investment platform, etc.) to lend credibility.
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
 *
 * Entity categories (17 total):
 *  Classic    : BANK, POLICE, CBI, RBI, GOVERNMENT, LEGAL, DELIVERY,
 *               TELECOM, UPI_PAYMENT, ECOMMERCE, INSURANCE, TECH_SUPPORT
 *  Extended   : MUTUAL_FUND, NBFC, CRYPTO_EXCHANGE, JOB_PORTAL, LOTTERY_ORG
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
        // Major Indian public/private/cooperative/foreign banks.
        add(EntityKeyword("state bank of india",        EntityCategory.BANK, "SBI"))
        add(EntityKeyword("sbi bank",                   EntityCategory.BANK, "SBI"))
        add(EntityKeyword("sbi",                        EntityCategory.BANK, "SBI"))
        add(EntityKeyword("hdfc bank",                  EntityCategory.BANK, "HDFC"))
        add(EntityKeyword("hdfc",                       EntityCategory.BANK, "HDFC"))
        add(EntityKeyword("icici bank",                 EntityCategory.BANK, "ICICI"))
        add(EntityKeyword("icici",                      EntityCategory.BANK, "ICICI"))
        add(EntityKeyword("axis bank",                  EntityCategory.BANK, "Axis Bank"))
        add(EntityKeyword("kotak mahindra bank",        EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("kotak mahindra",             EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("kotak bank",                 EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("kotak",                      EntityCategory.BANK, "Kotak"))
        add(EntityKeyword("bank of baroda",             EntityCategory.BANK, "Bank of Baroda"))
        add(EntityKeyword("punjab national bank",       EntityCategory.BANK, "PNB"))
        add(EntityKeyword("pnb bank",                   EntityCategory.BANK, "PNB"))
        add(EntityKeyword("pnb",                        EntityCategory.BANK, "PNB"))
        add(EntityKeyword("canara bank",                EntityCategory.BANK, "Canara Bank"))
        add(EntityKeyword("union bank of india",        EntityCategory.BANK, "Union Bank"))
        add(EntityKeyword("union bank",                 EntityCategory.BANK, "Union Bank"))
        add(EntityKeyword("bank of india",              EntityCategory.BANK, "Bank of India"))
        add(EntityKeyword("indian bank",                EntityCategory.BANK, "Indian Bank"))
        add(EntityKeyword("central bank of india",      EntityCategory.BANK, "Central Bank of India"))
        add(EntityKeyword("idbi bank",                  EntityCategory.BANK, "IDBI"))
        add(EntityKeyword("idbi",                       EntityCategory.BANK, "IDBI"))
        add(EntityKeyword("yes bank",                   EntityCategory.BANK, "Yes Bank"))
        add(EntityKeyword("indusind bank",              EntityCategory.BANK, "IndusInd"))
        add(EntityKeyword("indusind",                   EntityCategory.BANK, "IndusInd"))
        add(EntityKeyword("bandhan bank",               EntityCategory.BANK, "Bandhan Bank"))
        add(EntityKeyword("federal bank",               EntityCategory.BANK, "Federal Bank"))
        add(EntityKeyword("idfc first bank",            EntityCategory.BANK, "IDFC First Bank"))
        add(EntityKeyword("idfc first",                 EntityCategory.BANK, "IDFC First Bank"))
        add(EntityKeyword("idfc",                       EntityCategory.BANK, "IDFC First Bank"))
        add(EntityKeyword("rbl bank",                   EntityCategory.BANK, "RBL Bank"))
        add(EntityKeyword("punjab and sind bank",       EntityCategory.BANK, "Punjab & Sind Bank"))
        add(EntityKeyword("indian overseas bank",       EntityCategory.BANK, "IOB"))
        add(EntityKeyword("iob",                        EntityCategory.BANK, "IOB"))
        add(EntityKeyword("uco bank",                   EntityCategory.BANK, "UCO Bank"))
        add(EntityKeyword("bank of maharashtra",        EntityCategory.BANK, "Bank of Maharashtra"))
        add(EntityKeyword("karnataka bank",             EntityCategory.BANK, "Karnataka Bank"))
        add(EntityKeyword("south indian bank",          EntityCategory.BANK, "South Indian Bank"))
        add(EntityKeyword("dhanlaxmi bank",             EntityCategory.BANK, "Dhanlaxmi Bank"))
        add(EntityKeyword("nainital bank",              EntityCategory.BANK, "Nainital Bank"))
        add(EntityKeyword("tmb bank",                   EntityCategory.BANK, "TMB Bank"))
        add(EntityKeyword("tamilnad mercantile",        EntityCategory.BANK, "TMB Bank"))
        add(EntityKeyword("dcb bank",                   EntityCategory.BANK, "DCB Bank"))
        add(EntityKeyword("au small finance bank",      EntityCategory.BANK, "AU Small Finance Bank"))
        add(EntityKeyword("au bank",                    EntityCategory.BANK, "AU Small Finance Bank"))
        add(EntityKeyword("equitas small finance",      EntityCategory.BANK, "Equitas Bank"))
        add(EntityKeyword("ujjivan small finance",      EntityCategory.BANK, "Ujjivan Bank"))
        add(EntityKeyword("jana small finance",         EntityCategory.BANK, "Jana Bank"))
        add(EntityKeyword("suryoday small finance",     EntityCategory.BANK, "Suryoday Bank"))
        add(EntityKeyword("citibank",                   EntityCategory.BANK, "Citibank"))
        add(EntityKeyword("standard chartered",         EntityCategory.BANK, "Standard Chartered"))
        add(EntityKeyword("hsbc",                       EntityCategory.BANK, "HSBC"))
        add(EntityKeyword("deutsche bank",              EntityCategory.BANK, "Deutsche Bank"))
        add(EntityKeyword("barclays",                   EntityCategory.BANK, "Barclays"))
        add(EntityKeyword("dbs bank",                   EntityCategory.BANK, "DBS Bank"))
        // NOTE: Generic "bank" catch-all was removed — it caused false positives
        // (e.g. "bank" in "insurance policy update" or "bank khata" in Hindi).
        // Only specific bank names are matched.

        // ── POLICE ──────────────────────────────────────────────────────
        add(EntityKeyword("cyber crime branch",         EntityCategory.POLICE, "Cyber Crime Branch"))
        add(EntityKeyword("cyber crime police",         EntityCategory.POLICE, "Cyber Crime Police"))
        add(EntityKeyword("cyber crime cell",           EntityCategory.POLICE, "Cyber Crime Cell"))
        add(EntityKeyword("cyber crime",                EntityCategory.POLICE, "Cyber Crime"))
        add(EntityKeyword("cyber cell",                 EntityCategory.POLICE, "Cyber Cell"))
        add(EntityKeyword("cyber police",               EntityCategory.POLICE, "Cyber Police"))
        add(EntityKeyword("crime branch",               EntityCategory.POLICE, "Crime Branch"))
        add(EntityKeyword("police station",             EntityCategory.POLICE, "Police"))
        add(EntityKeyword("thana",                      EntityCategory.POLICE, "Police"))   // Hindi for police station
        add(EntityKeyword("police",                     EntityCategory.POLICE, "Police"))
        add(EntityKeyword("cop",                        EntityCategory.POLICE, "Police"))

        // ── CBI ─────────────────────────────────────────────────────────
        add(EntityKeyword("central bureau of investigation", EntityCategory.CBI, "CBI"))
        add(EntityKeyword("cbi officer",                EntityCategory.CBI, "CBI"))
        add(EntityKeyword("cbi",                        EntityCategory.CBI, "CBI"))

        // ── RBI ─────────────────────────────────────────────────────────
        // Also covers SEBI (financial regulator, commonly impersonated for investment scams)
        add(EntityKeyword("reserve bank of india",      EntityCategory.RBI, "Reserve Bank of India"))
        add(EntityKeyword("rbi officer",                EntityCategory.RBI, "RBI"))
        add(EntityKeyword("rbi",                        EntityCategory.RBI, "RBI"))
        add(EntityKeyword("securities and exchange board", EntityCategory.RBI, "SEBI"))
        add(EntityKeyword("sebi registered",            EntityCategory.RBI, "SEBI"))
        add(EntityKeyword("sebi",                       EntityCategory.RBI, "SEBI"))
        add(EntityKeyword("pfrda",                      EntityCategory.RBI, "PFRDA"))  // Pension regulator

        // ── GOVERNMENT ──────────────────────────────────────────────────
        // Income Tax, UIDAI, EPFO, Customs, TRAI, IRCTC, Passport, NPS, PM schemes
        add(EntityKeyword("income tax department",      EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("income tax officer",         EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("income tax",                 EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("it department",              EntityCategory.GOVERNMENT, "Income Tax Dept"))
        add(EntityKeyword("uidai",                      EntityCategory.GOVERNMENT, "UIDAI"))
        add(EntityKeyword("aadhaar helpline",           EntityCategory.GOVERNMENT, "Aadhaar/UIDAI"))
        add(EntityKeyword("aadhaar",                    EntityCategory.GOVERNMENT, "Aadhaar/UIDAI"))
        add(EntityKeyword("aadhar",                     EntityCategory.GOVERNMENT, "Aadhaar/UIDAI"))  // common misspelling
        add(EntityKeyword("epfo",                       EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("employees provident fund",   EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("provident fund office",      EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("provident fund",             EntityCategory.GOVERNMENT, "EPFO"))
        add(EntityKeyword("gst department",             EntityCategory.GOVERNMENT, "GST Dept"))
        add(EntityKeyword("gst",                        EntityCategory.GOVERNMENT, "GST Dept"))
        add(EntityKeyword("customs department",         EntityCategory.GOVERNMENT, "Customs"))
        add(EntityKeyword("customs officer",            EntityCategory.GOVERNMENT, "Customs"))
        add(EntityKeyword("customs",                    EntityCategory.GOVERNMENT, "Customs"))
        add(EntityKeyword("trai",                       EntityCategory.GOVERNMENT, "TRAI"))
        add(EntityKeyword("telecom regulatory",         EntityCategory.GOVERNMENT, "TRAI"))
        add(EntityKeyword("irctc",                      EntityCategory.GOVERNMENT, "IRCTC"))
        add(EntityKeyword("passport office",            EntityCategory.GOVERNMENT, "Passport Office"))
        add(EntityKeyword("passport seva",              EntityCategory.GOVERNMENT, "Passport Office"))
        add(EntityKeyword("pan card department",        EntityCategory.GOVERNMENT, "PAN"))
        add(EntityKeyword("pan card",                   EntityCategory.GOVERNMENT, "PAN"))
        add(EntityKeyword("digilocker",                 EntityCategory.GOVERNMENT, "DigiLocker"))
        add(EntityKeyword("national pension",           EntityCategory.GOVERNMENT, "NPS"))
        add(EntityKeyword("nps",                        EntityCategory.GOVERNMENT, "NPS"))
        add(EntityKeyword("pm kisan",                   EntityCategory.GOVERNMENT, "PM-KISAN"))  // PM-KISAN scam
        add(EntityKeyword("pmjdy",                      EntityCategory.GOVERNMENT, "PMJDY"))     // Jan Dhan scam
        add(EntityKeyword("pmjjby",                     EntityCategory.GOVERNMENT, "PMJJBY"))    // Insurance scheme
        add(EntityKeyword("mnrega",                     EntityCategory.GOVERNMENT, "MNREGA"))    // Job scheme scam
        add(EntityKeyword("e shram",                    EntityCategory.GOVERNMENT, "e-Shram"))   // Worker portal scam
        add(EntityKeyword("umang",                      EntityCategory.GOVERNMENT, "UMANG"))     // Govt app scam
        add(EntityKeyword("government of india",        EntityCategory.GOVERNMENT, "Govt of India"))
        add(EntityKeyword("ministry of finance",        EntityCategory.GOVERNMENT, "Ministry of Finance"))
        add(EntityKeyword("ministry",                   EntityCategory.GOVERNMENT, "Government Ministry"))
        add(EntityKeyword("collector office",           EntityCategory.GOVERNMENT, "District Collector"))
        add(EntityKeyword("district collector",         EntityCategory.GOVERNMENT, "District Collector"))

        // ── LEGAL ───────────────────────────────────────────────────────
        // ED, NIA, courts, narcotics — impersonated for arrest/fine threats
        add(EntityKeyword("enforcement directorate",    EntityCategory.LEGAL, "ED"))
        add(EntityKeyword("national investigation agency", EntityCategory.LEGAL, "NIA"))
        add(EntityKeyword("narcotics control bureau",   EntityCategory.LEGAL, "Narcotics Bureau"))
        add(EntityKeyword("narcotics bureau",           EntityCategory.LEGAL, "Narcotics Bureau"))
        add(EntityKeyword("narcotics",                  EntityCategory.LEGAL, "Narcotics Bureau"))
        add(EntityKeyword("supreme court of india",     EntityCategory.LEGAL, "Supreme Court"))
        add(EntityKeyword("supreme court",              EntityCategory.LEGAL, "Supreme Court"))
        add(EntityKeyword("high court",                 EntityCategory.LEGAL, "High Court"))
        add(EntityKeyword("district court",             EntityCategory.LEGAL, "District Court"))
        add(EntityKeyword("consumer court",             EntityCategory.LEGAL, "Consumer Court"))
        add(EntityKeyword("ncdrc",                      EntityCategory.LEGAL, "NCDRC"))
        add(EntityKeyword("lokpal",                     EntityCategory.LEGAL, "Lokpal"))
        add(EntityKeyword("anti corruption",            EntityCategory.LEGAL, "Anti-Corruption Bureau"))
        add(EntityKeyword("cid",                        EntityCategory.LEGAL, "CID"))
        add(EntityKeyword("nia",                        EntityCategory.LEGAL, "NIA"))
        add(EntityKeyword("ed",                         EntityCategory.LEGAL, "ED"))

        // ── DELIVERY / COURIER ──────────────────────────────────────────
        // Fake customs/delivery charge scams are rampant
        add(EntityKeyword("fedex courier",              EntityCategory.DELIVERY, "FedEx"))
        add(EntityKeyword("fedex",                      EntityCategory.DELIVERY, "FedEx"))
        add(EntityKeyword("dhl courier",                EntityCategory.DELIVERY, "DHL"))
        add(EntityKeyword("dhl",                        EntityCategory.DELIVERY, "DHL"))
        add(EntityKeyword("blue dart",                  EntityCategory.DELIVERY, "BlueDart"))
        add(EntityKeyword("bluedart",                   EntityCategory.DELIVERY, "BlueDart"))
        add(EntityKeyword("dtdc",                       EntityCategory.DELIVERY, "DTDC"))
        add(EntityKeyword("india post",                 EntityCategory.DELIVERY, "India Post"))
        add(EntityKeyword("indian post",                EntityCategory.DELIVERY, "India Post"))
        add(EntityKeyword("speed post",                 EntityCategory.DELIVERY, "India Post"))
        add(EntityKeyword("delhivery",                  EntityCategory.DELIVERY, "Delhivery"))
        add(EntityKeyword("ecom express",               EntityCategory.DELIVERY, "Ecom Express"))
        add(EntityKeyword("xpressbees",                 EntityCategory.DELIVERY, "Xpressbees"))
        add(EntityKeyword("ekart",                      EntityCategory.DELIVERY, "Ekart"))
        add(EntityKeyword("amazon logistics",           EntityCategory.DELIVERY, "Amazon Logistics"))
        add(EntityKeyword("ups courier",                EntityCategory.DELIVERY, "UPS"))
        add(EntityKeyword("ups",                        EntityCategory.DELIVERY, "UPS"))
        add(EntityKeyword("aramex",                     EntityCategory.DELIVERY, "Aramex"))
        add(EntityKeyword("courier service",            EntityCategory.DELIVERY, "Courier"))
        add(EntityKeyword("parcel",                     EntityCategory.DELIVERY, "Courier"))  // "your parcel" scam

        // ── TELECOM ─────────────────────────────────────────────────────
        // Jio, Airtel, Vi, BSNL — SIM disconnection scam is very common
        add(EntityKeyword("reliance jio",               EntityCategory.TELECOM, "Jio"))
        add(EntityKeyword("jio telecom",                EntityCategory.TELECOM, "Jio"))
        add(EntityKeyword("jio",                        EntityCategory.TELECOM, "Jio"))
        add(EntityKeyword("bharti airtel",              EntityCategory.TELECOM, "Airtel"))
        add(EntityKeyword("airtel",                     EntityCategory.TELECOM, "Airtel"))
        add(EntityKeyword("vodafone idea",              EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("vodafone",                   EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("vi network",                 EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("vi",                         EntityCategory.TELECOM, "Vi"))
        add(EntityKeyword("bsnl",                       EntityCategory.TELECOM, "BSNL"))
        add(EntityKeyword("mtnl",                       EntityCategory.TELECOM, "MTNL"))
        add(EntityKeyword("telecom provider",           EntityCategory.TELECOM, "Telecom"))
        add(EntityKeyword("your mobile network",        EntityCategory.TELECOM, "Telecom"))
        add(EntityKeyword("your sim card",              EntityCategory.TELECOM, "Telecom"))

        // ── UPI / PAYMENT ───────────────────────────────────────────────
        add(EntityKeyword("paytm bank",                 EntityCategory.UPI_PAYMENT, "Paytm"))
        add(EntityKeyword("paytm",                      EntityCategory.UPI_PAYMENT, "Paytm"))
        add(EntityKeyword("phone pe",                   EntityCategory.UPI_PAYMENT, "PhonePe"))
        add(EntityKeyword("phonepe",                    EntityCategory.UPI_PAYMENT, "PhonePe"))
        add(EntityKeyword("google pay",                 EntityCategory.UPI_PAYMENT, "Google Pay"))
        add(EntityKeyword("gpay",                       EntityCategory.UPI_PAYMENT, "Google Pay"))
        add(EntityKeyword("amazon pay",                 EntityCategory.UPI_PAYMENT, "Amazon Pay"))
        add(EntityKeyword("cred",                       EntityCategory.UPI_PAYMENT, "CRED"))
        add(EntityKeyword("razorpay",                   EntityCategory.UPI_PAYMENT, "Razorpay"))
        add(EntityKeyword("bhim upi",                   EntityCategory.UPI_PAYMENT, "BHIM"))
        add(EntityKeyword("bhim",                       EntityCategory.UPI_PAYMENT, "BHIM"))
        add(EntityKeyword("mobikwik",                   EntityCategory.UPI_PAYMENT, "MobiKwik"))
        add(EntityKeyword("freecharge",                 EntityCategory.UPI_PAYMENT, "FreeCharge"))
        add(EntityKeyword("airtel money",               EntityCategory.UPI_PAYMENT, "Airtel Money"))
        add(EntityKeyword("jio money",                  EntityCategory.UPI_PAYMENT, "Jio Money"))
        add(EntityKeyword("upi",                        EntityCategory.UPI_PAYMENT, "UPI"))

        // ── ECOMMERCE ───────────────────────────────────────────────────
        add(EntityKeyword("amazon india",               EntityCategory.ECOMMERCE, "Amazon"))
        add(EntityKeyword("amazon",                     EntityCategory.ECOMMERCE, "Amazon"))
        add(EntityKeyword("flipkart",                   EntityCategory.ECOMMERCE, "Flipkart"))
        add(EntityKeyword("myntra",                     EntityCategory.ECOMMERCE, "Myntra"))
        add(EntityKeyword("meesho",                     EntityCategory.ECOMMERCE, "Meesho"))
        add(EntityKeyword("snapdeal",                   EntityCategory.ECOMMERCE, "Snapdeal"))
        add(EntityKeyword("ajio",                       EntityCategory.ECOMMERCE, "AJIO"))
        add(EntityKeyword("tata cliq",                  EntityCategory.ECOMMERCE, "Tata CLiQ"))
        add(EntityKeyword("nykaa",                      EntityCategory.ECOMMERCE, "Nykaa"))
        add(EntityKeyword("olx",                        EntityCategory.ECOMMERCE, "OLX"))
        add(EntityKeyword("indiamart",                  EntityCategory.ECOMMERCE, "IndiaMART"))
        add(EntityKeyword("zomato",                     EntityCategory.ECOMMERCE, "Zomato"))
        add(EntityKeyword("swiggy",                     EntityCategory.ECOMMERCE, "Swiggy"))
        add(EntityKeyword("blinkit",                    EntityCategory.ECOMMERCE, "Blinkit"))
        add(EntityKeyword("zepto",                      EntityCategory.ECOMMERCE, "Zepto"))
        add(EntityKeyword("bigbasket",                  EntityCategory.ECOMMERCE, "BigBasket"))
        add(EntityKeyword("dunzo",                      EntityCategory.ECOMMERCE, "Dunzo"))
        add(EntityKeyword("jiomart",                    EntityCategory.ECOMMERCE, "JioMart"))

        // ── INSURANCE ───────────────────────────────────────────────────
        add(EntityKeyword("life insurance corporation", EntityCategory.INSURANCE, "LIC"))
        add(EntityKeyword("lic of india",               EntityCategory.INSURANCE, "LIC"))
        add(EntityKeyword("lic",                        EntityCategory.INSURANCE, "LIC"))
        add(EntityKeyword("star health insurance",      EntityCategory.INSURANCE, "Star Health"))
        add(EntityKeyword("star health",                EntityCategory.INSURANCE, "Star Health"))
        add(EntityKeyword("max life insurance",         EntityCategory.INSURANCE, "Max Life"))
        add(EntityKeyword("max life",                   EntityCategory.INSURANCE, "Max Life"))
        add(EntityKeyword("bajaj allianz",              EntityCategory.INSURANCE, "Bajaj Allianz"))
        add(EntityKeyword("hdfc life",                  EntityCategory.INSURANCE, "HDFC Life"))
        add(EntityKeyword("sbi life",                   EntityCategory.INSURANCE, "SBI Life"))
        add(EntityKeyword("icici prudential life",      EntityCategory.INSURANCE, "ICICI Prudential Life"))
        add(EntityKeyword("icici lombard",              EntityCategory.INSURANCE, "ICICI Lombard"))
        add(EntityKeyword("new india assurance",        EntityCategory.INSURANCE, "New India Assurance"))
        add(EntityKeyword("national insurance",         EntityCategory.INSURANCE, "National Insurance"))
        add(EntityKeyword("united india insurance",     EntityCategory.INSURANCE, "United India Insurance"))
        add(EntityKeyword("oriental insurance",         EntityCategory.INSURANCE, "Oriental Insurance"))
        add(EntityKeyword("tata aia",                   EntityCategory.INSURANCE, "Tata AIA"))
        add(EntityKeyword("reliance life",              EntityCategory.INSURANCE, "Reliance Life"))
        add(EntityKeyword("birla sun life",             EntityCategory.INSURANCE, "Aditya Birla Sun Life"))
        // NOTE: Generic "insurance" catch-all was removed — it caused false positives
        // (e.g. "insurance policy update" matching INSURANCE entity).
        // Only specific insurance company names are matched.

        // ── TECH_SUPPORT ────────────────────────────────────────────────
        add(EntityKeyword("microsoft support",          EntityCategory.TECH_SUPPORT, "Microsoft Support"))
        add(EntityKeyword("microsoft security",         EntityCategory.TECH_SUPPORT, "Microsoft Security"))
        add(EntityKeyword("windows support",            EntityCategory.TECH_SUPPORT, "Windows Support"))
        add(EntityKeyword("windows security",           EntityCategory.TECH_SUPPORT, "Windows Security"))
        add(EntityKeyword("apple support",              EntityCategory.TECH_SUPPORT, "Apple Support"))
        add(EntityKeyword("apple security",             EntityCategory.TECH_SUPPORT, "Apple Security"))
        add(EntityKeyword("google support",             EntityCategory.TECH_SUPPORT, "Google Support"))
        add(EntityKeyword("samsung support",            EntityCategory.TECH_SUPPORT, "Samsung Support"))
        add(EntityKeyword("antivirus support",          EntityCategory.TECH_SUPPORT, "Antivirus Support"))
        add(EntityKeyword("norton support",             EntityCategory.TECH_SUPPORT, "Norton Support"))
        add(EntityKeyword("mcafee support",             EntityCategory.TECH_SUPPORT, "McAfee Support"))
        add(EntityKeyword("tech support",               EntityCategory.TECH_SUPPORT, "Tech Support"))
        add(EntityKeyword("technical support",          EntityCategory.TECH_SUPPORT, "Tech Support"))
        add(EntityKeyword("customer support team",      EntityCategory.TECH_SUPPORT, "Tech Support"))

        // ── MUTUAL_FUND ─────────────────────────────────────────────────
        // Investment platforms and AMCs — impersonated for trading tip / guaranteed
        // returns scams. A key rule: no real AMC guarantees returns.
        add(EntityKeyword("sbi mutual fund",            EntityCategory.MUTUAL_FUND, "SBI Mutual Fund"))
        add(EntityKeyword("sbi mf",                     EntityCategory.MUTUAL_FUND, "SBI MF"))
        add(EntityKeyword("hdfc mutual fund",           EntityCategory.MUTUAL_FUND, "HDFC Mutual Fund"))
        add(EntityKeyword("hdfc mf",                    EntityCategory.MUTUAL_FUND, "HDFC MF"))
        add(EntityKeyword("icici prudential mutual",    EntityCategory.MUTUAL_FUND, "ICICI Prudential MF"))
        add(EntityKeyword("icici prudential",           EntityCategory.MUTUAL_FUND, "ICICI Prudential MF"))
        add(EntityKeyword("axis mutual fund",           EntityCategory.MUTUAL_FUND, "Axis MF"))
        add(EntityKeyword("kotak mutual fund",          EntityCategory.MUTUAL_FUND, "Kotak MF"))
        add(EntityKeyword("nippon india mutual",        EntityCategory.MUTUAL_FUND, "Nippon India MF"))
        add(EntityKeyword("nippon india",               EntityCategory.MUTUAL_FUND, "Nippon India MF"))
        add(EntityKeyword("mirae asset",                EntityCategory.MUTUAL_FUND, "Mirae Asset"))
        add(EntityKeyword("dsp mutual fund",            EntityCategory.MUTUAL_FUND, "DSP MF"))
        add(EntityKeyword("aditya birla sun life",      EntityCategory.MUTUAL_FUND, "Aditya Birla SL MF"))
        add(EntityKeyword("aditya birla mf",            EntityCategory.MUTUAL_FUND, "Aditya Birla MF"))
        add(EntityKeyword("tata mutual fund",           EntityCategory.MUTUAL_FUND, "Tata MF"))
        add(EntityKeyword("franklin templeton",         EntityCategory.MUTUAL_FUND, "Franklin Templeton"))
        add(EntityKeyword("edelweiss mutual",           EntityCategory.MUTUAL_FUND, "Edelweiss MF"))
        add(EntityKeyword("motilal oswal",              EntityCategory.MUTUAL_FUND, "Motilal Oswal"))
        add(EntityKeyword("groww",                      EntityCategory.MUTUAL_FUND, "Groww"))
        add(EntityKeyword("zerodha",                    EntityCategory.MUTUAL_FUND, "Zerodha"))
        add(EntityKeyword("upstox",                     EntityCategory.MUTUAL_FUND, "Upstox"))
        add(EntityKeyword("angel broking",              EntityCategory.MUTUAL_FUND, "Angel Broking"))
        add(EntityKeyword("angel one",                  EntityCategory.MUTUAL_FUND, "Angel One"))
        add(EntityKeyword("sharekhan",                  EntityCategory.MUTUAL_FUND, "Sharekhan"))
        add(EntityKeyword("5paisa",                     EntityCategory.MUTUAL_FUND, "5paisa"))
        add(EntityKeyword("mutual fund",                EntityCategory.MUTUAL_FUND, "Mutual Fund"))

        // ── NBFC ────────────────────────────────────────────────────────
        // Non-Banking Financial Companies — impersonated for fake loan offers
        add(EntityKeyword("bajaj finserv",              EntityCategory.NBFC, "Bajaj Finserv"))
        add(EntityKeyword("bajaj finance",              EntityCategory.NBFC, "Bajaj Finance"))
        add(EntityKeyword("bajaj",                      EntityCategory.NBFC, "Bajaj Finance"))
        add(EntityKeyword("muthoot finance",            EntityCategory.NBFC, "Muthoot Finance"))
        add(EntityKeyword("muthoot",                    EntityCategory.NBFC, "Muthoot Finance"))
        add(EntityKeyword("iifl finance",               EntityCategory.NBFC, "IIFL Finance"))
        add(EntityKeyword("iifl",                       EntityCategory.NBFC, "IIFL Finance"))
        add(EntityKeyword("hdb financial",              EntityCategory.NBFC, "HDB Financial"))
        add(EntityKeyword("hdb",                        EntityCategory.NBFC, "HDB Financial"))
        add(EntityKeyword("aditya birla finance",       EntityCategory.NBFC, "Aditya Birla Finance"))
        add(EntityKeyword("tata capital",               EntityCategory.NBFC, "Tata Capital"))
        add(EntityKeyword("mahindra finance",           EntityCategory.NBFC, "Mahindra Finance"))
        add(EntityKeyword("fullerton india",            EntityCategory.NBFC, "Fullerton India"))
        add(EntityKeyword("hero fincorp",               EntityCategory.NBFC, "Hero FinCorp"))
        add(EntityKeyword("piramal finance",            EntityCategory.NBFC, "Piramal Finance"))
        add(EntityKeyword("clix capital",               EntityCategory.NBFC, "Clix Capital"))
        add(EntityKeyword("navi",                       EntityCategory.NBFC, "Navi Finance"))
        add(EntityKeyword("early salary",               EntityCategory.NBFC, "EarlySalary"))
        add(EntityKeyword("stashfin",                   EntityCategory.NBFC, "StashFin"))
        add(EntityKeyword("money view",                 EntityCategory.NBFC, "MoneyView"))
        add(EntityKeyword("cashe",                      EntityCategory.NBFC, "CASHe"))
        add(EntityKeyword("lendingkart",                EntityCategory.NBFC, "LendingKart"))
        add(EntityKeyword("capital float",              EntityCategory.NBFC, "Capital Float"))
        add(EntityKeyword("cholamandalam",              EntityCategory.NBFC, "Chola Finance"))
        add(EntityKeyword("shriram finance",            EntityCategory.NBFC, "Shriram Finance"))
        add(EntityKeyword("mahindra rural housing",     EntityCategory.NBFC, "Mahindra Rural Housing"))
        add(EntityKeyword("pnb housing",                EntityCategory.NBFC, "PNB Housing Finance"))

        // ── CRYPTO_EXCHANGE ─────────────────────────────────────────────
        // Fake exchange logins, wallet phishing, crypto "doubling" scams
        add(EntityKeyword("wazirx",                     EntityCategory.CRYPTO_EXCHANGE, "WazirX"))
        add(EntityKeyword("coindcx",                    EntityCategory.CRYPTO_EXCHANGE, "CoinDCX"))
        add(EntityKeyword("coinswitch kuber",           EntityCategory.CRYPTO_EXCHANGE, "CoinSwitch Kuber"))
        add(EntityKeyword("coinswitch",                 EntityCategory.CRYPTO_EXCHANGE, "CoinSwitch"))
        add(EntityKeyword("zebpay",                     EntityCategory.CRYPTO_EXCHANGE, "ZebPay"))
        add(EntityKeyword("bitbns",                     EntityCategory.CRYPTO_EXCHANGE, "BitBNS"))
        add(EntityKeyword("giottus",                    EntityCategory.CRYPTO_EXCHANGE, "Giottus"))
        add(EntityKeyword("binance",                    EntityCategory.CRYPTO_EXCHANGE, "Binance"))
        add(EntityKeyword("coinbase",                   EntityCategory.CRYPTO_EXCHANGE, "Coinbase"))
        add(EntityKeyword("kraken",                     EntityCategory.CRYPTO_EXCHANGE, "Kraken"))
        add(EntityKeyword("crypto exchange",            EntityCategory.CRYPTO_EXCHANGE, "Crypto Exchange"))

        // ── JOB_PORTAL ──────────────────────────────────────────────────
        // Fake job portals charge registration fees, steal personal info
        add(EntityKeyword("naukri com",                 EntityCategory.JOB_PORTAL, "Naukri.com"))
        add(EntityKeyword("naukri",                     EntityCategory.JOB_PORTAL, "Naukri.com"))
        add(EntityKeyword("indeed india",               EntityCategory.JOB_PORTAL, "Indeed"))
        add(EntityKeyword("indeed",                     EntityCategory.JOB_PORTAL, "Indeed"))
        add(EntityKeyword("linkedin india",             EntityCategory.JOB_PORTAL, "LinkedIn"))
        add(EntityKeyword("linkedin",                   EntityCategory.JOB_PORTAL, "LinkedIn"))
        add(EntityKeyword("apna app",                   EntityCategory.JOB_PORTAL, "Apna"))
        add(EntityKeyword("apna",                       EntityCategory.JOB_PORTAL, "Apna"))
        add(EntityKeyword("monster india",              EntityCategory.JOB_PORTAL, "Monster India"))
        add(EntityKeyword("internshala",                EntityCategory.JOB_PORTAL, "Internshala"))
        add(EntityKeyword("freshersworld",              EntityCategory.JOB_PORTAL, "FreshersWorld"))
        add(EntityKeyword("shine com",                  EntityCategory.JOB_PORTAL, "Shine.com"))
        add(EntityKeyword("timesjobs",                  EntityCategory.JOB_PORTAL, "TimesJobs"))
        add(EntityKeyword("quikr jobs",                 EntityCategory.JOB_PORTAL, "Quikr Jobs"))
        add(EntityKeyword("hr department",              EntityCategory.JOB_PORTAL, "HR Dept"))
        add(EntityKeyword("recruitment team",           EntityCategory.JOB_PORTAL, "Recruitment"))
        add(EntityKeyword("hiring team",                EntityCategory.JOB_PORTAL, "Recruitment"))

        // ── LOTTERY_ORG ─────────────────────────────────────────────────
        // These organizations do NOT exist legitimately.
        // Any "prize committee" or "lucky draw department" is always a scam.
        add(EntityKeyword("national lucky draw",        EntityCategory.LOTTERY_ORG, "Fake Lucky Draw"))
        add(EntityKeyword("national lottery",           EntityCategory.LOTTERY_ORG, "Fake Lottery"))
        add(EntityKeyword("india lucky draw",           EntityCategory.LOTTERY_ORG, "Fake Lucky Draw"))
        add(EntityKeyword("prize committee",            EntityCategory.LOTTERY_ORG, "Fake Prize Committee"))
        add(EntityKeyword("reward committee",           EntityCategory.LOTTERY_ORG, "Fake Reward Committee"))
        add(EntityKeyword("winner committee",           EntityCategory.LOTTERY_ORG, "Fake Winner Committee"))
        add(EntityKeyword("prize department",           EntityCategory.LOTTERY_ORG, "Fake Prize Dept"))
        add(EntityKeyword("lucky draw",      EntityCategory.LOTTERY_ORG, "Fake Lucky Draw Dept"))
        add(EntityKeyword("prize distribution",         EntityCategory.LOTTERY_ORG, "Fake Prize Distribution"))
        add(EntityKeyword("winner announcement",        EntityCategory.LOTTERY_ORG, "Fake Winner Announcement"))
        add(EntityKeyword("bumper draw",                EntityCategory.LOTTERY_ORG, "Fake Bumper Draw"))
        add(EntityKeyword("lottery",                EntityCategory.LOTTERY_ORG, "Fake Lottery"))
        add(EntityKeyword("prize draw",                EntityCategory.LOTTERY_ORG, "Fake Prize draw"))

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

        // Per-category: track the best (earliest position, longest keyword) match.
        // This prevents shorter/later keywords in the same category from adding
        // extra duplicate entries (e.g. "parcel" after "fedex" for DELIVERY).
        val bestPerCategory = mutableMapOf<EntityCategory, Pair<Int, EntityKeyword>>()

        for (entry in entityKeywords) {
            val pos = indexOfWholePhrase(normalizedText, entry.keyword)
            if (pos != -1) {
                val existing = bestPerCategory[entry.category]
                if (existing == null) {
                    // First match for this category
                    bestPerCategory[entry.category] = pos to entry
                } else {
                    val (existingPos, existingEntry) = existing
                    // Keep the earlier-position match; on tie, keep the longer keyword
                    if (pos < existingPos ||
                        (pos == existingPos && entry.keyword.length > existingEntry.keyword.length)) {
                        bestPerCategory[entry.category] = pos to entry
                    }
                }
            }
        }

        return bestPerCategory.values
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
