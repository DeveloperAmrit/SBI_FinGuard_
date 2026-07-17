package com.example.finguard.engine.dal

/**
 * The set of on-device apps the DAL freezes during a lock — UPI payment apps and
 * bank/mobile-banking apps. Used by [com.example.finguard.service.DalAccessibilityService]
 * to decide whether a foregrounded app should be blocked.
 *
 * The list is a curated default of popular Indian UPI + banking packages; the
 * user can extend/override it via [DalConfig]. We also apply a lightweight
 * heuristic ([looksLikeBankingOrUpi]) so newly-installed banking apps not on the
 * list are still caught.
 */
object LockedApps {

    /** Popular UPI / wallet apps. */
    val UPI_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",                        // PhonePe
        "com.phonepe.simulator",
        "net.one97.paytm",                        // Paytm
        "in.org.npci.upiapp",                     // BHIM
        "in.amazon.mShop.android.shopping",       // Amazon (Amazon Pay UPI)
        "com.mobikwik_new",                       // MobiKwik
        "com.freecharge.android",                 // Freecharge
        "com.whatsapp",                           // WhatsApp Pay
        "com.dreamplug.androidapp",               // CRED
        "com.samsung.android.spay",               // Samsung Pay
        "com.myairtelapp"                         // Airtel Thanks / Airtel Payments Bank
    )

    /** Popular bank / mobile-banking apps. */
    val BANK_PACKAGES: Set<String> = setOf(
        "com.sbi.lotusintouch",                   // SBI YONO
        "com.sbi.SBIFreedomPlus",                 // SBI Anywhere
        "com.msf.kbank.mobile",                   // Kotak
        "com.csam.icici.bank.imobile",            // ICICI iMobile
        "com.snapwork.hdfc",                      // HDFC
        "com.axis.mobile",                        // Axis
        "com.bankofbaroda.mconnect",              // BoB
        "com.infrasofttech.pnbmobile",            // PNB
        "com.bankofindia.boiapp",                 // BoI
        "com.canarabank.mobility",                // Canara
        "com.fss.unionbps",                       // Union Bank
        "com.YesBank"                             // YES Bank
    )

    /** The built-in default lock set (UPI + banks). */
    val DEFAULT_LOCKED: Set<String> = UPI_PACKAGES + BANK_PACKAGES

    /**
     * Heuristic catch-all for banking/UPI apps not explicitly listed. Kept
     * deliberately conservative (package-name signals only) to avoid locking
     * unrelated apps.
     */
    fun looksLikeBankingOrUpi(packageName: String): Boolean {
        val p = packageName.lowercase()
        val hints = listOf("upi", "bank", "wallet", "payment", "paisa", "netbank")
        return hints.any { p.contains(it) }
    }
}
