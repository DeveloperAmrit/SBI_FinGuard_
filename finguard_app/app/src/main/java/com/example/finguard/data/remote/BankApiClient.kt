package com.example.finguard.data.remote

import com.example.finguard.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Retrofit client for the FinGuard **Bank** service (`bank/`).
 *
 * Base URL comes from `BuildConfig.BANK_BASE_URL` (injected from
 * `local.properties`). In debug it defaults to the emulator host alias
 * `http://10.0.2.2:4000/` (the bank dev server runs on port 4000); on a physical
 * device set `BANK_BASE_URL` to your machine's LAN IP or the deployed URL.
 *
 * Short timeouts: the DAL lock is best-effort and must **fail open** — we never
 * want a slow bank call to hold up device-side protection (mirrors the app-wide
 * "fail open on network" invariant).
 */
object BankApiClient {

    private val logging = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
        else HttpLoggingInterceptor.Level.NONE
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(logging)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.BANK_BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .client(client)
        .build()

    val bankApi: BankApi by lazy { retrofit.create(BankApi::class.java) }

    /** The shared DAL service key sent as the `X-Service-Key` header. */
    val serviceKey: String get() = BuildConfig.DAL_SERVICE_KEY
}
