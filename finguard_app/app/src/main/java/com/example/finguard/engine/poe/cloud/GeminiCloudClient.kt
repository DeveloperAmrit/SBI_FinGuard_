package com.example.finguard.engine.poe.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.finguard.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * REST client for Gemini 2.0 Flash-Lite API.
 *
 * Sends anonymized evidence prompts and receives structured JSON verdicts.
 *
 * ## API Endpoint
 * ```
 * POST https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash-lite:generateContent
 * ```
 *
 * ## Auth
 * API key passed as query parameter: `?key=<API_KEY>`
 * Key is stored in `local.properties` → `BuildConfig.GEMINI_API_KEY`
 *
 * ## Cost
 * - Input: ~200 tokens per prompt (anonymized signals only)
 * - At 100 escalations/day = ~$0.002/day at Gemini Flash-Lite pricing
 *
 * ## Timeout
 * 10 seconds — if the API doesn't respond, we skip and retry later.
 */
object GeminiCloudClient {

    private const val TAG = "GeminiCloudClient"
    private const val API_TIMEOUT_MS = 10_000L

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    private const val MODEL = "gemini-2.0-flash-lite"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * Send an anonymized prompt to Gemini Flash-Lite and return the parsed verdict.
     *
     * @param context Android context (for connectivity check)
     * @param prompt The anonymized evidence prompt from [EvidenceBundler]
     * @return JSON object with {verdict, reasoning, adjusted_confidence}, or null on failure
     */
    suspend fun analyze(context: Context, prompt: String): JSONObject? {
        // Check connectivity first
        if (!isNetworkAvailable(context)) {
            Log.d(TAG, "No network — skipping cloud analysis")
            return null
        }

        val apiKey = getApiKey()
        if (apiKey.isBlank()) {
            Log.w(TAG, "GEMINI_API_KEY not configured — skipping cloud analysis")
            return null
        }

        return withTimeoutOrNull(API_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                callGeminiApi(prompt, apiKey)
            }
        }
    }

    /**
     * Make the actual HTTP request to Gemini Flash-Lite.
     */
    private fun callGeminiApi(prompt: String, apiKey: String): JSONObject? {
        return try {
            val url = "$BASE_URL/$MODEL:generateContent?key=$apiKey"

            // Build request body
            val requestBody = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().apply {
                                put("text", prompt)
                            })
                        })
                    })
                })
                // Request JSON output
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)  // Low temperature for consistent verdicts
                    put("maxOutputTokens", 150)
                    put("responseMimeType", "application/json")
                })
            }

            val request = Request.Builder()
                .url(url)
                .post(requestBody.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                Log.w(TAG, "Gemini API returned ${response.code}: ${response.message}")
                return null
            }

            val responseBody = response.body?.string() ?: return null
            parseGeminiResponse(responseBody)

        } catch (e: Exception) {
            Log.w(TAG, "Gemini API call failed: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    /**
     * Parse the Gemini API response to extract the verdict JSON.
     *
     * Response format:
     * ```json
     * {
     *   "candidates": [{
     *     "content": {
     *       "parts": [{
     *         "text": "{\"verdict\": \"FRAUD\", \"reasoning\": \"...\", \"adjusted_confidence\": 0.82}"
     *       }]
     *     }
     *   }]
     * }
     * ```
     */
    private fun parseGeminiResponse(responseBody: String): JSONObject? {
        return try {
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null

            val content = candidates.getJSONObject(0)
                .optJSONObject("content") ?: return null
            val parts = content.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null

            val text = parts.getJSONObject(0).optString("text", "") 

            // Extract JSON from the text (may have markdown fences)
            val jsonStart = text.indexOf('{')
            val jsonEnd = text.lastIndexOf('}')
            if (jsonStart == -1 || jsonEnd == -1 || jsonEnd <= jsonStart) return null

            val jsonString = text.substring(jsonStart, jsonEnd + 1)
            val verdict = JSONObject(jsonString)

            // Validate expected fields
            if (!verdict.has("verdict")) return null

            Log.d(TAG, "Gemini verdict: ${verdict.optString("verdict")} | " +
                    "confidence: ${verdict.optDouble("adjusted_confidence", -1.0)}")

            verdict
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse Gemini response: ${e.message}")
            null
        }
    }

    /**
     * Get the Gemini API key from BuildConfig.
     */
    private fun getApiKey(): String {
        return try {
            val field = BuildConfig::class.java.getField("GEMINI_API_KEY")
            field.get(null) as? String ?: ""
        } catch (e: NoSuchFieldException) {
            Log.d(TAG, "GEMINI_API_KEY not found in BuildConfig")
            ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Check if the device has internet connectivity.
     */
    private fun isNetworkAvailable(context: Context): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
               capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}
