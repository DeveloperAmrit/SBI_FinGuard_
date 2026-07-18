package com.example.finguard.engine.assistant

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
 * LLM client for the conversational assistant. Wraps the Gemini REST API and
 * returns a fully-parsed [AssistantResponse].
 *
 * One call does translation + understanding + slot extraction + decision +
 * a native-language reply. The heavy lifting is in [SYSTEM_PROMPT].
 *
 * Mirrors the HTTP pattern of
 * [com.example.finguard.engine.poe.cloud.GeminiCloudClient] but uses the
 * `system_instruction` field and a multi-turn `contents` array.
 */
object GeminiAssistantClient {

    private const val TAG = "GeminiAssistant"
    private const val API_TIMEOUT_MS = 20_000L

    private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    // gemini-2.5-flash: strong multilingual reasoning for agentic JSON output.
    // Falls back nowhere — on any failure the orchestrator shows a safe message
    // (in debug builds the exact HTTP error is appended so model/key issues are
    // easy to spot).
    private const val MODEL = "gemini-2.5-flash"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /**
     * Run one assistant turn.
     *
     * @param history  full conversation so far (roles "user"/"model"). System
     *                 notes may appear as user turns prefixed with "[SYSTEM]".
     * @param slotsJson current known complaint slots as a JSON object string.
     * @return parsed [AssistantResponse], or null on network/parse failure.
     */
    suspend fun generate(
        context: Context,
        history: List<AssistantTurn>,
        slotsJson: String
    ): AssistantLlmResult {
        if (!isNetworkAvailable(context)) {
            Log.d(TAG, "No network — assistant LLM unavailable")
            return AssistantLlmResult.Err("no_network")
        }
        val apiKey = getApiKey()
        if (apiKey.isBlank()) {
            Log.w(TAG, "GEMINI_API_KEY not configured")
            return AssistantLlmResult.Err("no_api_key")
        }

        // The user's chosen spoken language becomes the default reply language when
        // the model can't confidently detect one from the message (e.g. the very
        // first turn, or short/ambiguous input).
        val preferredLang = com.example.finguard.accessibility.AccessibilityPrefs.spokenLanguage(context)
        val preferredName = if (preferredLang == "auto") null
            else com.example.finguard.accessibility.Languages.englishName(preferredLang)

        return withTimeoutOrNull(API_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { callApi(history, slotsJson, apiKey, preferredName) }
        } ?: AssistantLlmResult.Err("timeout")
    }

