package com.example.finguard.engine.scan

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

/**
 * AppRiskAnalyzer — inspects apps for security risks.
 *
 * Two entry surfaces:
 *  - Installed apps (by package name): [scanAllApps], [scanSingleApp].
 *  - **Downloaded APK files (not yet installed): [analyzeApk]** — used by the
 *    live-download watcher ([com.example.finguard.service.AppGuardService]) to
 *    scan an .apk the moment a browser drops it in Downloads, BEFORE install.
 *
 * Per app/APK it checks:
 *   1. Sideload / install source     — from outside a trusted store?
 *   2. Fake banking app              — official bank package but sideloaded.
 *   3. Name/logo impersonation       — label mimics a bank (SBI/YONO/…) but the
 *                                       package isn't the official one.
 *   4. Known malicious package names — hardcoded blocklist fragments.
 *   5. Dangerous permission combos   — SMS + overlay + accessibility + install…
 */
object AppRiskAnalyzer {

    enum class RiskLevel { SAFE, SUSPICIOUS, DANGEROUS }

    data class AppScanResult(
        val packageName: String,
        val appName: String,
        val riskLevel: RiskLevel,
        val reasons: List<String>,
        val installSource: String,
        val permissions: List<String>,
        val isSideloaded: Boolean,
        val isFakeBankingApp: Boolean,
        /** Set only for [analyzeApk] results — the scanned .apk path. */
        val apkPath: String? = null
    )

    /** Official Play-Store package for the real SBI YONO app. */
    const val OFFICIAL_YONO_PACKAGE = "com.sbi.lotusintouch"

    /**
     * Label tokens the SBI YONO brand is known by. If an app's LABEL contains any
     * of these but it is NOT the official [OFFICIAL_YONO_PACKAGE], it is almost
     * certainly a YONO impersonator.
     */
    private val yonoBrandTokens = listOf("yono", "sbi yono", "yono sbi", "yono lite", "sbi anywhere")

    private val officialBankingApps = mapOf(
        "com.sbi.lotusintouch" to "SBI YONO",
        "com.sbi.SBIFreedomPlus" to "SBI Freedom",
        "com.sbi.SBAnywhereCorporate" to "SBI Corporate",
        "com.csam.icici.bank.imobile" to "ICICI iMobile",
        "com.msf.kbank.mobile" to "Kotak 811",
        "com.axis.mobile" to "Axis Mobile",
        "com.bob.bank.bobmworld" to "BOB World",
        "net.one97.paytm" to "Paytm",
        "com.phonepe.app" to "PhonePe",
        "com.google.android.apps.nbu.paisa.user" to "Google Pay"
    )

    /**
     * Brand keyword → token expected in a legitimate package name. If an app's
     * LABEL contains the keyword but its package doesn't contain the token (and
     * isn't an official package), it's impersonating that brand.
     */
    private val bankBrandTokens = mapOf(
        "yono" to "sbi",
        "sbi" to "sbi",
        "state bank" to "sbi",
        "paytm" to "paytm",
        "phonepe" to "phonepe",
        "google pay" to "paisa",
        "gpay" to "paisa",
        "icici" to "icici",
        "hdfc" to "hdfc",
        "axis bank" to "axis",
        "kotak" to "kbank",
        "bank of baroda" to "bob"
    )

    private val maliciousPackageFragments = listOf(
        "fakeyono", "sbiyono.free", "yono.mod", "sbi.hack",
        "freepaytm", "paytm.mod", "phonepe.hack", "upi.free",
        "loan.instant.free", "lottery.winner", "earn.money.fast",
        "remote.screen", "spy.tracker", "keylogger"
    )

    private val dangerousPermissions = setOf(
        "android.permission.SEND_SMS",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.BIND_ACCESSIBILITY_SERVICE",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.REQUEST_INSTALL_PACKAGES",
        "android.permission.READ_CALL_LOG",
        "android.permission.CALL_PHONE",
        "android.permission.WRITE_SETTINGS",
        "android.permission.BIND_DEVICE_ADMIN"
    )

