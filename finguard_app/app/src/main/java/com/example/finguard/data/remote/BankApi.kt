package com.example.finguard.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

// ── App login (account number → OTP) ────────────────────────────────────────
// These are public (no service key): the FinGuard app logs the user in against
// the bank, which sends an OTP to the account's registered mobile number.

/**
 * Retrofit interface for the FinGuard **Bank** service (the `bank/` Next.js app),
 * specifically the DAL service-lock endpoints. These are separate from the
 * Central Server ([CentralServerApi]).
 *
 * The DAL endpoints are service-to-service and require the shared
 * `X-Service-Key` header (`BuildConfig.DAL_SERVICE_KEY`). See
 * `bank/README.md` → "How FinGuard integrates".
 */
interface BankApi {

    /** Step 1: request an OTP to the account's registered mobile. */
    @POST("api/auth/request-otp")
    suspend fun requestOtp(
        @Body request: RequestOtpRequest
    ): Response<DalEnvelope<RequestOtpData>>

    /** Step 2: verify the OTP and receive the session token. */
    @POST("api/auth/verify-otp")
    suspend fun verifyOtp(
        @Body request: VerifyOtpRequest
    ): Response<DalEnvelope<VerifyOtpData>>

    /** Freeze bank services on a fraud signal. */
    @POST("api/dal/lock")
    suspend fun lock(
        @Header("X-Service-Key") serviceKey: String,
        @Body request: DalLockRequest
    ): Response<DalEnvelope<DalLockData>>

    /** Release all service locks once the threat is cleared. */
    @POST("api/dal/unlock")
    suspend fun unlock(
        @Header("X-Service-Key") serviceKey: String,
        @Body request: DalUnlockRequest
    ): Response<DalEnvelope<DalLockData>>

    /** Read the true lock state (reveals stealth locks; DAL-key authed). */
    @GET("api/dal/status")
    suspend fun status(
        @Header("X-Service-Key") serviceKey: String,
        @Query("accountNumber") accountNumber: String
    ): Response<DalEnvelope<DalStatusData>>
}

// ── Auth DTOs ───────────────────────────────────────────────────────────────

data class RequestOtpRequest(val accountNumber: String)

data class RequestOtpData(
    val sent: Boolean?,
    val provider: String?,
    val maskedMobile: String?,
    val expiresInSeconds: Int?,
    // Present only when the bank runs the mock OTP provider with OTP_EXPOSE_DEV=true.
    val devCode: String?
)

data class VerifyOtpRequest(val accountNumber: String, val otp: String)

data class VerifyOtpData(
    val token: String?,
    val tokenType: String?,
    val account: BankAccountDto?,
    val user: BankUserDto?
)

data class BankAccountDto(
    val accountNumber: String?,
    val ifsc: String?,
    val accountType: String?,
    val balance: Double?,
    val status: String?,
    val lockedServices: List<String>?
)

data class BankUserDto(
    val id: String?,
    val fullName: String?,
    val mobileNumber: String?
)

// ── DAL request DTOs ────────────────────────────────────────────────────────

data class DalLockRequest(
    val accountNumber: String,
    /** subset of ["UPI","NETBANKING","CARD","IMPS","ATM"] or ["ALL"]. */
    val services: List<String> = listOf("ALL"),
    /** ASE | POE | CHATBOT | ADMIN | USER */
    val source: String,
    /** e.g. DIGITAL_ARREST, SCREEN_SHARING (drives HARD vs STEALTH default). */
    val signalType: String? = null,
    val reason: String? = null,
    /** "HARD" (visible Protection Mode) or "STEALTH" (fake network outage). */
    val mode: String? = null,
    /** Auto-release after N hours. Stealth defaults to 24 server-side. */
    val durationHours: Int? = null
)

data class DalUnlockRequest(
    val accountNumber: String,
    val source: String,
    val reason: String? = null
)

// ── Response DTOs ───────────────────────────────────────────────────────────

/** All bank responses are `{ ok, data }` or `{ ok:false, error }`. */
data class DalEnvelope<T>(
    val ok: Boolean,
    val data: T?,
    val error: DalError?
)

data class DalError(val code: String?, val message: String?)

data class DalLockData(
    val accountNumber: String?,
    val status: String?,
    val lockedServices: List<String>?,
    val mode: String?,
    val expiresAt: String?,
    val recommendedAppLocks: List<String>?
)

data class DalStatusData(
    val accountNumber: String?,
    val status: String?,
    val lockedServices: List<String>?,
    val lockMode: String?,
    val lockExpiresAt: String?,
    val locked: Boolean?
)
