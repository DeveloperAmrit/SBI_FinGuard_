package com.example.finguard.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

data class VerifyNumberRequest(
    val senderNumber: String,
    val messageContent: String? = null
)

data class VerifyNumberResponse(
    val isSuspicious: Boolean,
    val reputationScore: Int,
    val remarks: String?
)

interface CentralServerApi {
    @POST("v1/verify_sender")
    suspend fun verifySender(@Body request: VerifyNumberRequest): Response<VerifyNumberResponse>
}

