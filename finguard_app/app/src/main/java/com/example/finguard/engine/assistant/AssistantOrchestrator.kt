package com.example.finguard.engine.assistant

import android.content.Context
import com.example.finguard.BuildConfig
import com.example.finguard.data.auth.AuthManager
import com.example.finguard.data.remote.ComplaintService
import com.example.finguard.engine.dal.DalController
import com.example.finguard.util.PipelineLogger
import org.json.JSONObject

/**
 * The conversational "brain" of the chatbot. One instance lives per
 * [com.example.finguard.ui.chat.ChatbotActivity]; it owns the conversation
 * state and drives the clarify → confirm → act loop.
 *
 * ## Responsibilities
 *  - Keep the running conversation ([history]) and the accumulated complaint
 *    [slots] across turns.
 *  - Call [GeminiAssistantClient] each turn and merge the extracted slots.
 *  - Enforce a **safety net**: any CRITICAL situation triggers the (placeholder)
 *    DAL emergency lock even if the model didn't ask for it.
 *  - Turn the model's [NextStep] into UI-facing [AssistantReply]s.
 *  - Execute placeholder actions ([ComplaintService], [DalController]) and route
 *    their results back through the LLM so the confirmation/result is localized.
 *
 * All public methods are `suspend` and safe to call from the UI coroutine scope;
 * the LLM/network work happens on IO inside the client.
 */
class AssistantOrchestrator(private val appContext: Context) {

    private val history = mutableListOf<AssistantTurn>()
    private val slots = linkedMapOf<String, String>()

    /** Action awaiting a yes/no confirmation from the user. */
    private var pendingAction: AssistantAction? = null

    /** Last non-empty English understanding — passed to the complaint service. */
    private var lastEnglishUnderstanding: String? = null

    private companion object {
        const val LAYER = "ASSISTANT"
        const val MAX_HISTORY = 24   // cap context sent to the LLM
    }

    /** Handle a normal user message (typed, spoken, or a tapped clarification answer). */
    suspend fun handleUserMessage(userText: String): List<AssistantReply> {
        addTurn("user", userText)
        return runTurn()
    }

    /**
     * Resolve a pending confirmation deterministically (no LLM yes/no guessing).
     * On accept, the action runs and its result is localized via a follow-up turn.
     */
    suspend fun confirmPendingAction(accepted: Boolean): List<AssistantReply> {
        val action = pendingAction
        pendingAction = null

        if (accepted && action != null) {
            val result = execute(action)
            addTurn("user",
                "[SYSTEM] The action ${action.type} was executed. Result: ${result.userMessage} " +
                    "Inform the user of this result in their language, clearly and warmly.")
        } else {
            addTurn("user",
                "[SYSTEM] The user chose NOT to proceed with the proposed action. " +
                    "Acknowledge briefly in their language and ask if there is anything else you can help with.")
        }
        return runTurn()
    }

