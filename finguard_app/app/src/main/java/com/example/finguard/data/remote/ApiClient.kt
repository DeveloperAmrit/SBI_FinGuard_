package com.example.finguard.data.remote

import com.example.finguard.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object ApiClient {
    /**
     * Base URL for the Central Server REST API (note the trailing `/api/` — the
     * endpoint paths in [CentralServerApi] are relative to it, e.g.
     * `v1/complaints` -> `.../api/v1/complaints`).
     *
     * In debug builds we hit a locally-run backend. `10.0.2.2` is the Android
     * emulator's alias for the host machine's `localhost`; on a physical device
     * replace it with your machine's LAN IP. Set [PROD_BASE_URL] before shipping.
     */
    private const val PROD_BASE_URL = "https://api.finguard-central.example.com/api/"

    // Debug base URL is configurable via local.properties (CENTRAL_BASE_URL) so a
    // physical demo phone can point at the laptop's LAN IP instead of the emulator
    // host alias 10.0.2.2. Defaults to the emulator alias.
    private val BASE_URL = if (BuildConfig.DEBUG) BuildConfig.CENTRAL_BASE_URL else PROD_BASE_URL

    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BODY
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(logging)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .client(client)
        .build()

    val centralServerApi: CentralServerApi by lazy {
        retrofit.create(CentralServerApi::class.java)
    }
}

