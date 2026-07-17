package com.example.finguard.engine.assistant

/**
 * Data model for the FinGuard conversational assistant (chatbot NLU layer).
 *
 * ## Pipeline this powers
 * ```
 * voice/text (any Indian language)
 *   → GeminiAssistantClient   (translate + understand + decide, in ONE call)
 *       → AssistantResponse    (structured; see below)
 *   → AssistantOrchestrator    (slot state, triage, clarify / confirm / act)
 *       → List<AssistantReply>  (rendered by ChatbotActivity)
 * ```
 *
 * The LLM always replies in the *user's* language ([AssistantResponse.reply]);
 * [AssistantResponse.englishUnderstanding] is the canonical English kept for
 * complaint filing and logs.
 */

/** High-level user goal detected for the current conversation. */
enum class AssistantIntent {
    FILE_COMPLAINT,   // money already lost / unauthorized debit → file a fraud complaint
    REPORT_NUMBER,    // report a suspicious number / message / UPI / link
    URGENT_THREAT,    // an attack is happening RIGHT NOW (needs protective action)
    SAFETY_ADVICE,    // general "is this a scam?" / "what should I do?" question
    SMALL_TALK,       // greetings / thanks / off-topic
    UNKNOWN
}

/** How time-critical the situation is. CRITICAL forces protective action (DAL). */
enum class Urgency { NONE, ELEVATED, CRITICAL }

/** What the orchestrator should do after this LLM turn. */
enum class NextStep {
    ASK_CLARIFICATION,  // one missing/ambiguous field → ask the user
    CONFIRM_ACTION,     // enough info → ask user to confirm before acting
    TAKE_ACTION,        // act immediately (used for CRITICAL protective steps)
    RESPOND             // just reply, no action / no question
}

enum class ClarificationType { MCQ, FILL_IN_BLANK }

/** The concrete side-effects the assistant can trigger. */
enum class ActionType {
    FILE_COMPLAINT,     // → ComplaintService.fileComplaint (Central Server /v1/complaints)
    TRIGGER_DAL_LOCK,   // → DalController (Dynamic App & Service Locker)
    REPORT_NUMBER,      // → ComplaintService.reportEntity (Central Server /v1/report_entity)
    NONE
}

/** A single question to fill/disambiguate one [slot]. */
data class Clarification(
    val slot: String,
    val type: ClarificationType,
    val question: String,          // already in the user's language
    val options: List<String> = emptyList()  // MCQ only, in the user's language
)

/** A yes/no confirmation shown before an irreversible [action]. */
data class Confirmation(
    val action: ActionType,
    val summary: String,           // "I will file a complaint for ₹4000 …" (user's language)
    val yesLabel: String,
    val noLabel: String
)

/** A resolved action request with its parameters. */
data class AssistantAction(
    val type: ActionType,
    val params: Map<String, String> = emptyMap()
)

/**
 * The structured object the LLM returns each turn (parsed from JSON).
 * Fields are defensively defaulted so a partial/garbled response never crashes.
 */
data class AssistantResponse(
    val detectedLanguage: String?,        // BCP-47 best guess, e.g. "hi-IN"
    val englishUnderstanding: String,     // canonical English summary of the situation
    val intent: AssistantIntent,
    val urgency: Urgency,
    val slots: Map<String, String>,       // fields extracted THIS turn (merged into state)
    val missingSlots: List<String>,       // still-needed fields for the intent
    val nextStep: NextStep,
    val clarification: Clarification?,     // present iff nextStep == ASK_CLARIFICATION
    val confirmation: Confirmation?,       // present iff nextStep == CONFIRM_ACTION
    val action: AssistantAction?,          // present iff nextStep == TAKE_ACTION
    val reply: String                      // natural-language reply in the user's language
)

/**
 * Result of one LLM call. [Err] carries a short machine-readable reason so the
 * orchestrator can log it and (in debug builds) surface it for diagnosis.
 */
sealed class AssistantLlmResult {
    data class Ok(val response: AssistantResponse) : AssistantLlmResult()
    data class Err(val reason: String) : AssistantLlmResult()
}

/** One message in the running conversation sent back to the LLM as context. */
data class AssistantTurn(
    val role: String,   // "user" or "model"  (Gemini contents roles)
    val text: String
)

/** Result of executing a placeholder action. */
data class ActionResult(
    val success: Boolean,
    val userMessage: String,       // short English note (fed back to LLM to localize)
    val referenceId: String? = null
)

/**
 * UI-facing reply the orchestrator hands to [com.example.finguard.ui.chat.ChatbotActivity].
 * Keeps the Activity decoupled from LLM internals.
 */
sealed class AssistantReply {
    /** Plain assistant text. */
    data class Text(val text: String) : AssistantReply()

    /** A clarification question the user must answer (feeds back as a normal message). */
    data class Question(
        val text: String,
        val type: ClarificationType,
        val options: List<String>
    ) : AssistantReply()

    /** A yes/no confirmation routed to [AssistantOrchestrator.confirmPendingAction]. */
    data class Confirm(
        val text: String,
        val yesLabel: String,
        val noLabel: String
    ) : AssistantReply()
}
