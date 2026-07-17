package com.example.finguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.local.entities.SafeBrowsingCacheEntity
import com.example.finguard.BuildConfig
import com.example.finguard.util.ConnectivityHelper
import com.example.finguard.util.PipelineLogger
import com.example.finguard.util.PipelineScheduler
import com.example.finguard.util.UrlSanitizer
import com.google.android.gms.safetynet.SafetyNet
import com.google.android.gms.safetynet.SafeBrowsingThreat
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.tasks.await
import java.io.BufferedReader
import java.io.InputStreamReader

class UrlScannerWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val hardcodedTrusted = listOf(
        "google.com", "apple.com", "microsoft.com", "amazon.com", "github.com",
        "sbi.co.in", "onlinesbi.sbi", "rbi.org.in", "npci.org.in", "paytm.com",
        "phonepe.com", "gpay.app", "ybl.co.in"
    )

    override suspend fun doWork(): Result {
        val isOnline = ConnectivityHelper.isOnline(applicationContext)
        PipelineLogger.info(applicationContext, PipelineLogger.L4,
            "Worker started — scanning extracted URLs", "network=$isOnline")

        val db     = AppDatabase.getDatabase(applicationContext)
        val dao    = db.communicationDao()
        val urlDao = db.urlDao()
        val top10kSet = loadTrustedDomains(applicationContext)

        if (isOnline) {
            try {
                SafetyNet.getClient(applicationContext).initSafeBrowsing().await()
            } catch (e: Exception) {
                PipelineLogger.warn(applicationContext, PipelineLogger.L4,
                    "Safe Browsing init failed — cache+local only", e.message)
            }
        }

        return try {
            val processedMessageIds = mutableSetOf<String>()
            var totalProcessed = 0

            while (true) {
                val batch = urlDao.getPendingUrlsBatch()
                if (batch.isEmpty()) break

                for (urlEntity in batch) {
                    // Scan the FULL URL (path included), with PII stripped, so a
                    // malicious path on a "trusted" shared-hosting domain is caught.
                    val scanUrl = UrlSanitizer.sanitizeForScan(urlEntity.url)

                    // ── Step 1+2: Trusted-domain fast path — BARE DOMAINS ONLY ──
                    // e.g. https://sbi.co.in is whitelisted, but a link with any path
                    // (https://x.appspot.com/s/malware.html) is always fully scanned.
                    if (UrlSanitizer.isBareDomain(urlEntity.url) &&
                        (isTrustedDomain(urlEntity.domain) || isDomainInTop10k(urlEntity.domain, top10kSet))) {
                        urlDao.updateUrl(urlEntity.copy(scanStatus = "WHITELISTED"))
                        processedMessageIds.add(urlEntity.messageId)
                        PipelineLogger.debug(applicationContext, PipelineLogger.L4,
                            "✓ WHITELISTED (trusted bare domain)", "domain=${urlEntity.domain}")
                        totalProcessed++
                        continue
                    }

                    // ── Step 3: Local Safe Browsing cache (keyed by PII-free URL) ──
                    val cachedResult = checkSafeBrowsingCache(urlDao, scanUrl)
                    if (cachedResult != null) {
                        val status = if (cachedResult) "WHITELISTED" else "MALICIOUS"
                        urlDao.updateUrl(urlEntity.copy(scanStatus = status))
                        if (!cachedResult) {
                            shortCircuitParentToFraud(dao, urlEntity.messageId)
                            PipelineLogger.error(applicationContext, PipelineLogger.L4,
                                "🚨 MALICIOUS URL (cache hit)", "url=$scanUrl")
                        } else {
                            processedMessageIds.add(urlEntity.messageId)
                            PipelineLogger.debug(applicationContext, PipelineLogger.L4,
                                "✓ WHITELISTED (cache hit)", "url=$scanUrl")
                        }
                        totalProcessed++
                        continue
                    }

                    // ── Step 4: Google Safe Browsing API (online only) ────────
                    if (!isOnline) {
                        urlDao.updateUrl(urlEntity.copy(scanStatus = "SCAN_SKIPPED_OFFLINE"))
                        processedMessageIds.add(urlEntity.messageId)
                        PipelineLogger.warn(applicationContext, PipelineLogger.L4,
                            "📡 SCAN_SKIPPED_OFFLINE — pipeline advancing", "url=$scanUrl")
                        totalProcessed++
                        continue
                    }

                    PipelineLogger.debug(applicationContext, PipelineLogger.L4,
                        "Querying Google Safe Browsing API...", "url=$scanUrl")
                    val isSafe = checkGoogleSafeBrowsingApi(applicationContext, scanUrl)
                    urlDao.insertSafeBrowsingCache(
                        SafeBrowsingCacheEntity(
                            url       = scanUrl,
                            isSafe    = isSafe,
                            timestamp = System.currentTimeMillis()
                        )
                    )

                    if (!isSafe) {
                        urlDao.updateUrl(urlEntity.copy(scanStatus = "MALICIOUS"))
                        shortCircuitParentToFraud(dao, urlEntity.messageId)
                        PipelineLogger.error(applicationContext, PipelineLogger.L4,
                            "🚨 MALICIOUS URL (Safe Browsing API)", "url=$scanUrl")
                    } else {
                        urlDao.updateUrl(urlEntity.copy(scanStatus = "WHITELISTED"))
                        processedMessageIds.add(urlEntity.messageId)
                        PipelineLogger.debug(applicationContext, PipelineLogger.L4,
                            "✓ WHITELISTED (Safe Browsing API)", "url=$scanUrl")
                    }
                    totalProcessed++
                }
            }

            // Advance non-halted parent messages to URL_SCANNED
            for (messageId in processedMessageIds) {
                val message = dao.getCommunicationById(messageId) ?: continue
                if (message.processingStatus != "HALTED_FRAUD") {
                    dao.updateCommunication(message.copy(processingStatus = "URL_SCANNED"))
                }
            }

            if (isOnline) shutdownSafeBrowsing()

            PipelineLogger.info(applicationContext, PipelineLogger.L4,
                "Done — URLs scanned: $totalProcessed → chaining to Layers 5+6")
            PipelineScheduler.enqueueLayer5And6(applicationContext)

            Result.success()
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, PipelineLogger.L4,
                "Crash — retrying with backoff", e.message)
            if (isOnline) shutdownSafeBrowsing()
            Result.retry()
        }
    }

    private suspend fun shortCircuitParentToFraud(
        dao: com.example.finguard.data.local.dao.CommunicationDao, messageId: String
    ) {
        val parent = dao.getCommunicationById(messageId) ?: return
        if (parent.processingStatus != "HALTED_FRAUD") {
            dao.updateCommunication(
                parent.copy(isFraud = true, finalClassification = "FRAUD", processingStatus = "HALTED_FRAUD")
            )
            com.example.finguard.util.FraudNotifier.notify(
                applicationContext, parent.type, parent.senderId, "FRAUD",
                "This message contains a malicious link"
            )
        }
    }

    private fun loadTrustedDomains(context: Context): Set<String> {
        return try {
            context.assets.open("trusted_top_10k.csv").use { stream ->
                BufferedReader(InputStreamReader(stream))
                    .readLines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
            }
        } catch (e: Exception) {
            PipelineLogger.warn(applicationContext, PipelineLogger.L4, "trusted_top_10k.csv not found — using hardcoded list only")
            emptySet()
        }
    }

    private fun isDomainInTop10k(domain: String, top10kSet: Set<String>): Boolean {
        val d = domain.lowercase()
        return top10kSet.contains(d) || top10kSet.any { d.endsWith(".$it") }
    }

    private suspend fun checkSafeBrowsingCache(
        urlDao: com.example.finguard.data.local.dao.UrlDao, url: String
    ): Boolean? {
        val cache = urlDao.getSafeBrowsingCache(url) ?: return null
        if (System.currentTimeMillis() - cache.timestamp > 604_800_000L) return null
        return cache.isSafe
    }

    private suspend fun checkGoogleSafeBrowsingApi(context: Context, url: String): Boolean {
        return try {
            val apiKey = BuildConfig.SAFE_BROWSING_API_KEY
            if (apiKey.isEmpty() || apiKey == "YOUR_ACTUAL_API_KEY_HERE") {
                PipelineLogger.warn(applicationContext, PipelineLogger.L4,
                    "Safe Browsing API key missing — failing open (dev mode)")
                return true
            }
            val response = SafetyNet.getClient(context).lookupUri(
                url, apiKey,
                SafeBrowsingThreat.TYPE_POTENTIALLY_HARMFUL_APPLICATION,
                SafeBrowsingThreat.TYPE_SOCIAL_ENGINEERING
            ).await()
            response.detectedThreats.isEmpty()
        } catch (e: ApiException) {
            PipelineLogger.warn(applicationContext, PipelineLogger.L4,
                "Safe Browsing API error ${e.statusCode} — treating as unsafe")
            false
        } catch (e: Exception) {
            PipelineLogger.warn(applicationContext, PipelineLogger.L4,
                "Safe Browsing unexpected error — treating as unsafe", e.message)
            false
        }
    }

    private fun shutdownSafeBrowsing() {
        try { SafetyNet.getClient(applicationContext).shutdownSafeBrowsing() }
        catch (e: Exception) { /* ignore */ }
    }

    private fun isTrustedDomain(domain: String): Boolean {
        return hardcodedTrusted.any { trusted ->
            domain.equals(trusted, ignoreCase = true) || domain.endsWith(".$trusted", ignoreCase = true)
        }
    }
}
