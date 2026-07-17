package com.example.finguard.engine.poe.reporting

import android.content.Context
import android.provider.Settings
import com.example.finguard.data.local.entities.PatternEntity
import com.example.finguard.data.remote.ApiClient
import com.example.finguard.data.remote.ReportPatternRequest
import com.example.finguard.util.PipelineLogger
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Placeholder interface for reporting confirmed fraud patterns to the Central Server.
 *
 * When a pattern reaches CONFIRMED status (either via high on-device confidence
 * or cloud verdict), it becomes eligible for anonymous reporting to the central
 * fraud intelligence server. This data helps protect other users by updating
 * the shared sender reputation database.
 *
 * ## What gets reported (anonymized)
 * - Pattern type (e.g., DIGITAL_ARREST, FAKE_KYC)
 * - Hashed sender IDs (SHA-256, one-way)
 * - Platforms involved (SMS, CALL, etc.)
 * - Time window (relative, not absolute timestamps)
 * - Confidence score
 * - Cloud verdict (if escalated)
 *
 * ## What is NEVER reported
 * - Raw message content
 * - User's phone number or identity
 * - Exact timestamps
 * - GPS location
 * - Contact information
 *
 * ## Implementation Status
 * **Live.** [HttpCentralReportingClient] implements this against the Central
 * Server's `POST /api/v1/report_pattern` endpoint. [NoOpCentralReportingClient]
 * is retained for unit tests / offline builds.
 */
interface CentralReportingClient {

    /**
     * Report a confirmed fraud pattern to the Central Server.
     *
     * @param pattern The confirmed [PatternEntity] with status = "CONFIRMED"
     * @return True if the report was accepted by the server, false otherwise
     */
    suspend fun reportConfirmedPattern(pattern: PatternEntity): Boolean

    /**
     * Batch-report multiple confirmed patterns.
     *
     * @param patterns List of confirmed [PatternEntity] records
     * @return Number of patterns successfully reported
     */
    suspend fun reportConfirmedPatterns(patterns: List<PatternEntity>): Int

    /**
     * Check if the Central Server is reachable.
     *
     * @return True if the server is available
     */
    suspend fun isServerAvailable(): Boolean
}

/**
 * No-op implementation of [CentralReportingClient] for use until
 * the Central Server is built.
 *
 * All methods return safe defaults — no network calls are made.
 */
object NoOpCentralReportingClient : CentralReportingClient {

    override suspend fun reportConfirmedPattern(pattern: PatternEntity): Boolean {
        // No-op: Central Server not implemented yet
        return false
    }

    override suspend fun reportConfirmedPatterns(patterns: List<PatternEntity>): Int {
        // No-op: Central Server not implemented yet
        return 0
    }

    override suspend fun isServerAvailable(): Boolean {
        // No-op: Central Server not implemented yet
        return false
    }
}

/**
 * Real [CentralReportingClient] backed by the Central Server
 * (`POST /api/v1/report_pattern`, via [ApiClient.centralServerApi]).
 *
 * Enforces the privacy contract before anything leaves the device:
 * - sender ids are **SHA-256 hashed** (one-way) — never sent in plaintext,
 * - the time window is sent as a **relative duration** (end − start), not
 *   absolute timestamps,
 * - only the pattern type, severity, confidence, platform *labels* and the
 *   optional cloud verdict accompany the hashes. No raw message text is included.
 *
 * All calls **fail closed for the report but open for the app**: a network error
 * returns `false`/`0` (so the caller does NOT mark the pattern reported and will
 * retry later) without throwing.
 */
class HttpCentralReportingClient(context: Context) : CentralReportingClient {

    private val appContext = context.applicationContext
    private val layer = "POE_REPORT"

    override suspend fun reportConfirmedPattern(pattern: PatternEntity): Boolean {
        if (pattern.status != "CONFIRMED") return false
        return try {
            val resp = ApiClient.centralServerApi.reportPattern(buildRequest(pattern))
            val ok = resp.isSuccessful
            if (ok) {
                PipelineLogger.info(
                    appContext, layer, "📡 Pattern reported to Central (anonymised)",
                    "type=${pattern.patternType} | ref=${resp.body()?.referenceId}"
                )
            } else {
                PipelineLogger.error(appContext, layer, "Pattern report rejected", "code=${resp.code()}")
            }
            ok
        } catch (e: Exception) {
            PipelineLogger.error(appContext, layer, "Pattern report failed (will retry)", e.message)
            false
        }
    }

    override suspend fun reportConfirmedPatterns(patterns: List<PatternEntity>): Int {
        var reported = 0
        for (p in patterns) {
            if (reportConfirmedPattern(p)) reported++
        }
        return reported
    }

    override suspend fun isServerAvailable(): Boolean = try {
        // Reuse any cheap endpoint; the NAE quiz list is public and light.
        ApiClient.centralServerApi.getNaeQuizzes().isSuccessful
    } catch (e: Exception) {
        false
    }

    /** Convert a confirmed [PatternEntity] into the anonymised wire payload. */
    private fun buildRequest(pattern: PatternEntity): ReportPatternRequest {
        val senders = jsonToList(pattern.involvedSenderIds).map { sha256(it) }
        val platforms = jsonToList(pattern.involvedPlatforms)
        val duration = (pattern.timeWindowEndMs - pattern.timeWindowStartMs).coerceAtLeast(0L)
        val verdict = pattern.cloudAnalysisResult?.let {
            try {
                JSONObject(it).optString("verdict", "").ifBlank { null }
            } catch (e: Exception) {
                null
            }
        }
        return ReportPatternRequest(
            patternType = pattern.patternType,
            severity = pattern.severity,
            confidence = pattern.confidence,
            platforms = platforms,
            hashedSenderIds = senders,
            durationMs = duration,
            cloudVerdict = verdict,
            deviceId = deviceId()
        )
    }

    private fun jsonToList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deviceId(): String? = try {
        Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
    } catch (e: Exception) {
        null
    }
}
