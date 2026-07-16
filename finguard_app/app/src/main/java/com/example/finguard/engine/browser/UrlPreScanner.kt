package com.example.finguard.engine.browser

import android.content.Context
import android.util.Log
import com.example.finguard.BuildConfig
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.util.ConnectivityHelper
import com.example.finguard.util.UrlSanitizer
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.safetynet.SafeBrowsingThreat
import com.google.android.gms.safetynet.SafetyNet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URI

/**
 * Standalone URL safety pre-scan for the **Virtual Background Browser** pipeline.
 *
 * This is the same detection logic as ASE Layer 4 ([com.example.finguard.worker.UrlScannerWorker])
 * but packaged as a one-shot, synchronous-style call that runs the instant a user
 * taps a link — **before** the page is ever loaded. Unlike the ASE worker it is not
 * tied to a captured message; it just answers "is this URL safe to open?".
 *
 * Order (cheapest → most expensive, all fail-open on error):
 *   1. Hardcoded trusted domains          → TRUSTED (open directly)
 *   2. Bundled top-10k trusted domains     → TRUSTED
 *   3. Local Safe Browsing cache (7-day)   → SAFE / MALICIOUS
 *   4. Offline?                            → SKIPPED_OFFLINE
 *   5. Google Safe Browsing API            → SAFE / MALICIOUS (cached)
 */
object UrlPreScanner {

    private const val TAG = "UrlPreScanner"
    private const val CACHE_TTL_MS = 604_800_000L   // 7 days

    private val hardcodedTrusted = listOf(
        "google.com", "apple.com", "microsoft.com", "amazon.com", "github.com",
        "sbi.co.in", "onlinesbi.sbi", "rbi.org.in", "npci.org.in", "paytm.com",
        "phonepe.com", "gpay.app", "ybl.co.in"
    )

    enum class Verdict {
        /** Known-good domain — safe to open directly in the normal browser. */
        TRUSTED,
        /** Passed all checks but not a known brand — open in the sandboxed Safe Browser. */
        SAFE,
        /** Flagged by Google Safe Browsing — warn the user before anything opens. */
        MALICIOUS,
        /** Offline; couldn't reach Safe Browsing — treat cautiously (Safe Browser). */
        SKIPPED_OFFLINE
    }

    data class Result(
        val verdict: Verdict,
        val url: String,
        val domain: String,
        /** Human-readable threat description when [verdict] == MALICIOUS. */
        val threatInfo: String? = null
    )

    /**
     * Scan [rawUrl] and return a routing [Result]. Runs on [Dispatchers.IO].
     */
    suspend fun scan(context: Context, rawUrl: String): Result = withContext(Dispatchers.IO) {
        val url = normalize(rawUrl)
        val domain = extractDomain(url)
        // Scan the FULL URL (path included) with PII stripped — never just the domain.
        val scanUrl = UrlSanitizer.sanitizeForScan(url)
        Log.i(TAG, "Scanning $scanUrl (domain=$domain)")

        // 1 + 2: trusted-domain fast path — BARE DOMAINS ONLY. A trusted domain with
        // a path (e.g. x.appspot.com/s/malware.html) must still be fully scanned.
        val top10k = loadTrustedDomains(context)
        if (UrlSanitizer.isBareDomain(url) && (isTrustedDomain(domain) || isDomainInTop10k(domain, top10k))) {
            return@withContext Result(Verdict.TRUSTED, url, domain)
        }

        val urlDao = AppDatabase.getDatabase(context).urlDao()

        // 3: local cache (keyed by PII-free URL)
        val cached = urlDao.getSafeBrowsingCache(scanUrl)
        if (cached != null && System.currentTimeMillis() - cached.timestamp <= CACHE_TTL_MS) {
            return@withContext if (cached.isSafe)
                Result(Verdict.SAFE, url, domain)
            else
                Result(Verdict.MALICIOUS, url, domain, "Previously flagged as malicious.")
        }

        // 4: offline
        if (!ConnectivityHelper.isOnline(context)) {
            Log.w(TAG, "Offline — Safe Browsing skipped")
            return@withContext Result(Verdict.SKIPPED_OFFLINE, url, domain)
        }

        // 5: Google Safe Browsing API (on the PII-free full URL)
        val apiScan = querySafeBrowsing(context, scanUrl)
        urlDao.insertSafeBrowsingCache(
            SafeBrowsingCacheEntity(url = scanUrl, isSafe = apiScan.safe, timestamp = System.currentTimeMillis())
        )
        if (apiScan.safe) {
            Result(Verdict.SAFE, url, domain)
        } else {
            Result(Verdict.MALICIOUS, url, domain, apiScan.description)
        }
    }

