package com.example.finguard.data.repository.learn

import android.util.Log
import com.example.finguard.BuildConfig
import com.example.finguard.data.remote.ApiClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Mcq(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctOptionIndex: Int
)

data class ShortVideo(
    val id: String,
    val title: String,
    val youtubeVideoId: String
)

class LearnRepository {

    /**
     * Fetch awareness quizzes from the Central Server (NAE). Falls back to a
     * small bundled set when offline / the server is unreachable, so the Learn
     * Center always has content. The Learn screen skips already-answered ids.
     */
    suspend fun fetchMcqs(): List<Mcq> {
        return try {
            val resp = ApiClient.centralServerApi.getNaeQuizzes()
            val body = resp.body()
            if (resp.isSuccessful && !body.isNullOrEmpty()) {
                body.map { dto ->
                    Mcq(
                        id = dto.id,
                        question = dto.question,
                        options = dto.options,
                        correctOptionIndex = dto.correctOptionIndex
                    )
                }
            } else {
                Log.w("LearnRepository", "Quiz fetch empty/failed (${resp.code()}) — using fallback")
                fallbackMcqs()
            }
        } catch (e: Exception) {
            Log.w("LearnRepository", "Quiz fetch error — using fallback: ${e.message}")
            fallbackMcqs()
        }
    }

    // Bundled offline fallback quizzes.
    private fun fallbackMcqs(): List<Mcq> {
        return listOf(
            Mcq(
                id = "mcq_1",
                question = "You receive an SMS claiming your bank account will be blocked unless you update your KYC via a provided link. What should you do?",
                options = listOf(
                    "Click the link and quickly update KYC to avoid blocking",
                    "Forward the SMS to friends to warn them",
                    "Ignore the SMS and check your account status through the official banking app",
                    "Reply to the SMS asking for more details"
                ),
                correctOptionIndex = 2
            ),
            Mcq(
                id = "mcq_2",
                question = "Which of the following is a strong indicator of a phishing email?",
                options = listOf(
                    "The email addresses you by your full name",
                    "It creates a false sense of urgency and asks for sensitive info",
                    "It comes from a well-known company like Google or Amazon",
                    "It has a professional logo and design"
                ),
                correctOptionIndex = 1
            ),
            Mcq(
                id = "mcq_3",
                question = "A caller claims to be from tech support and says your computer is infected with a virus. They ask you to download software to fix it. This is an example of:",
                options = listOf(
                    "A legitimate tech support call",
                    "Vishing (Voice Phishing)",
                    "A routine security check",
                    "Smishing (SMS Phishing)"
                ),
                correctOptionIndex = 1
            ),
            Mcq(
                id = "mcq_4",
                question = "What does the 's' in 'https' stand for in a website URL?",
                options = listOf(
                    "System",
                    "Software",
                    "Secure",
                    "Server"
                ),
                correctOptionIndex = 2
            ),
            Mcq(
                id = "mcq_5",
                question = "Someone offers you a guaranteed high-return investment with zero risk on a messaging app. You should:",
                options = listOf(
                    "Invest a small amount to test it",
                    "Share your bank details to get started",
                    "Recognize it as a likely investment scam and block the user",
                    "Ask for their identification documents"
                ),
                correctOptionIndex = 2
            )
        )
    }

    /**
     * Fetch financial-awareness **YouTube Shorts** for the Learn center.
     *
     * Three tiers, in order, so the tab always has fresh, playable content:
     *   1. **YouTube Data API v3 search** — only if [BuildConfig.YOUTUBE_API_KEY]
     *      is configured. Targets short videos about fraud / financial safety.
     *   2. **Public channel RSS feed** — no API key needed. Pulls the latest
     *      uploads from a financial-awareness channel (RBI by default) straight
     *      from YouTube's Atom feed and keeps the awareness-related ones.
     *   3. **Curated fallback** — bundled list, used only when the device is
     *      offline or YouTube is unreachable.
     */
    suspend fun fetchShorts(): List<ShortVideo> {
        // Tier 1 — Data API search (best: real Shorts, topical query)
        if (BuildConfig.YOUTUBE_API_KEY.isNotBlank()) {
            val viaApi = runCatching { fetchShortsFromDataApi() }
                .onFailure { Log.w("LearnRepository", "YouTube Data API failed: ${it.message}") }
                .getOrDefault(emptyList())
            if (viaApi.isNotEmpty()) return viaApi
        }

        // Tier 2 — channel RSS feed (no key required)
        val viaRss = runCatching { fetchShortsFromRss(BuildConfig.YOUTUBE_AWARENESS_CHANNEL_ID) }
            .onFailure { Log.w("LearnRepository", "YouTube RSS fetch failed: ${it.message}") }
            .getOrDefault(emptyList())
        if (viaRss.isNotEmpty()) return viaRss

        // Tier 3 — bundled fallback
        Log.w("LearnRepository", "Falling back to bundled shorts")
        return fallbackShorts()
    }