    /** Reset conversation (e.g. when the screen is reopened). */
    fun reset() {
        history.clear(); slots.clear(); pendingAction = null; lastEnglishUnderstanding = null
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Core turn
    // ────────────────────────────────────────────────────────────────────────

    private suspend fun runTurn(): List<AssistantReply> {
        val response = when (val result =
            GeminiAssistantClient.generate(appContext, history, slotsJson())) {
            is AssistantLlmResult.Ok -> result.response
            is AssistantLlmResult.Err -> {
                PipelineLogger.error(appContext, LAYER, "LLM unavailable", result.reason)
                return listOf(fallbackReply(result.reason))
            }
        }

        // Merge newly extracted slots into persistent state.
        if (response.slots.isNotEmpty()) slots.putAll(response.slots)
        if (response.englishUnderstanding.isNotBlank())
            lastEnglishUnderstanding = response.englishUnderstanding

        // Record the model's user-facing reply so future turns have context.
        if (response.reply.isNotBlank()) addTurn("model", response.reply)

        PipelineLogger.info(appContext, LAYER,
            "🧠 intent=${response.intent} urgency=${response.urgency} next=${response.nextStep}",
            "lang=${response.detectedLanguage ?: "?"} | missing=${response.missingSlots}")

        val replies = mutableListOf<AssistantReply>()

        // ── SAFETY NET: any CRITICAL situation engages protective lock now ──
        // We ALWAYS lock here (exactly once) for CRITICAL — even if the model also
        // asked for it via TAKE_ACTION — so an active scam is always interrupted.
        // The TAKE_ACTION branch below therefore skips DAL when urgency==CRITICAL.
        if (response.urgency == Urgency.CRITICAL) {
            val res = DalController.emergencyLock(appContext, reasonFrom(response))
            replies += AssistantReply.Text("⚠️ " + res.userMessage)
        }

        if (response.reply.isNotBlank()) replies += AssistantReply.Text(response.reply)

        when (response.nextStep) {
            NextStep.ASK_CLARIFICATION -> response.clarification?.let { c ->
                replies += AssistantReply.Question(c.question, c.type, c.options)
            }

            NextStep.CONFIRM_ACTION -> {
                val conf = response.confirmation
                pendingAction = response.action ?: conf?.let {
                    AssistantAction(it.action, complaintParams())
                }
                if (conf != null) {
                    replies += AssistantReply.Confirm(conf.summary, conf.yesLabel, conf.noLabel)
                }
            }

            NextStep.TAKE_ACTION -> response.action?.let { action ->
                // CRITICAL DAL already handled by the safety net above; run others.
                if (!(action.type == ActionType.TRIGGER_DAL_LOCK &&
                            response.urgency == Urgency.CRITICAL)) {
                    val res = execute(action)
                    replies += AssistantReply.Text(res.userMessage)
                }
            }

            NextStep.RESPOND -> { /* reply already added */ }
        }

        // Guarantee we always say *something*.
        if (replies.isEmpty()) replies += fallbackReply()
        return replies
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Action execution
    // ────────────────────────────────────────────────────────────────────────

    private suspend fun execute(action: AssistantAction): ActionResult = when (action.type) {
        ActionType.FILE_COMPLAINT ->
            ComplaintService.fileComplaint(appContext, complaintParams(), lastEnglishUnderstanding)

        ActionType.REPORT_NUMBER ->
            ComplaintService.reportEntity(
                appContext,
                action.params["identifier"] ?: slots["scammer_identifier"],
                action.params["channel"] ?: slots["channel"]
            )

        ActionType.TRIGGER_DAL_LOCK ->
            DalController.emergencyLock(appContext, action.params["reason"] ?: "active_threat")

        ActionType.NONE ->
            ActionResult(false, "No action was needed.")
    }

    /**
     * Slots relevant to a complaint. Pre-fills the victim's identity from the
     * authenticated bank session ([AuthManager]) when the user hasn't stated it,
     * so complaints are attributed to the signed-in user without asking again.
     * Anything the user actually said (slots) always wins.
     */
    private fun complaintParams(): Map<String, String> {
        val params = slots.toMap().toMutableMap()
        AuthManager.current(appContext)?.let { session ->
            session.fullName?.let { params.putIfAbsent("victim_name", it) }
            session.mobileNumber?.let { params.putIfAbsent("contact_number", it) }
            params.putIfAbsent("account_last4", session.accountNumber.takeLast(4))
        }
        return params.filterValues { it.isNotBlank() }
    }

    private fun reasonFrom(r: AssistantResponse): String =
        (slots["incident_type"] ?: r.intent.name).lowercase()

    // ────────────────────────────────────────────────────────────────────────
    //  Helpers
    // ────────────────────────────────────────────────────────────────────────

    private fun addTurn(role: String, text: String) {
        history.add(AssistantTurn(role, text))
        // Keep the most recent MAX_HISTORY turns (never drop below the last one).
        while (history.size > MAX_HISTORY) history.removeAt(0)
    }

    private fun slotsJson(): String {
        val o = JSONObject()
        for ((k, v) in slots) o.put(k, v)
        return o.toString()
    }

    private fun fallbackReply(reason: String? = null): AssistantReply {
        val base = "Sorry, I'm having trouble connecting right now. If money is at immediate risk, " +
            "do not share any OTP/PIN, hang up on the caller, and call the cybercrime helpline 1930."
        // Surface the technical reason ONLY in debug builds to aid diagnosis.
        return AssistantReply.Text(
            if (BuildConfig.DEBUG && reason != null) "$base\n\n[debug: $reason]" else base
        )
    }
}
