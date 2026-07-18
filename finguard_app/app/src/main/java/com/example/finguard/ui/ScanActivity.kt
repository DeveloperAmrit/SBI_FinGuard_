package com.example.finguard.ui

import android.app.AlertDialog
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.finguard.BuildConfig
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityColors
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.engine.scan.AppRiskAnalyzer
import com.example.finguard.engine.scan.DocumentScanner
import com.example.finguard.util.ConnectivityHelper
import com.google.android.gms.safetynet.SafetyNet
import com.google.android.gms.safetynet.SafeBrowsingThreat
import com.google.android.gms.common.api.ApiException
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URI

/**
 * ScanActivity — Manual Scan Center
 *
 * Provides four manual scanning features:
 *   1. URL Scanner      — Check if a URL is safe via Google Safe Browsing API
 *   2. Device Scan      — Full audit of all installed apps for malware / fake banking apps
 *   3. App Scanner      — Deep scan any single installed app
 *   4. Document Scanner — Scan PDFs, images, docs for embedded threats
 */
class ScanActivity : BaseActivity() {

    // ── Trusted domains (reused from UrlScannerWorker) ────────────────
    private val hardcodedTrusted = listOf(
        "google.com", "apple.com", "microsoft.com", "amazon.com", "github.com",
        "sbi.co.in", "onlinesbi.sbi", "rbi.org.in", "npci.org.in", "paytm.com",
        "phonepe.com", "gpay.app", "ybl.co.in"
    )
    private var top10kSet: Set<String> = emptySet()