    private val awarenessKeywords = listOf(
        "fraud", "scam", "phishing", "kyc", "otp", "cyber", "safe", "safety",
        "aware", "awareness", "digital", "upi", "loan", "secure", "protect",
        "banking", "money", "financial", "beware", "alert"
    )

    /** YouTube Data API v3 search for short financial-awareness videos. */
    private fun fetchShortsFromDataApi(): List<ShortVideo> {
        val query = URLEncoder.encode("financial fraud awareness safety tips", "UTF-8")
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video" +
            "&videoDuration=short&maxResults=20&relevanceLanguage=en&safeSearch=strict" +
            "&q=$query&key=${BuildConfig.YOUTUBE_API_KEY}"

        val json = httpGet(url) ?: return emptyList()
        val items = JSONObject(json).optJSONArray("items") ?: return emptyList()
        val out = mutableListOf<ShortVideo>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val videoId = item.optJSONObject("id")?.optString("videoId").orEmpty()
            val title = item.optJSONObject("snippet")?.optString("title").orEmpty()
                .let { decodeHtml(it) }
            if (videoId.isNotBlank() && title.isNotBlank()) {
                out.add(ShortVideo("yt_$videoId", title, videoId))
            }
        }
        return out
    }

    /**
     * Parse a channel's public Atom feed
     * (`https://www.youtube.com/feeds/videos.xml?channel_id=…`). Requires no API
     * key. Keeps awareness-related titles; if none match, returns the latest few.
     */
    private fun fetchShortsFromRss(channelId: String): List<ShortVideo> {
        if (channelId.isBlank()) return emptyList()
        val xml = httpGet("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId")
            ?: return emptyList()

        // Each <entry> carries <yt:videoId>ID</yt:videoId> and <title>…</title>.
        val entryRegex = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
        val idRegex = Regex("<yt:videoId>(.*?)</yt:videoId>")
        val titleRegex = Regex("<title>(.*?)</title>")

        val all = mutableListOf<ShortVideo>()
        for (match in entryRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val videoId = idRegex.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            val title = titleRegex.find(block)?.groupValues?.get(1)?.trim()?.let { decodeHtml(it) }.orEmpty()
            if (videoId.isNotBlank() && title.isNotBlank()) {
                all.add(ShortVideo("yt_$videoId", title, videoId))
            }
        }
        if (all.isEmpty()) return emptyList()

        val awareness = all.filter { v ->
            val t = v.title.lowercase()
            awarenessKeywords.any { t.contains(it) }
        }
        return (if (awareness.isNotEmpty()) awareness else all).take(15)
    }

    /** Minimal blocking HTTP GET; returns the body or null on any failure. */
    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json, text/xml, */*")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                Log.w("LearnRepository", "HTTP ${conn.responseCode} for $urlStr")
                null
            }
        } catch (e: Exception) {
            Log.w("LearnRepository", "httpGet error: ${e.message}")
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Unescape the handful of XML/HTML entities that appear in YouTube titles. */
    private fun decodeHtml(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    // Bundled offline fallback shorts (used only when YouTube is unreachable).
    private fun fallbackShorts(): List<ShortVideo> {
        return listOf(
            ShortVideo("short_1", "How to Spot a Phishing Scam", "b_hJkC85fR0"),
            ShortVideo("short_2", "Avoid KYC Fraud", "3oI03nN7K2M"),
            ShortVideo("short_3", "Protect Your Passwords", "o-b0-0Yy_vQ")
        )
    }
}