    private val trustedInstallers = setOf(
        "com.android.vending",       // Google Play Store
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.huawei.appmarket",
        "com.amazon.venezia"         // Amazon Appstore
    )

    // ══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ══════════════════════════════════════════════════════════════════

    /** Scans all user-installed apps (plus any system app matching a bank package). */
    fun scanAllApps(context: Context): List<AppScanResult> {
        val pm = context.packageManager
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { app ->
                (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                    officialBankingApps.containsKey(app.packageName)
            }
            .mapNotNull { app -> try { analyzeInstalled(context, pm, app) } catch (_: Exception) { null } }
            .sortedByDescending { it.riskLevel.ordinal }
    }

    /** Deep-scans a single installed app by package name. */
    fun scanSingleApp(context: Context, packageName: String): AppScanResult? {
        val pm = context.packageManager
        return try {
            analyzeInstalled(context, pm, pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA))
        } catch (_: PackageManager.NameNotFoundException) { null }
    }

    /** Overall outcome of a dedicated Fake SBI YONO sweep. */
    enum class YonoVerdict {
        NO_YONO_FOUND,   // Nothing that looks like YONO is installed
        GENUINE_ONLY,    // Only the official, Play-Store-installed YONO is present
        FAKE_DETECTED    // One or more fake / impersonating YONO apps found
    }

    data class YonoScanResult(
        val verdict: YonoVerdict,
        val headline: String,
        /** Every installed app that referenced the YONO/SBI brand, with its risk. */
        val candidates: List<AppScanResult>,
        /** Subset of [candidates] judged to be fake / impersonating YONO. */
        val fakes: List<AppScanResult>,
        /** The genuine YONO result, if the real app is installed and clean. */
        val genuine: AppScanResult?
    )

    /**
     * Dedicated **Fake SBI YONO** detector.
     *
     * Sweeps every installed app, isolates anything that references the SBI / YONO
     * brand (by label OR package), and classifies each as genuine or fake. An app
     * is treated as a YONO impersonator when any of these hold:
     *   • its label mentions YONO but its package is NOT [OFFICIAL_YONO_PACKAGE];
     *   • it uses the official YONO package but was sideloaded (repackaged clone);
     *   • its package carries a known malicious YONO fragment (fakeyono, yono.mod…);
     *   • the shared risk engine already marked it a fake banking app.
     */
    fun scanForFakeYono(context: Context): YonoScanResult {
        val pm = context.packageManager
        val candidates = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { app ->
                val label = try { pm.getApplicationLabel(app).toString().lowercase() } catch (_: Exception) { "" }
                val pkg = app.packageName.lowercase()
                yonoBrandTokens.any { label.contains(it) } ||
                    label.contains("yono") || pkg.contains("yono") ||
                    app.packageName == OFFICIAL_YONO_PACKAGE ||
                    (label.contains("sbi") && pkg.contains("yono"))
            }
            .mapNotNull { app -> try { analyzeInstalled(context, pm, app) } catch (_: Exception) { null } }
            .sortedByDescending { it.riskLevel.ordinal }

        val fakes = candidates.filter { isYonoImpersonator(it) }
        val genuine = candidates.firstOrNull {
            it.packageName == OFFICIAL_YONO_PACKAGE && !it.isFakeBankingApp && !it.isSideloaded
        }

        val verdict = when {
            fakes.isNotEmpty() -> YonoVerdict.FAKE_DETECTED
            genuine != null -> YonoVerdict.GENUINE_ONLY
            else -> YonoVerdict.NO_YONO_FOUND
        }

        val headline = when (verdict) {
            YonoVerdict.FAKE_DETECTED ->
                "🚨 Fake SBI YONO app detected — do NOT open it or enter your details!"
            YonoVerdict.GENUINE_ONLY ->
                "✅ Only the genuine SBI YONO (from Play Store) is installed."
            YonoVerdict.NO_YONO_FOUND ->
                "ℹ️ No SBI YONO app found on this device."
        }

        return YonoScanResult(verdict, headline, candidates, fakes, genuine)
    }

