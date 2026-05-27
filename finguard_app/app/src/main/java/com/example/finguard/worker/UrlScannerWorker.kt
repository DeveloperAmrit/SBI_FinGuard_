package com.example.finguard.worker

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.UrlEntity
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.BuildConfig
import com.google.android.gms.safetynet.SafetyNet
import com.google.android.gms.safetynet.SafeBrowsingThreat
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import java.io.BufferedReader
import java.io.InputStreamReader

class UrlScannerWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    // A static list of trusted domains. In a real app, this should be dynamically updated.
    private val trustedDomains = listOf(
        "google.com",
        "apple.com",
        "microsoft.com",
        "amazon.com",
        "github.com"
    )

    override suspend fun doWork(): Result {
        Log.d("UrlScannerWorker", "Worker started. Looking for PENDING URLs.")
        val db = AppDatabase.getDatabase(applicationContext)
        val dao = db.communicationDao()

        // Cache the top 10k trusted domains from CSV in memory
        val trustedDomainsSet = loadTrustedDomains(applicationContext)

        // Initialize Google Safe Browsing
        try {
            SafetyNet.getClient(applicationContext).initSafeBrowsing().await()
        } catch (e: Exception) {
            Log.e("UrlScannerWorker", "Failed to init Safe Browsing", e)
        }

        try {
            val pendingUrls = dao.getPendingUrlsBatch()
            if (pendingUrls.isEmpty()) {
                Log.d("UrlScannerWorker", "No PENDING URLs found.")
                shutdownSafeBrowsing()
                return Result.success()
            }

            for (urlEntity in pendingUrls) {
                // PART 1: Check Trusted Domain Whitelist (including CSV)
                if (isTrustedDomain(urlEntity.domain) || isDomainInTop10k(urlEntity.domain, trustedDomainsSet)) {
                    Log.d("UrlScannerWorker", "URL ${urlEntity.url} is trusted locally. Whitelisting.")
                    dao.updateUrl(urlEntity.copy(scanStatus = "WHITELISTED", isFilterSafe = true, isUrlSafe = true))
                    continue
                }

                // PART 2 & 3: Check Google Safe Browsing (Cache -> API)
                var isSafeByGoogle = checkSafeBrowsingCache(dao, urlEntity.url)
                if (isSafeByGoogle == null) {
                    isSafeByGoogle = checkGoogleSafeBrowsingApi(applicationContext, urlEntity.url)
                    // Save to local cache
                    dao.insertSafeBrowsingCache(
                        SafeBrowsingCacheEntity(
                            url = urlEntity.url,
                            isSafe = isSafeByGoogle,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }

                // Update isFilterSafe based on API response
                if (!isSafeByGoogle) {
                    Log.w("UrlScannerWorker", "URL ${urlEntity.url} flagged UNSAFE by Google Safe Browsing.")
                    dao.updateUrl(urlEntity.copy(isFilterSafe = false))
                } else {
                    Log.d("UrlScannerWorker", "URL ${urlEntity.url} passed Google Safe Browsing.")
                    dao.updateUrl(urlEntity.copy(isFilterSafe = true))
                }

                // If filter marked unsafe -> Virtual Browser Scan
                if (!isSafeByGoogle) {
                    Log.d("UrlScannerWorker", "Scanning untrusted/unsafe URL in Virtual Browser: ${urlEntity.url}")
                    val isMalicious = scanUrlInVirtualBrowser(urlEntity.url)

                    if (isMalicious) {
                        Log.d("UrlScannerWorker", "URL ${urlEntity.url} flagged as MALICIOUS by Sandbox.")
                        
                        // Update URL record
                        dao.updateUrl(urlEntity.copy(scanStatus = "MALICIOUS", isUrlSafe = false))

                        // Short-Circuit the main message to FRAUD!
                        val parentMessage = dao.getCommunicationById(urlEntity.messageId)
                        if (parentMessage != null) {
                            val haltedMessage = parentMessage.copy(
                                isFraud = true,
                                processingStatus = "HALTED_FRAUD"
                            )
                            dao.updateCommunication(haltedMessage)
                            Log.e("UrlScannerWorker", "Parent Message ${parentMessage.id} HALTED due to MALICIOUS URL!")
                        }
                    } else {
                        Log.d("UrlScannerWorker", "URL ${urlEntity.url} scanned and marked SAFE by Sandbox.")
                        dao.updateUrl(urlEntity.copy(scanStatus = "SCANNED_SAFE", isUrlSafe = true))
                    }
                } else {
                    // Filter showed it as safe, no need to virtual scan according to prompt
                    dao.updateUrl(urlEntity.copy(scanStatus = "SCANNED_SAFE", isUrlSafe = true))
                }
            }

            shutdownSafeBrowsing()
            return Result.success()

        } catch (e: Exception) {
            Log.e("UrlScannerWorker", "Error processing URLs", e)
            shutdownSafeBrowsing()
            return Result.retry()
        }
    }

    private fun loadTrustedDomains(context: Context): Set<String> {
        val domains = mutableSetOf<String>()
        try {
            val inputStream = context.assets.open("trusted_top_10k.csv")
            val reader = BufferedReader(InputStreamReader(inputStream))
            reader.forEachLine { line ->
                val domain = line.trim().lowercase()
                if (domain.isNotEmpty()) {
                    domains.add(domain)
                }
            }
            reader.close()
        } catch (e: Exception) {
            Log.e("UrlScannerWorker", "Failed to load trusted domains CSV", e)
        }
        return domains
    }

    private fun isDomainInTop10k(domain: String, top10kSet: Set<String>): Boolean {
        val lowerDomain = domain.lowercase()
        // Exact match or subdomain match (e.g. www.google.com ends with .google.com)
        if (top10kSet.contains(lowerDomain)) return true
        
        return top10kSet.any { topDomain ->
            lowerDomain.endsWith(".$topDomain")
        }
    }

    private suspend fun checkSafeBrowsingCache(dao: com.example.finguard.data.local.dao.CommunicationDao, url: String): Boolean? {
        val cache = dao.getSafeBrowsingCache(url) ?: return null
        
        // Let's use a 7-day TTL for the cache (7 * 24 * 60 * 60 * 1000 = 604800000ms)
        val cacheAge = System.currentTimeMillis() - cache.timestamp
        if (cacheAge > 604800000) {
            return null // Expired
        }
        return cache.isSafe
    }

    private suspend fun checkGoogleSafeBrowsingApi(context: Context, url: String): Boolean {
        return try {
            val apiKey = BuildConfig.SAFE_BROWSING_API_KEY
            if (apiKey.isEmpty() || apiKey == "YOUR_ACTUAL_API_KEY_HERE") {
                Log.w("UrlScannerWorker", "Safe Browsing API Key missing! Failing open for development.")
                return true 
            }

            val response = SafetyNet.getClient(context).lookupUri(
                url,
                apiKey,
                SafeBrowsingThreat.TYPE_POTENTIALLY_HARMFUL_APPLICATION,
                SafeBrowsingThreat.TYPE_SOCIAL_ENGINEERING
            ).await()
            
            response.detectedThreats.isEmpty() // true if safe, false if threat found
        } catch (e: ApiException) {
            Log.e("UrlScannerWorker", "Safe Browsing API Error: ${e.statusCode}")
            // Fail open (assume safe) or fail closed? Usually fail closed if critical, 
            // but to avoid blocking standard features, let's treat API failure as 'false' (unsafe) 
            // so it falls back to the Virtual Browser scan.
            false
        } catch (e: Exception) {
            Log.e("UrlScannerWorker", "Unexpected error in Safe Browsing API", e)
            false
        }
    }

    private fun shutdownSafeBrowsing() {
        try {
            SafetyNet.getClient(applicationContext).shutdownSafeBrowsing()
        } catch (e: Exception) {
            Log.e("UrlScannerWorker", "Error shutting down Safe Browsing", e)
        }
    }

    private fun isTrustedDomain(domain: String): Boolean {
        return trustedDomains.any { trusted ->
            domain.equals(trusted, ignoreCase = true) || domain.endsWith(".$trusted", ignoreCase = true)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun scanUrlInVirtualBrowser(url: String): Boolean = withContext(Dispatchers.Main) {
        suspendCoroutine { continuation ->
            val context = applicationContext
            val webView = WebView(context)
            webView.settings.javaScriptEnabled = true
            
            // To prevent actual attacks, disable local file access
            webView.settings.allowFileAccess = false
            webView.settings.allowContentAccess = false
            
            var resultResumed = false
            
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!resultResumed) {
                        resultResumed = true
                        
                        // Example Sandbox logic: Search the rendered DOM for scam characteristics.
                        // For a pure implementation, you would execute JS to dump the DOM and parse it.
                        // Here we simulate a basic check:
                        view?.evaluateJavascript(
                            "(function() { return document.body.innerText.includes('AnyDesk') || document.body.innerText.includes('APK'); })();"
                        ) { value ->
                            val detectedMalice = value == "true"
                            webView.destroy()
                            continuation.resume(detectedMalice)
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    // If the connection drops or it's an invalid domain, we assume it's safe (dead link)
                    if (!resultResumed) {
                        resultResumed = true
                        webView.destroy()
                        continuation.resume(false)
                    }
                }
            }

            try {
                webView.loadUrl(url)
            } catch (e: Exception) {
                if (!resultResumed) {
                    resultResumed = true
                    webView.destroy()
                    continuation.resume(false)
                }
            }
        }
    }
}
