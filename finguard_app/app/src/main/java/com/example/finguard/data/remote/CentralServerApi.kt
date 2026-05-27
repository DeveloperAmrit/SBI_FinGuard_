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

interface CentralServerApi {
    @POST("v1/verify_identity")
    suspend fun verifySender(@Body request: VerifySenderRequest): Response<VerifySenderResponse>
}
