package com.example.finguard.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.engine.ai.AiRiskResult
import com.example.finguard.engine.policy.DeterministicPolicyEngine
import com.example.finguard.engine.policy.EntityExtractor
import com.example.finguard.engine.policy.IntentExtractor
import com.example.finguard.engine.policy.PolicyEngineResult
import com.example.finguard.engine.policy.TextNormalizer
import com.example.finguard.util.PipelineLogger

class PolicyEngineWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        PipelineLogger.info(applicationContext, PipelineLogger.L5,
            "▶ Layer 5 started — running deterministic policy engine")
        val db     = AppDatabase.getDatabase(applicationContext)
        val dao    = db.communicationDao()
        val urlDao = db.urlDao()

        return try {
            var totalProcessed = 0

            while (true) {
                val batch = dao.getUrlScannedBatch()
                if (batch.isEmpty()) break

                for (message in batch) {
                    val urlEntity = urlDao.getFirstUrlForMessage(message.id)

                    // ── Pre-analysis extraction for logging ────────────────
                    val normalizedText  = TextNormalizer.normalize(message.content)
                    val msgPreview      = message.content.take(80).replace("\n", " ") +
                                         if (message.content.length > 80) "…" else ""
                    val extractedEntity = EntityExtractor.extract(normalizedText)
                    val extractedIntents = IntentExtractor.extract(normalizedText)

                    // ── L5: Log what we're about to evaluate ───────────────
                    PipelineLogger.info(applicationContext, PipelineLogger.L5,
                        "📨 Evaluating: \"$msgPreview\"",
                        "id=${message.id.take(8)} | from=${message.senderId} | type=${message.type}")

                    if (extractedEntity != null) {
                        PipelineLogger.debug(applicationContext, PipelineLogger.L5,
                            "🏷 Entity detected: ${extractedEntity.name} [${extractedEntity.category}]",
                            "layer=EntityExtractor | text_match=normalized")
                    } else {
                        PipelineLogger.debug(applicationContext, PipelineLogger.L5,
                            "🏷 No entity detected — sender not impersonating a known institution",
                            "layer=EntityExtractor")
                    }

                    if (extractedIntents.isNotEmpty()) {
                        val intentsSummary = extractedIntents.joinToString(" + ") {
                            "${it.intent}('${it.matched}')"
                        }
                        PipelineLogger.debug(applicationContext, PipelineLogger.L5,
                            "🎯 Intents detected: $intentsSummary",
                            "layer=IntentExtractor | count=${extractedIntents.size}")
                    } else {
                        PipelineLogger.debug(applicationContext, PipelineLogger.L5,
                            "🎯 No scam intents detected",
                            "layer=IntentExtractor")
                    }

                    // ── Run full pipeline (Part 1 deterministic + Part 2 AI) ─
                    val output = DeterministicPolicyEngine.evaluateWithAi(
                        androidContext = applicationContext,
                        message        = message,
                        urlEntity      = urlEntity
                    )

                    // ── L5: Log deterministic policy decision ──────────────
                    val policyRuleFired = when {
                        output.decision == PolicyEngineResult.HIGH_CONFIDENCE_FRAUD && output.aiResult == null -> {
                            // Determined by policy engine alone
                            val violationCodes = output.violations.joinToString(", ") { it.policy }
                            "Rule fired: POLICY_VIOLATION | codes=[$violationCodes]"
                        }
                        output.reason.contains("known fraud", ignoreCase = true) ->
                            "Rule fired: RULE_1_KNOWN_FRAUD_SENDER"
                        output.reason.contains("malicious", ignoreCase = true) ->
                            "Rule fired: RULE_2_MALICIOUS_URL"
                        output.reason.contains("Safe pattern", ignoreCase = true) ->
                            "Rule fired: RULE_3_SAFE_PATTERN (awareness message)"
                        output.reason.contains("Policy violation", ignoreCase = true) ->
                            "Rule fired: RULE_4_ENTITY_FORBIDDEN_INTENT"
                        output.reason.contains("untrusted URL", ignoreCase = true) ->
                            "Rule fired: RULE_5_CONTEXT_BOOST"
                        else ->
                            "Rule fired: RULE_6_FALLTHROUGH → forwarded to L6_AI"
                    }

                    val entityInfo = output.claimedIdentity?.let {
                        "entity=${it.name}[${it.category}]"
                    } ?: "entity=none"

                    val intentInfo = if (output.detectedIntents.isNotEmpty())
                        "intents=${output.detectedIntents.joinToString(",")}"
                    else "intents=none"

                    when (output.decision) {
                        PolicyEngineResult.HIGH_CONFIDENCE_FRAUD -> {
                            if (output.aiResult == null) {
                                // Stopped by deterministic rule — no AI needed
                                PipelineLogger.error(applicationContext, PipelineLogger.L5,
                                    "🚨 FRAUD — deterministic rule fired (no AI needed)",
                                    "$policyRuleFired | $entityInfo | $intentInfo | reason=${output.reason.take(120)}")
                            }
                            // If aiResult != null, AI confirmed fraud — logged in L6 block below
                        }
                        PolicyEngineResult.UNKNOWN -> {
                            PipelineLogger.info(applicationContext, PipelineLogger.L5,
                                "⏩ Policy engine inconclusive — forwarding to L6 AI",
                                "$policyRuleFired | $entityInfo | $intentInfo")
                        }
                        else -> {
                            PipelineLogger.debug(applicationContext, PipelineLogger.L5,
                                "ℹ Policy result: ${output.decision}",
                                "$policyRuleFired | $entityInfo | $intentInfo")
                        }
                    }

                    // ── L6: Log AI model details if it ran ─────────────────
                    val aiResult: AiRiskResult? = output.aiResult
                    if (aiResult != null) {
                        val scorePercent = (aiResult.score * 100).toInt()
                        val modelName    = aiResult.modelUsed

                        // Log which model ran and what prompt structure was sent
                        PipelineLogger.info(applicationContext, PipelineLogger.L6,
                            "🤖 Model: $modelName | Risk: ${aiResult.riskLevel} | Score: $scorePercent%",
                            buildAiMeta(normalizedText, extractedEntity?.name, extractedIntents.map { it.intent.name }))

                        // Log the model's reasoning output
                        PipelineLogger.debug(applicationContext, PipelineLogger.L6,
                            "💬 Model reasoning: ${aiResult.reasoning}",
                            "model=$modelName | score=$scorePercent% | risk=${aiResult.riskLevel}")

                        // Final decision from AI
                        when (output.decision) {
                            PolicyEngineResult.AI_SUSPICIOUS -> {
                                PipelineLogger.warn(applicationContext, PipelineLogger.L6,
                                    "⚠ AI verdict: SUSPICIOUS — flagged for user review",
                                    "model=$modelName | score=$scorePercent% | from=${message.senderId}")
                            }
                            PolicyEngineResult.AI_SAFE -> {
                                PipelineLogger.info(applicationContext, PipelineLogger.L6,
                                    "✓ AI verdict: SAFE — message cleared",
                                    "model=$modelName | score=$scorePercent% | from=${message.senderId}")
                            }
                            PolicyEngineResult.HIGH_CONFIDENCE_FRAUD -> {
                                PipelineLogger.error(applicationContext, PipelineLogger.L6,
                                    "🚨 AI verdict: HIGH_CONFIDENCE_FRAUD",
                                    "model=$modelName | score=$scorePercent% | from=${message.senderId} | reason=${aiResult.reasoning.take(100)}")
                            }
                            else -> {
                                PipelineLogger.info(applicationContext, PipelineLogger.L6,
                                    "✓ AI verdict: ${output.decision}",
                                    "model=$modelName | score=$scorePercent%")
                            }
                        }
                    } else if (output.decision == PolicyEngineResult.UNKNOWN) {
                        PipelineLogger.warn(applicationContext, PipelineLogger.L6,
                            "⚠ AI layer skipped — no model available, treating as SAFE",
                            "model=none | fallback=heuristic")
                    }

                    // ── Persist final classification ───────────────────────
                    val updated = when (output.decision) {
                        PolicyEngineResult.HIGH_CONFIDENCE_FRAUD ->
                            message.copy(
                                isFraud             = true,
                                finalClassification = "FRAUD",
                                finalRiskScore      = 100,
                                processingStatus    = "HALTED_FRAUD"
                            )
                        PolicyEngineResult.AI_SUSPICIOUS -> {
                            val score = ((aiResult?.score ?: 0.6f) * 100).toInt()
                            message.copy(
                                isSuspicious        = true,
                                finalClassification = "SUSPICIOUS",
                                finalRiskScore      = score,
                                processingStatus    = "COMPLETED"
                            )
                        }
                        PolicyEngineResult.AI_SAFE -> {
                            val score = ((aiResult?.score ?: 0.1f) * 100).toInt()
                            message.copy(
                                finalClassification = "SAFE",
                                finalRiskScore      = score,
                                processingStatus    = "COMPLETED"
                            )
                        }
                        else ->
                            message.copy(
                                finalClassification = "SAFE",
                                finalRiskScore      = 0,
                                processingStatus    = "COMPLETED"
                            )
                    }
                    dao.updateCommunication(updated)

                    // ── Warn the user (the missing ASE user-facing alert) ──
                    // Only FRAUD-classified messages raise a notification. Warning-type
                    // (SUSPICIOUS, i.e. AI_SUSPICIOUS) messages are still recorded and
                    // shown in the ASE logs, but deliberately do NOT notify the user —
                    // reserving alerts for high-confidence fraud only.
                    when (updated.finalClassification) {
                        "FRAUD" -> com.example.finguard.util.FraudNotifier.notify(
                            applicationContext, message.type, message.senderId, "FRAUD",
                            output.reason
                        )
                        // "SUSPICIOUS" -> intentionally not notified (warning-type)
                    }
                    totalProcessed++
                }
            }

            PipelineLogger.info(applicationContext, PipelineLogger.L5,
                "✅ Pipeline complete — messages analyzed: $totalProcessed")
            
            // After ASE completes successfully (or even if halted earlier), chain POE reactive scan
            com.example.finguard.worker.PoeWorker.enqueueReactive(applicationContext)

            Result.success()
        } catch (e: Exception) {
            PipelineLogger.error(applicationContext, PipelineLogger.L5,
                "💥 Crash in policy engine — retrying with backoff", e.message)
            Result.retry()
        }
    }

    /**
     * Build a compact representation of the prompt inputs sent to the AI model.
     * Mirrors what GeminiNanoAnalyzer / MobileBertAnalyzer use to score the message.
     */
    private fun buildAiMeta(
        normalizedText: String,
        entityName: String?,
        intentNames: List<String>
    ): String {
        val preview = normalizedText.take(60).replace("\n", " ") +
                      if (normalizedText.length > 60) "…" else ""
        return buildString {
            append("prompt_input=[text=\"$preview\"")
            if (entityName != null) append(" | entity=$entityName")
            if (intentNames.isNotEmpty()) append(" | intents=${intentNames.joinToString(",")}")
            append("]")
        }
    }
}
