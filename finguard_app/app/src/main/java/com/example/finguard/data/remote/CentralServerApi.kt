package com.example.finguard.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

data class VerifySenderRequest(
    val senderId: String,          // The phone number, email, or profile handle
    val platform: String?,         // e.g. "TELECOM", "WHATSAPP", "INSTAGRAM"
    val type: String               // e.g. "CALL", "SMS", "SOCIAL_MEDIA", "EMAIL"
)

data class VerifySenderResponse(
    val isFraud: Boolean,          // If the server confirms this is a known fraudster
    val centralSuspiciousId: String?, // UUID from `suspicious_numbers` or `suspicious_profiles` DB
    val reason: String?,
    val riskScore: Int
)

// ── Fraud complaint filing (used by the chatbot assistant) ──────────────────
// NOTE: the backend for this is a PLACEHOLDER (see ComplaintService). The DTOs
// here document the intended request/response shape for when the Central Server
// complaint endpoint goes live.

data class FileComplaintRequest(
    val victimName: String?,
    val contactNumber: String?,        // user's own number for follow-up
    val incidentType: String?,         // e.g. "UNAUTHORIZED_DEBIT", "PHISHING_LINK", "DIGITAL_ARREST"
    val amountInr: String?,
    val scammerIdentifier: String?,    // scammer phone / UPI id / link / website
    val channel: String?,              // "SMS", "WHATSAPP", "CALL", "UPI_APP", "WEBSITE", "OTHER"
    val incidentDatetime: String?,     // approximate date/time as told by the user
    val accountLast4: String?,         // ONLY last 4 digits — never full account/card
    val description: String?,          // short free-text summary
    val englishSummary: String?,       // canonical English understanding from the LLM
    val deviceId: String?
)

data class FileComplaintResponse(
    val complaintId: String,           // reference number returned to the user
    val status: String,                // "RECEIVED", "QUEUED", etc.
    val message: String?
)

// ── Community entity report (chatbot "report this number / link") ────────────
// Backs ComplaintService.reportEntity. The server classifies the identifier and
// upserts it into the matching suspicious_* list (the same lists verify_identity
// reads), so a reported scammer is caught on the next ASE Layer-3 lookup.

data class ReportEntityRequest(
    val identifier: String,            // scammer phone / UPI id / email / link / profile
    val channel: String?,              // "SMS", "CALL", "WHATSAPP", "EMAIL", "WEBSITE", "UPI_APP", "OTHER"
    val category: String?,             // optional scam category hint
    val deviceId: String?              // stable per-install id (kept server-side in metadata only)
)

data class ReportEntityResponse(
    val referenceId: String,
    val listed: Boolean,
    val table: String?,                // which suspicious_* list it landed in
    val reportCount: Int?,
    val message: String?
)

// ── POE pattern report (anonymised confirmed-campaign feedback) ──────────────
// Backs CentralReportingClient. NO raw text, NO plaintext phone/email, NO absolute
// timestamps — sender ids are SHA-256 hashed and the time window is relative.

data class ReportPatternRequest(
    val patternType: String,           // e.g. "DIGITAL_ARREST"
    val severity: String,              // "LOW" | "MEDIUM" | "HIGH" | "CRITICAL"
    val confidence: Float,             // 0.0 – 1.0
    val platforms: List<String>,       // ["CALL", "SMS", ...]
    val hashedSenderIds: List<String>, // SHA-256 hex, one-way
    val durationMs: Long,              // relative span of the campaign (end - start)
    val cloudVerdict: String?,         // "FRAUD" | "SAFE" | "UNCERTAIN" | null
    val deviceId: String?
)

data class ReportPatternResponse(
    val referenceId: String,
    val status: String
)

// ── NAE awareness quizzes (Learn Center) ────────────────────────────────────
// Public app-facing endpoint; the server returns active questions in the app's
// Mcq shape with a 0-based correctOptionIndex (converted from the DB's 1-based).

data class NaeQuizDto(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val category: String?,
    val difficulty: String?
)

interface CentralServerApi {
    @POST("v1/verify_identity")
    suspend fun verifySender(@Body request: VerifySenderRequest): Response<VerifySenderResponse>

    /** Fetch active awareness quizzes for the Learn Center (NAE). */
    @GET("v1/nae/quizzes")
    suspend fun getNaeQuizzes(): Response<List<NaeQuizDto>>

    /** File a fraud complaint on the Central Server (-> frauds_described). */
    @POST("v1/complaints")
    suspend fun fileComplaint(@Body request: FileComplaintRequest): Response<FileComplaintResponse>

    /** Report a scammer identifier to the community fraud lists (-> suspicious_*). */
    @POST("v1/report_entity")
    suspend fun reportEntity(@Body request: ReportEntityRequest): Response<ReportEntityResponse>

    /** Report an anonymised confirmed POE pattern (-> frauds_described). */
    @POST("v1/report_pattern")
    suspend fun reportPattern(@Body request: ReportPatternRequest): Response<ReportPatternResponse>
}