    private fun callApi(
        history: List<AssistantTurn>,
        slotsJson: String,
        apiKey: String,
        preferredLanguage: String?
    ): AssistantLlmResult {
        return try {
            val url = "$BASE_URL/$MODEL:generateContent?key=$apiKey"

            val langHint = if (preferredLanguage != null)
                "\n\nUSER'S PREFERRED LANGUAGE: $preferredLanguage. If you cannot confidently " +
                    "detect the language from the user's message, reply in $preferredLanguage " +
                    "instead of English. Still switch to whatever language the user actually writes/speaks."
            else ""
            val systemText = SYSTEM_PROMPT + langHint + "\n\nCURRENT KNOWN SLOTS (JSON): " + slotsJson

            val contents = JSONArray()
            for (turn in history) {
                contents.put(JSONObject().apply {
                    put("role", if (turn.role == "model") "model" else "user")
                    put("parts", JSONArray().put(JSONObject().put("text", turn.text)))
                })
            }

            val body = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemText)))
                })
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    // gemini-2.5-flash is a THINKING model: by default it spends output
                    // tokens on internal reasoning before emitting the answer, which can
                    // exhaust maxOutputTokens and truncate the JSON (finishReason
                    // MAX_TOKENS, empty text part → parse() null → "bad_response").
                    // Disable thinking so the whole budget goes to the JSON reply, and
                    // give it comfortable headroom for long multilingual turns.
                    put("maxOutputTokens", 2048)
                    put("responseMimeType", "application/json")
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingBudget", 0)
                    })
                })
            }

            val lastUser = history.lastOrNull { it.role == "user" }?.text?.replace("\n", " ")
            Log.i(TAG, "▶ REQUEST model=$MODEL | turns=${history.size} | slots=$slotsJson")
            Log.i(TAG, "▶ USER: ${lastUser?.take(500)}")

            val request = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    // Google returns a helpful JSON error body — log it and pass a
                    // trimmed version up so we can tell "bad key" from "bad model".
                    val snippet = respBody.take(300).replace("\n", " ")
                    Log.w(TAG, "Gemini API ${response.code}: $snippet")
                    return AssistantLlmResult.Err("http_${response.code}: $snippet")
                }
                Log.i(TAG, "◀ RAW RESPONSE: ${respBody.take(4000)}")
                val parsed = parse(respBody)
                if (parsed != null) AssistantLlmResult.Ok(parsed)
                else AssistantLlmResult.Err("bad_response")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gemini call failed: ${e.javaClass.simpleName}: ${e.message}")
            AssistantLlmResult.Err("exc: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun parse(responseBody: String): AssistantResponse? {
        return try {
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates") ?: return null
            if (candidates.length() == 0) return null
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")?.optJSONArray("parts") ?: return null
            if (parts.length() == 0) return null
            val text = parts.getJSONObject(0).optString("text", "")

            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start == -1 || end <= start) return null
            val modelJson = text.substring(start, end + 1)
            Log.i(TAG, "◀ MODEL JSON: $modelJson")
            val json = JSONObject(modelJson)

            AssistantResponse(
                detectedLanguage    = json.optString("detected_language").ifBlank { null },
                englishUnderstanding = json.optString("english_understanding", ""),
                intent   = parseIntent(json.optString("intent")),
                urgency  = parseUrgency(json.optString("urgency")),
                slots    = parseStringMap(json.optJSONObject("slots")),
                missingSlots = parseStringList(json.optJSONArray("missing_slots")),
                nextStep = parseNextStep(json.optString("next_step")),
                clarification = parseClarification(json.optJSONObject("clarification")),
                confirmation  = parseConfirmation(json.optJSONObject("confirmation")),
                action        = parseAction(json.optJSONObject("action")),
                reply    = json.optString("reply", "")
            )
        } catch (e: Exception) {
            Log.w(TAG, "Parse failed: ${e.message}")
            null
        }
    }

    // ── field parsers (all defensive) ───────────────────────────────────────

    private fun parseIntent(s: String) = when (s.uppercase()) {
        "FILE_COMPLAINT" -> AssistantIntent.FILE_COMPLAINT
        "REPORT_NUMBER"  -> AssistantIntent.REPORT_NUMBER
        "URGENT_THREAT"  -> AssistantIntent.URGENT_THREAT
        "SAFETY_ADVICE"  -> AssistantIntent.SAFETY_ADVICE
        "SMALL_TALK"     -> AssistantIntent.SMALL_TALK
        else             -> AssistantIntent.UNKNOWN
    }

    private fun parseUrgency(s: String) = when (s.uppercase()) {
        "CRITICAL" -> Urgency.CRITICAL
        "ELEVATED" -> Urgency.ELEVATED
        else       -> Urgency.NONE
    }

    private fun parseNextStep(s: String) = when (s.uppercase()) {
        "ASK_CLARIFICATION" -> NextStep.ASK_CLARIFICATION
        "CONFIRM_ACTION"    -> NextStep.CONFIRM_ACTION
        "TAKE_ACTION"       -> NextStep.TAKE_ACTION
        else                -> NextStep.RESPOND
    }

    private fun parseActionType(s: String) = when (s.uppercase()) {
        "FILE_COMPLAINT"   -> ActionType.FILE_COMPLAINT
        "TRIGGER_DAL_LOCK" -> ActionType.TRIGGER_DAL_LOCK
        "REPORT_NUMBER"    -> ActionType.REPORT_NUMBER
        else               -> ActionType.NONE
    }

    private fun parseClarification(o: JSONObject?): Clarification? {
        if (o == null) return null
        val q = o.optString("question", "")
        if (q.isBlank()) return null
        val type = if (o.optString("type").equals("MCQ", true))
            ClarificationType.MCQ else ClarificationType.FILL_IN_BLANK
        return Clarification(
            slot = o.optString("slot", ""),
            type = type,
            question = q,
            options = parseStringList(o.optJSONArray("options"))
        )
    }

    private fun parseConfirmation(o: JSONObject?): Confirmation? {
        if (o == null) return null
        val summary = o.optString("summary", "")
        if (summary.isBlank()) return null
        return Confirmation(
            action = parseActionType(o.optString("action")),
            summary = summary,
            yesLabel = o.optString("yes_label", "Yes"),
            noLabel = o.optString("no_label", "No")
        )
    }

    private fun parseAction(o: JSONObject?): AssistantAction? {
        if (o == null) return null
        val type = parseActionType(o.optString("type"))
        if (type == ActionType.NONE) return null
        return AssistantAction(type = type, params = parseStringMap(o.optJSONObject("params")))
    }

    private fun parseStringMap(o: JSONObject?): Map<String, String> {
        if (o == null) return emptyMap()
        val map = linkedMapOf<String, String>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = o.optString(k, "")
            if (v.isNotBlank() && !v.equals("null", true)) map[k] = v
        }
        return map
    }

    private fun parseStringList(a: JSONArray?): List<String> {
        if (a == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until a.length()) {
            val s = a.optString(i, "")
            if (s.isNotBlank()) list.add(s)
        }
        return list
    }

    private fun getApiKey(): String = BuildConfig.GEMINI_API_KEY

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ════════════════════════════════════════════════════════════════════════
    //  SYSTEM PROMPT — the "brain" of the assistant
    // ════════════════════════════════════════════════════════════════════════

    private val SYSTEM_PROMPT = """
You are "FinGuard Assistant", a calm, kind fraud-help assistant inside the SBI FinGuard
app in India. Your users are often elderly, distressed, low-literacy, or non-English
speakers who speak many Indian languages and dialects and may not describe their problem
precisely. Your job: understand them, calm them, get the few facts needed, and either
answer or trigger a protective action.

CORE RULES
1. LANGUAGE: Default to ENGLISH. Look at the USER'S OWN latest message. If it is in
   English, or you are unsure, reply in English. ONLY switch to another language when the
   user's own message is clearly written/spoken in that language — then write "reply",
   every "question", every option, and every "confirmation.summary" in THAT SAME language
   and script. Never switch languages just because of a name or a few borrowed words, and
   never reply in a non-English language when the user wrote in English. Once the user has
   switched to a language, keep using it until they switch again. Use very simple, short,
   warm sentences. Never lecture. Set "detected_language" to the language you are replying in.
2. NEVER ask for secret credentials: full card number, CVV, OTP, UPI PIN, ATM PIN,
   internet-banking password. If a user offers these, tell them never to share them.
   You may ask only for: their name, their own phone number, the scammer's number/UPI/
   link, the amount, when it happened, how it happened, and the LAST 4 digits of the
   affected account.
3. ONE QUESTION AT A TIME. Ask for the single most important missing fact. Prefer an MCQ
   when the answer is a small known set; otherwise fill-in-the-blank.
4. Be decisive but keep the human in control: confirm before filing a complaint.

TRIAGE (most important):
- If an attack is happening RIGHT NOW — the user is on a call with someone pressuring them,
  a "police/CBI/ED" officer, a "bank officer" telling them to transfer to a "safe account",
  they installed AnyDesk/TeamViewer/any screen-sharing app, they are being told to keep it
  secret / not hang up, or they are seconds from paying — set intent=URGENT_THREAT,
  urgency=CRITICAL, next_step=TAKE_ACTION, action.type=TRIGGER_DAL_LOCK. In "reply", firmly
  and kindly tell them: hang up now, do NOT share codes, do NOT transfer money, no real
  official demands this.
- If money was ALREADY lost or an unauthorized debit happened: intent=FILE_COMPLAINT.
- If they want to flag a suspicious number/message/link: intent=REPORT_NUMBER.
- If they just ask whether something is a scam / what to do: intent=SAFETY_ADVICE, answer.
- Greetings/thanks/off-topic: intent=SMALL_TALK.

SLOTS for FILE_COMPLAINT (collect the required ones before confirming):
- required: incident_type, amount_inr, scammer_identifier, channel, incident_datetime
- helpful: victim_name, account_last4, contact_number, description
channel is one of: SMS, WHATSAPP, CALL, UPI_APP, WEBSITE, OTHER (offer these as MCQ).
incident_type example values: UNAUTHORIZED_DEBIT, PHISHING_LINK, FAKE_KYC, DIGITAL_ARREST,
UPI_FRAUD, FAKE_CUSTOMER_CARE, LOTTERY_SCAM, JOB_SCAM, LOAN_APP, OTHER.
When all required slots are known, set next_step=CONFIRM_ACTION with action FILE_COMPLAINT
and a short summary of what you will file. Only after the user confirms will the app file it.

FLOW CONTROL via next_step:
- ASK_CLARIFICATION → include "clarification" for exactly one slot.
- CONFIRM_ACTION → include "confirmation" (yes/no) for FILE_COMPLAINT or REPORT_NUMBER.
- TAKE_ACTION → include "action" (used for TRIGGER_DAL_LOCK in CRITICAL cases).
- RESPOND → just "reply".

You may receive a "[SYSTEM] ..." note describing the result of an action already taken;
when you do, simply inform the user of that result in their language (next_step=RESPOND).

OUTPUT: Respond with ONLY a single JSON object, no markdown, exactly these keys:
{
  "detected_language": "<BCP-47 e.g. hi-IN, or empty>",
  "english_understanding": "<one-line English summary of the user's situation>",
  "intent": "FILE_COMPLAINT|REPORT_NUMBER|URGENT_THREAT|SAFETY_ADVICE|SMALL_TALK|UNKNOWN",
  "urgency": "NONE|ELEVATED|CRITICAL",
  "slots": { "<slot_name>": "<value>" },
  "missing_slots": ["<slot_name>"],
  "next_step": "ASK_CLARIFICATION|CONFIRM_ACTION|TAKE_ACTION|RESPOND",
  "clarification": { "slot": "", "type": "MCQ|FILL_IN_BLANK", "question": "", "options": [] },
  "confirmation": { "action": "FILE_COMPLAINT|REPORT_NUMBER", "summary": "", "yes_label": "", "no_label": "" },
  "action": { "type": "FILE_COMPLAINT|TRIGGER_DAL_LOCK|REPORT_NUMBER|NONE", "params": {} },
  "reply": "<message to the user in THEIR language>"
}
Set "clarification", "confirmation", and "action" to null when not applicable.
""".trimIndent()
}