    // ── Document picker launcher ──────────────────────────────────────
    private val documentPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onDocumentPicked(it) }
    }

    // ══════════════════════════════════════════════════════════════════
    //  LIFECYCLE
    // ══════════════════════════════════════════════════════════════════

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan)

        // Load trusted domains in background
        lifecycleScope.launch(Dispatchers.IO) {
            top10kSet = loadTrustedDomains()
        }

        setupCommonNavigation()
        setActiveNavTab(R.id.navScan)
        
        setupUrlScanner()
        setupYonoScanner()
        setupDeviceScanner()
        setupAppScanner()
        setupDocumentScanner()
    }

    // ══════════════════════════════════════════════════════════════════
    //  FEATURE 1: URL SCANNER
    // ══════════════════════════════════════════════════════════════════

    private fun setupUrlScanner() {
        val etUrl = findViewById<EditText>(R.id.etUrlInput)
        val btnCheck = findViewById<MaterialButton>(R.id.btnCheckUrl)
        val resultContainer = findViewById<LinearLayout>(R.id.urlResultContainer)
        val ivResultIcon = findViewById<android.widget.ImageView>(R.id.tvUrlResultIcon)
        val tvResult = findViewById<TextView>(R.id.tvUrlResult)

        btnCheck.setOnClickListener {
            val rawUrl = etUrl.text.toString().trim()
            if (rawUrl.isEmpty()) {
                etUrl.error = "Please enter a URL"
                return@setOnClickListener
            }

            // Normalize URL
            val url = if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                "https://$rawUrl"
            } else rawUrl

            btnCheck.isEnabled = false
            btnCheck.text = "Checking..."
            resultContainer.visibility = View.GONE

            lifecycleScope.launch {
                val result = checkUrl(url)
                btnCheck.isEnabled = true
                btnCheck.text = "Check URL"
                resultContainer.visibility = View.VISIBLE

                if (result) {
                    ivResultIcon.setImageResource(R.drawable.ic_check_circle)
                    tvResult.text = "This URL is safe.\n$url"
                    tvResult.setTextColor(AccessibilityColors.safe(applicationContext))
                } else {
                    ivResultIcon.setImageResource(R.drawable.ic_error_circle)
                    tvResult.text = "Malicious URL detected!\n$url"
                    tvResult.setTextColor(AccessibilityColors.danger(applicationContext))
                }
            }
        }
    }

    /**
     * Full URL safety check pipeline (mirrors UrlScannerWorker logic):
     *   1. Hardcoded trusted list
     *   2. Top 10k trusted domains
     *   3. Room safe_browsing_cache
     *   4. Google Safe Browsing API (online)
     *
     * @return true if safe, false if malicious
     */
    private suspend fun checkUrl(url: String): Boolean = withContext(Dispatchers.IO) {
        val domain = try {
            URI(url).host?.lowercase() ?: ""
        } catch (_: Exception) { "" }

        // Step 1: Hardcoded trusted check
        if (isTrustedDomain(domain)) return@withContext true

        // Step 2: Top 10k check
        if (isDomainInTop10k(domain)) return@withContext true

        // Step 3: Cache check
        val db = AppDatabase.getDatabase(applicationContext)
        val urlDao = db.urlDao()
        val cached = urlDao.getSafeBrowsingCache(url)
        if (cached != null && System.currentTimeMillis() - cached.timestamp < 604_800_000L) {
            return@withContext cached.isSafe
        }

        // Step 4: Google Safe Browsing API
        if (!ConnectivityHelper.isOnline(applicationContext)) {
            return@withContext true // fail open when offline
        }

        val isSafe = callSafeBrowsingApi(url)

        // Cache the result
        urlDao.insertSafeBrowsingCache(
            SafeBrowsingCacheEntity(url = url, isSafe = isSafe, timestamp = System.currentTimeMillis())
        )

        return@withContext isSafe
    }

    private suspend fun callSafeBrowsingApi(url: String): Boolean {
        return try {
            val apiKey = BuildConfig.SAFE_BROWSING_API_KEY
            if (apiKey.isEmpty() || apiKey == "YOUR_ACTUAL_API_KEY_HERE") {
                return true // dev mode — fail open
            }
            SafetyNet.getClient(this@ScanActivity).initSafeBrowsing().await()
            val response = SafetyNet.getClient(this@ScanActivity).lookupUri(
                url, apiKey,
                SafeBrowsingThreat.TYPE_POTENTIALLY_HARMFUL_APPLICATION,
                SafeBrowsingThreat.TYPE_SOCIAL_ENGINEERING
            ).await()
            val safe = response.detectedThreats.isEmpty()
            SafetyNet.getClient(this@ScanActivity).shutdownSafeBrowsing()
            safe
        } catch (e: ApiException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FEATURE 1b: FAKE SBI YONO DETECTOR
    // ══════════════════════════════════════════════════════════════════

    private fun setupYonoScanner() {
        val btnScan = findViewById<MaterialButton>(R.id.btnScanYono)
        val resultContainer = findViewById<LinearLayout>(R.id.yonoResultContainer)
        val tvVerdict = findViewById<TextView>(R.id.tvYonoVerdict)
        val tvDetails = findViewById<TextView>(R.id.tvYonoDetails)

        btnScan.setOnClickListener {
            btnScan.isEnabled = false
            btnScan.text = "Scanning..."
            resultContainer.visibility = View.GONE

            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    AppRiskAnalyzer.scanForFakeYono(applicationContext)
                }

                btnScan.isEnabled = true
                btnScan.text = "Check for Fake YONO"
                resultContainer.visibility = View.VISIBLE

                tvVerdict.text = result.headline
                when (result.verdict) {
                    AppRiskAnalyzer.YonoVerdict.FAKE_DETECTED -> {
                        tvVerdict.setTextColor(AccessibilityColors.danger(applicationContext))
                        tvVerdict.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                    }
                    AppRiskAnalyzer.YonoVerdict.GENUINE_ONLY -> {
                        tvVerdict.setTextColor(AccessibilityColors.safe(applicationContext))
                        tvVerdict.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check_circle, 0, 0, 0)
                    }
                    AppRiskAnalyzer.YonoVerdict.NO_YONO_FOUND -> {
                        tvVerdict.setTextColor(AccessibilityColors.warning(applicationContext))
                        tvVerdict.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_warning_circle, 0, 0, 0)
                    }
                }

                // Detail lines: list each fake with its package + reasons.
                val details = StringBuilder()
                if (result.fakes.isNotEmpty()) {
                    for (fake in result.fakes) {
                        details.append("⛔ ${fake.appName}\n")
                        details.append("      Package: ${fake.packageName}\n")
                        details.append("      Source: ${fake.installSource}\n")
                        fake.reasons.take(4).forEach { details.append("      • $it\n") }
                        details.append("\n")
                    }
                    details.append("Uninstall this app immediately. The real SBI YONO comes only from the Google Play Store (package com.sbi.lotusintouch).")
                } else if (result.genuine != null) {
                    details.append("Verified: ${result.genuine.appName} (${result.genuine.packageName})\n")
                    details.append("Install source: ${result.genuine.installSource}")
                } else {
                    details.append("If you use SBI YONO, install it only from the Google Play Store.")
                }

                tvDetails.text = details.toString().trimEnd()
                tvDetails.visibility = View.VISIBLE
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FEATURE 2: DEVICE SCAN
    // ══════════════════════════════════════════════════════════════════

    private fun setupDeviceScanner() {
        val btnScan = findViewById<MaterialButton>(R.id.btnScanDevice)
        val progressContainer = findViewById<LinearLayout>(R.id.deviceScanProgress)
        val progressBar = findViewById<ProgressBar>(R.id.pbDeviceScan)
        val tvStatus = findViewById<TextView>(R.id.tvDeviceScanStatus)
        val summaryContainer = findViewById<LinearLayout>(R.id.deviceScanSummary)
        val rvResults = findViewById<RecyclerView>(R.id.rvDeviceScanResults)

        btnScan.setOnClickListener {
            btnScan.isEnabled = false
            btnScan.text = "Scanning..."
            progressContainer.visibility = View.VISIBLE
            summaryContainer.visibility = View.GONE
            rvResults.visibility = View.GONE

            lifecycleScope.launch {
                // Simulate progress while scanning
                val progressJob = launch {
                    for (i in 0..90 step 5) {
                        progressBar.progress = i
                        tvStatus.text = "Scanning installed apps... ($i%)"
                        delay(100)
                    }
                }

                val results = withContext(Dispatchers.IO) {
                    AppRiskAnalyzer.scanAllApps(applicationContext)
                }

                progressJob.cancel()
                progressBar.progress = 100
                tvStatus.text = "Scan complete! ${results.size} apps analyzed."

                delay(500)
                progressContainer.visibility = View.GONE

                // Show summary chips
                val safeCount = results.count { it.riskLevel == AppRiskAnalyzer.RiskLevel.SAFE }
                val suspiciousCount = results.count { it.riskLevel == AppRiskAnalyzer.RiskLevel.SUSPICIOUS }
                val dangerousCount = results.count { it.riskLevel == AppRiskAnalyzer.RiskLevel.DANGEROUS }

                findViewById<TextView>(R.id.tvDeviceSafe).apply {
                    text = "$safeCount Safe"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check_circle, 0, 0, 0)
                    compoundDrawablePadding = 8
                }
                findViewById<TextView>(R.id.tvDeviceSuspicious).apply {
                    text = "$suspiciousCount Warn"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_warning_circle, 0, 0, 0)
                    compoundDrawablePadding = 8
                }
                findViewById<TextView>(R.id.tvDeviceDangerous).apply {
                    text = "$dangerousCount Danger"
                    setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                    compoundDrawablePadding = 8
                }
                summaryContainer.visibility = View.VISIBLE

                // Show only suspicious + dangerous in list (or all if none flagged)
                val flagged = results.filter { it.riskLevel != AppRiskAnalyzer.RiskLevel.SAFE }
                val displayList = if (flagged.isNotEmpty()) flagged else results.take(10)

                rvResults.layoutManager = LinearLayoutManager(this@ScanActivity)
                rvResults.adapter = ScanResultAdapter(displayList)
                rvResults.visibility = View.VISIBLE

                btnScan.isEnabled = true
                btnScan.text = "Scan Device"
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FEATURE 3: APP SCANNER
    // ══════════════════════════════════════════════════════════════════

    private fun setupAppScanner() {
        val btnSelect = findViewById<MaterialButton>(R.id.btnSelectApp)

        btnSelect.setOnClickListener {
            showAppChooserDialog()
        }
    }

    private fun showAppChooserDialog() {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .sortedBy { pm.getApplicationLabel(it).toString().lowercase() }

        val appNames = apps.map { pm.getApplicationLabel(it).toString() }.toTypedArray()

        AlertDialog.Builder(this, R.style.Theme_FinGuardApp)
            .setTitle("Select an app to scan")
            .setItems(appNames) { _, which ->
                val selected = apps[which]
                performSingleAppScan(selected.packageName)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun performSingleAppScan(packageName: String) {
        val resultContainer = findViewById<LinearLayout>(R.id.appScanResultContainer)
        val tvName = findViewById<TextView>(R.id.tvAppScanName)
        val tvPackage = findViewById<TextView>(R.id.tvAppScanPackage)
        val tvRisk = findViewById<TextView>(R.id.tvAppScanRisk)
        val tvSource = findViewById<TextView>(R.id.tvAppScanSource)
        val tvPermissions = findViewById<TextView>(R.id.tvAppScanPermissions)
        val tvReasons = findViewById<TextView>(R.id.tvAppScanReasons)

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                AppRiskAnalyzer.scanSingleApp(applicationContext, packageName)
            } ?: return@launch

            resultContainer.visibility = View.VISIBLE

            tvName.text = result.appName
            tvPackage.text = result.packageName

            // Risk badge
            when (result.riskLevel) {
                AppRiskAnalyzer.RiskLevel.SAFE -> {
                    tvRisk.text = "SAFE"
                    tvRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check_circle, 0, 0, 0)
                    tvRisk.compoundDrawablePadding = 12
                    tvRisk.setTextColor(AccessibilityColors.safe(applicationContext))
                }
                AppRiskAnalyzer.RiskLevel.SUSPICIOUS -> {
                    tvRisk.text = "SUSPICIOUS"
                    tvRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_warning_circle, 0, 0, 0)
                    tvRisk.compoundDrawablePadding = 12
                    tvRisk.setTextColor(AccessibilityColors.warning(applicationContext))
                }
                AppRiskAnalyzer.RiskLevel.DANGEROUS -> {
                    tvRisk.text = "DANGEROUS"
                    tvRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                    tvRisk.compoundDrawablePadding = 12
                    tvRisk.setTextColor(AccessibilityColors.danger(applicationContext))
                }
            }

            tvSource.text = "Install source: ${result.installSource}"

            // Show top dangerous permissions
            val dangerousPerms = result.permissions.filter {
                it.contains("SMS") || it.contains("CALL") || it.contains("ACCESSIBILITY") ||
                    it.contains("OVERLAY") || it.contains("INSTALL") || it.contains("ADMIN") ||
                    it.contains("CAMERA") || it.contains("RECORD_AUDIO")
            }
            if (dangerousPerms.isNotEmpty()) {
                tvPermissions.text = "Notable permissions:\n" +
                    dangerousPerms.take(8).joinToString("\n") { "  • ${it.substringAfterLast(".")}" }
                tvPermissions.visibility = View.VISIBLE
            } else {
                tvPermissions.text = "No dangerous permissions requested"
                tvPermissions.visibility = View.VISIBLE
            }

            // Show reasons
            if (result.reasons.isNotEmpty()) {
                tvReasons.text = result.reasons.joinToString("\n")
                tvReasons.visibility = View.VISIBLE
            } else {
                tvReasons.text = "No issues found"
                tvReasons.setTextColor(AccessibilityColors.safe(applicationContext))
                tvReasons.visibility = View.VISIBLE
            }

            // Show cert fingerprint
            val cert = withContext(Dispatchers.IO) {
                AppRiskAnalyzer.getSigningCertFingerprint(packageManager, packageName)
            }
            if (cert != null) {
                tvPackage.text = "${result.packageName}\nCert: ${cert.take(23)}..."
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  FEATURE 4: DOCUMENT SCANNER
    // ══════════════════════════════════════════════════════════════════

    private fun setupDocumentScanner() {
        val btnPick = findViewById<MaterialButton>(R.id.btnPickDocument)

        btnPick.setOnClickListener {
            documentPickerLauncher.launch(
                arrayOf(
                    "application/pdf",
                    "image/*",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/msword",
                    "application/vnd.ms-excel",
                    "text/plain",
                    "text/csv"
                )
            )
        }
    }

    private fun onDocumentPicked(uri: android.net.Uri) {
        val progressContainer = findViewById<LinearLayout>(R.id.docScanProgress)
        val resultContainer = findViewById<LinearLayout>(R.id.docScanResultContainer)
        val tvStatus = findViewById<TextView>(R.id.tvDocScanStatus)

        progressContainer.visibility = View.VISIBLE
        resultContainer.visibility = View.GONE
        tvStatus.text = "Analyzing document..."

        lifecycleScope.launch {
            val scanResult = withContext(Dispatchers.IO) {
                DocumentScanner.scanDocument(applicationContext, uri)
            }

            // If there are extracted URLs, check them against Safe Browsing
            val maliciousUrls = mutableListOf<String>()
            if (scanResult.extractedUrls.isNotEmpty()) {
                tvStatus.text = "Checking ${scanResult.extractedUrls.size} URLs..."
                for (url in scanResult.extractedUrls) {
                    val isSafe = withContext(Dispatchers.IO) { checkUrl(url) }
                    if (!isSafe) maliciousUrls.add(url)
                }
            }

            progressContainer.visibility = View.GONE
            resultContainer.visibility = View.VISIBLE

            // Populate results
            findViewById<TextView>(R.id.tvDocFileName).text = scanResult.fileName
            findViewById<TextView>(R.id.tvDocFileSize).text = formatFileSize(scanResult.fileSize)

            // Recalculate risk with malicious URL info
            val finalRisk = when {
                maliciousUrls.isNotEmpty() -> DocumentScanner.RiskLevel.DANGEROUS
                else -> scanResult.overallRisk
            }

            val tvOverallRisk = findViewById<TextView>(R.id.tvDocOverallRisk)
            when (finalRisk) {
                DocumentScanner.RiskLevel.SAFE -> {
                    tvOverallRisk.text = "Document is SAFE"
                    tvOverallRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_check_circle, 0, 0, 0)
                    tvOverallRisk.compoundDrawablePadding = 12
                    tvOverallRisk.setTextColor(AccessibilityColors.safe(applicationContext))
                }
                DocumentScanner.RiskLevel.SUSPICIOUS -> {
                    tvOverallRisk.text = "SUSPICIOUS content detected"
                    tvOverallRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_warning_circle, 0, 0, 0)
                    tvOverallRisk.compoundDrawablePadding = 12
                    tvOverallRisk.setTextColor(AccessibilityColors.warning(applicationContext))
                }
                DocumentScanner.RiskLevel.DANGEROUS -> {
                    tvOverallRisk.text = "DANGEROUS content detected!"
                    tvOverallRisk.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_error_circle, 0, 0, 0)
                    tvOverallRisk.compoundDrawablePadding = 12
                    tvOverallRisk.setTextColor(AccessibilityColors.danger(applicationContext))
                }
            }

            // URLs summary
            val tvUrls = findViewById<TextView>(R.id.tvDocUrlsFound)
            if (scanResult.extractedUrls.isNotEmpty()) {
                val safeUrlCount = scanResult.extractedUrls.size - maliciousUrls.size
                tvUrls.text = "URLs found: ${scanResult.extractedUrls.size} " +
                    "($safeUrlCount safe, ${maliciousUrls.size} malicious)"
                tvUrls.visibility = View.VISIBLE
            } else {
                tvUrls.text = "No embedded URLs found"
                tvUrls.visibility = View.VISIBLE
            }

            // Suspicious patterns
            val tvPatterns = findViewById<TextView>(R.id.tvDocPatterns)
            if (scanResult.suspiciousPatterns.isNotEmpty()) {
                tvPatterns.text = scanResult.suspiciousPatterns.joinToString("\n")
                tvPatterns.visibility = View.VISIBLE
            } else {
                tvPatterns.visibility = View.GONE
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════
    //  HELPERS (reused from UrlScannerWorker)
    // ══════════════════════════════════════════════════════════════════

    private fun loadTrustedDomains(): Set<String> {
        return try {
            assets.open("trusted_top_10k.csv").use { stream ->
                BufferedReader(InputStreamReader(stream))
                    .readLines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun isTrustedDomain(domain: String): Boolean {
        return hardcodedTrusted.any { trusted ->
            domain.equals(trusted, ignoreCase = true) ||
                domain.endsWith(".$trusted", ignoreCase = true)
        }
    }

    private fun isDomainInTop10k(domain: String): Boolean {
        val d = domain.lowercase()
        return top10kSet.contains(d) || top10kSet.any { d.endsWith(".$it") }
    }

    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1_048_576 -> "${bytes / 1024} KB"
            else -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
        }
    }
}