    // ── helpers (mirror UrlScannerWorker) ───────────────────────────────────

    private data class ApiScan(val safe: Boolean, val description: String?)

    private suspend fun querySafeBrowsing(context: Context, url: String): ApiScan {
        val apiKey = BuildConfig.SAFE_BROWSING_API_KEY
        if (apiKey.isEmpty() || apiKey == "YOUR_ACTUAL_API_KEY_HERE") {
            Log.w(TAG, "Safe Browsing key missing — failing open (dev mode)")
            return ApiScan(true, null)
        }
        return try {
            SafetyNet.getClient(context).initSafeBrowsing().await()
            val response = SafetyNet.getClient(context).lookupUri(
                url, apiKey,
                SafeBrowsingThreat.TYPE_POTENTIALLY_HARMFUL_APPLICATION,
                SafeBrowsingThreat.TYPE_SOCIAL_ENGINEERING
            ).await()
            val threats = response.detectedThreats
            if (threats.isEmpty()) {
                ApiScan(true, null)
            } else {
                val kinds = threats.joinToString(", ") { describeThreat(it.threatType) }
                ApiScan(false, "Flagged by Google Safe Browsing: $kinds.")
            }
        } catch (e: ApiException) {
            // On an API error we treat the URL as unsafe (fail closed for the browser).
            Log.w(TAG, "Safe Browsing API error ${e.statusCode} — treating as unsafe")
            ApiScan(false, "Could not verify this link — treating it as unsafe.")
        } catch (e: Exception) {
            Log.w(TAG, "Safe Browsing unexpected error — treating as unsafe: ${e.message}")
            ApiScan(false, "Could not verify this link — treating it as unsafe.")
        } finally {
            try { SafetyNet.getClient(context).shutdownSafeBrowsing() } catch (_: Exception) { }
        }
    }

    private fun describeThreat(type: Int): String = when (type) {
        SafeBrowsingThreat.TYPE_SOCIAL_ENGINEERING -> "phishing / social engineering"
        SafeBrowsingThreat.TYPE_POTENTIALLY_HARMFUL_APPLICATION -> "harmful application"
        else -> "known threat"
    }

    private fun loadTrustedDomains(context: Context): Set<String> = try {
        context.assets.open("trusted_top_10k.csv").use { stream ->
            BufferedReader(InputStreamReader(stream))
                .readLines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        }
    } catch (e: Exception) {
        Log.w(TAG, "trusted_top_10k.csv not found — hardcoded list only")
        emptySet()
    }

    private fun isTrustedDomain(domain: String): Boolean =
        hardcodedTrusted.any { domain.equals(it, true) || domain.endsWith(".$it", true) }

    private fun isDomainInTop10k(domain: String, set: Set<String>): Boolean {
        val d = domain.lowercase()
        return set.contains(d) || set.any { d.endsWith(".$it") }
    }

    private fun normalize(raw: String): String {
        val t = raw.trim()
        return if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
    }

    private fun extractDomain(urlStr: String): String = try {
        URI(urlStr).host ?: "unknown"
    } catch (e: Exception) { "unknown" }
}