    /**
     * Classifies a single scan result specifically as a YONO impersonator or not.
     * Also usable on [analyzeApk] output to vet a downloaded YONO .apk before install.
     */
    fun isYonoImpersonator(result: AppScanResult): Boolean {
        val label = result.appName.lowercase()
        val pkg = result.packageName.lowercase()

        // Uses the real YONO package but was sideloaded → repackaged clone.
        if (result.packageName == OFFICIAL_YONO_PACKAGE) return result.isSideloaded

        // Label claims YONO/SBI but it isn't the official package.
        val claimsYono = yonoBrandTokens.any { label.contains(it) } || label.contains("yono")
        val claimsSbiBank = label.contains("sbi") && (label.contains("bank") || label.contains("yono"))
        if (claimsYono || claimsSbiBank) return true

        // Malicious YONO-flavoured package fragments.
        if (listOf("fakeyono", "sbiyono", "yono.mod", "yono.free", "sbi.hack").any { pkg.contains(it) }) {
            return true
        }

        // Fall back to the shared engine's fake-banking judgment.
        return result.isFakeBankingApp
    }

    /**
     * Scans a downloaded **.apk file** before it is installed.
     *
     * @param apkPath absolute path to the .apk on disk
     * @return the scan result, or null if the file isn't a readable/valid APK.
     */
    fun analyzeApk(context: Context, apkPath: String): AppScanResult? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        else
            @Suppress("DEPRECATION") (PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES)

        val pkgInfo = try {
            pm.getPackageArchiveInfo(apkPath, flags)
        } catch (_: Exception) { null } ?: return null

        // Point the ApplicationInfo at the file so the label/icon can be read from it.
        val appInfo = pkgInfo.applicationInfo?.apply {
            sourceDir = apkPath
            publicSourceDir = apkPath
        }
        val appName = try {
            appInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkgInfo.packageName
        } catch (_: Exception) { pkgInfo.packageName }

