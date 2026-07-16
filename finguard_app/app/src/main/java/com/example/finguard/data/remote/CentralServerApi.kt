package com.example.finguard.data.remote

import retrofit2.Response
import retrofit2.http.Body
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

interface CentralServerApi {
    @POST("v1/verify_identity")
    suspend fun verifySender(@Body request: VerifySenderRequest): Response<VerifySenderResponse>

    /** Placeholder endpoint — file a fraud complaint on the Central Server. */
    @POST("v1/complaints")
    suspend fun fileComplaint(@Body request: FileComplaintRequest): Response<FileComplaintResponse>
}
