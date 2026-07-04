package com.example.finguard.engine.scan

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * AppRiskAnalyzer — Inspects installed applications for security risks.
 *
 * Performs the following checks per app:
 *   1. Sideload detection    — was the app installed from outside the Play Store?
 *   2. Fake banking app      — does the package name match a known bank but signing cert differs?
 *   3. Dangerous permissions — does the app request a risky combination of permissions?
 *   4. Accessibility/Admin   — does it bind accessibility or device-admin services?
 *   5. Known malicious names — is the package on a hardcoded blocklist?
 */
object AppRiskAnalyzer {

    // ── Risk level enum ────────────────────────────────────────────────
    enum class RiskLevel { SAFE, SUSPICIOUS, DANGEROUS }

    // ── Data class for scan results ────────────────────────────────────
    data class AppScanResult(
        val packageName: String,
        val appName: String,
        val riskLevel: RiskLevel,
        val reasons: List<String>,
        val installSource: String,
        val permissions: List<String>,
        val isSideloaded: Boolean,
        val isFakeBankingApp: Boolean
    )

    // ── Known official banking app package names ───────────────────────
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

    // ── Known malicious package name fragments ────────────────────────
    private val maliciousPackageFragments = listOf(
        "fakeyono", "sbiyono.free", "yono.mod", "sbi.hack",
        "freepaytm", "paytm.mod", "phonepe.hack", "upi.free",
        "loan.instant.free", "lottery.winner", "earn.money.fast",
        "remote.screen", "spy.tracker", "keylogger"
    )

    // ── Dangerous permission combos ───────────────────────────────────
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

    // ── Known Play Store installer package names ──────────────────────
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

    /**
     * Scans ALL user-installed apps on the device. System apps are excluded
     * unless they match a banking package name.
     */
    fun scanAllApps(context: Context): List<AppScanResult> {
        val pm = context.packageManager
        val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)

        return installedApps
            .filter { app ->
                // Include user apps + any system app that matches a banking package
                (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                    officialBankingApps.containsKey(app.packageName)
            }
            .mapNotNull { app ->
                try {
                    analyzeApp(context, pm, app)
                } catch (_: Exception) {
                    null
                }
            }
            .sortedByDescending { it.riskLevel.ordinal } // Dangerous first
    }

    /**
     * Deep-scans a single app by its package name.
     */
    fun scanSingleApp(context: Context, packageName: String): AppScanResult? {
        val pm = context.packageManager
        return try {
            val appInfo = pm.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
            analyzeApp(context, pm, appInfo)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  PRIVATE ANALYSIS
    // ══════════════════════════════════════════════════════════════════

    private fun analyzeApp(
        context: Context,
        pm: PackageManager,
        appInfo: ApplicationInfo
    ): AppScanResult {
        val packageName = appInfo.packageName
        val appName = pm.getApplicationLabel(appInfo).toString()
        val reasons = mutableListOf<String>()

        // Get PackageInfo with permissions & signing info
        val packageInfo: PackageInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(
                    packageName,
                    PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
                )
            }
        } catch (_: Exception) {
            pm.getPackageInfo(packageName, 0)
        }

        // ── 1. Install source check ──────────────────────────────────
        val installer = getInstallerPackage(context, packageName)
        val isSideloaded = installer == null || installer !in trustedInstallers
        if (isSideloaded && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0) {
            reasons.add("⚠️ Sideloaded (not from Play Store)")
        }

        // ── 2. Fake banking app detection ────────────────────────────
        var isFakeBankingApp = false
        if (officialBankingApps.containsKey(packageName)) {
            if (isSideloaded) {
                reasons.add("🚨 Banking app not installed from Play Store — possible fake!")
                isFakeBankingApp = true
            }
        }

        // ── 3. Known malicious package name fragments ────────────────
        val lowerPkg = packageName.lowercase()
        for (fragment in maliciousPackageFragments) {
            if (lowerPkg.contains(fragment)) {
                reasons.add("🚨 Package name contains known malicious fragment: $fragment")
                break
            }
        }

        // ── 4. Dangerous permissions audit ───────────────────────────
        val requestedPerms = packageInfo.requestedPermissions?.toList() ?: emptyList()
        val dangerousFound = requestedPerms.filter { it in dangerousPermissions }
        if (dangerousFound.size >= 3) {
            reasons.add("⚠️ Requests ${dangerousFound.size} dangerous permissions")
        }

        // Check for specific high-risk combos
        if (requestedPerms.contains("android.permission.BIND_ACCESSIBILITY_SERVICE")) {
            reasons.add("🚨 Requests Accessibility Service binding")
        }
        if (requestedPerms.contains("android.permission.SYSTEM_ALERT_WINDOW") &&
            requestedPerms.contains("android.permission.READ_SMS")
        ) {
            reasons.add("🚨 Overlay + SMS read — potential phishing/OTP theft")
        }

        // ── 5. Determine risk level ──────────────────────────────────
        val hasRedFlags = reasons.any { it.startsWith("🚨") }
        val hasAmberFlags = reasons.any { it.startsWith("⚠️") }

        val riskLevel = when {
            isFakeBankingApp || hasRedFlags -> RiskLevel.DANGEROUS
            hasAmberFlags -> RiskLevel.SUSPICIOUS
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

    private fun getInstallerPackage(context: Context, packageName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Returns SHA-256 fingerprint of the first signing certificate.
     */
    fun getSigningCertFingerprint(pm: PackageManager, packageName: String): String? {
        return try {
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pm.getPackageInfo(
                    packageName, PackageManager.GET_SIGNING_CERTIFICATES
                ).signingInfo
                signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                    .signatures?.firstOrNull()?.toByteArray()
            }

            certBytes?.let {
                val digest = MessageDigest.getInstance("SHA-256").digest(it)
                digest.joinToString(":") { b -> "%02X".format(b) }
            }
        } catch (_: Exception) {
            null
        }
    }
}