        // A file in Downloads has no installer → treat as sideloaded.
        val result = evaluate(
            packageName = pkgInfo.packageName,
            appName = appName,
            packageInfo = pkgInfo,
            installer = null,
            isSystemApp = false,
            leadReason = "📦 Downloaded APK — scanned before install"
        )
        return result.copy(apkPath = apkPath)
    }

    /** True if [packageName] was installed from a trusted store (Play Store, etc.). */
    fun isFromTrustedInstaller(context: Context, packageName: String): Boolean {
        val installer = getInstallerPackage(context, packageName)
        return installer != null && installer in trustedInstallers
    }

    /** SHA-256 of an APK file (for reporting / dedup). Null on error. */
    fun sha256OfFile(apkPath: String): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        File(apkPath).inputStream().use { input ->
            val buf = ByteArray(8192)
            var n = input.read(buf)
            while (n >= 0) { md.update(buf, 0, n); n = input.read(buf) }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (_: Exception) { null }

    // ══════════════════════════════════════════════════════════════════
    //  PRIVATE ANALYSIS
    // ══════════════════════════════════════════════════════════════════

    private fun analyzeInstalled(
        context: Context,
        pm: PackageManager,
        appInfo: ApplicationInfo
    ): AppScanResult {
        val packageName = appInfo.packageName
        val appName = pm.getApplicationLabel(appInfo).toString()
        val packageInfo: PackageInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName,
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) { pm.getPackageInfo(packageName, 0) }

        val installer = getInstallerPackage(context, packageName)
        val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        return evaluate(packageName, appName, packageInfo, installer, isSystemApp, null)
    }

    /**
     * Shared risk evaluation used by both installed-app and APK-file paths.
     */
    private fun evaluate(
        packageName: String,
        appName: String,
        packageInfo: PackageInfo,
        installer: String?,
        isSystemApp: Boolean,
        leadReason: String?
    ): AppScanResult {
        val reasons = mutableListOf<String>()
        leadReason?.let { reasons.add(it) }

        // 1. Install source
        val isSideloaded = installer == null || installer !in trustedInstallers
        if (isSideloaded && !isSystemApp) {
            reasons.add("⚠️ Not from a trusted app store (sideloaded)")
        }

        // 2. Fake banking app (official package, sideloaded)
        var isFakeBankingApp = false
        if (officialBankingApps.containsKey(packageName) && isSideloaded) {
            reasons.add("🚨 Banking app not from Play Store — possible fake!")
            isFakeBankingApp = true
        }

        // 3. Name/logo impersonation — label claims a bank but package doesn't match
        val lowerName = appName.lowercase()
        val lowerPkg = packageName.lowercase()
        if (!officialBankingApps.containsKey(packageName)) {
            for ((brand, token) in bankBrandTokens) {
                if (lowerName.contains(brand)) {
                    if (!lowerPkg.contains(token)) {
                        reasons.add("🚨 Name imitates \"$brand\" but package is unrelated — likely fake app")
                        isFakeBankingApp = true
                    } else {
                        reasons.add("⚠️ Claims to be \"$brand\" but is not a recognized official app")
                    }
                    break
                }
            }
        }

        // 4. Known malicious package fragments
        for (fragment in maliciousPackageFragments) {
            if (lowerPkg.contains(fragment)) {
                reasons.add("🚨 Package name contains known malicious fragment: $fragment")
                break
            }
        }

        // 5. Dangerous permissions audit
        val requestedPerms = packageInfo.requestedPermissions?.toList() ?: emptyList()
        val dangerousFound = requestedPerms.filter { it in dangerousPermissions }
        if (dangerousFound.size >= 3) {
            reasons.add("⚠️ Requests ${dangerousFound.size} dangerous permissions")
        }
        if (requestedPerms.contains("android.permission.BIND_ACCESSIBILITY_SERVICE")) {
            reasons.add("🚨 Requests Accessibility Service (can read your screen & type for you)")
        }
        if (requestedPerms.contains("android.permission.SYSTEM_ALERT_WINDOW") &&
            requestedPerms.any { it == "android.permission.READ_SMS" || it == "android.permission.RECEIVE_SMS" }
        ) {
            reasons.add("🚨 Overlay + SMS read — classic OTP-theft combination")
        }
        if (requestedPerms.contains("android.permission.REQUEST_INSTALL_PACKAGES")) {
            reasons.add("⚠️ Can install other apps")
        }

        val hasRed = reasons.any { it.startsWith("🚨") }
        val hasAmber = reasons.any { it.startsWith("⚠️") }
        val riskLevel = when {
            isFakeBankingApp || hasRed -> RiskLevel.DANGEROUS
            hasAmber -> RiskLevel.SUSPICIOUS
            else -> RiskLevel.SAFE
        }

        return AppScanResult(
            packageName = packageName,
            appName = appName,
            riskLevel = riskLevel,
            reasons = reasons,
            installSource = installer ?: "Unknown (sideloaded)",
            permissions = requestedPerms,
            isSideloaded = isSideloaded,
            isFakeBankingApp = isFakeBankingApp
        )
    }

    private fun getInstallerPackage(context: Context, packageName: String): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(packageName)
        }
    } catch (_: Exception) { null }

    /** SHA-256 fingerprint of the first signing certificate of an installed app. */
    fun getSigningCertFingerprint(pm: PackageManager, packageName: String): String? {
        return try {
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                    .signatures?.firstOrNull()?.toByteArray()
            }
            certBytes?.let {
                MessageDigest.getInstance("SHA-256").digest(it).joinToString(":") { b -> "%02X".format(b) }
            }
        } catch (_: Exception) { null }
    }
}
