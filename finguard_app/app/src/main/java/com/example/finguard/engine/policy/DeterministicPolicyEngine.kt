package com.example.finguard.engine.policy

import android.content.Context
import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity
import com.example.finguard.engine.ai.AiRiskLevel
import com.example.finguard.engine.ai.AiRiskScorer

/**
 * Stage 7 — Deterministic Policy Engine (Full Pipeline Orchestrator)
 *
 * The single entry point for Part 1 of ASE Step 5.
 * Runs the complete deterministic pipeline in sequence:
 *
 * ```
 * Raw Text
 *    ↓
 * Stage 1: Text Normalization       → normalizedText
 *    ↓
 * Stage 2: Entity Extraction        → ClaimedIdentity?
 *    ↓
 * Stage 3: Intent Extraction        → List<DetectedIntent>
 *    ↓
 * Stage 4: Context Extraction       → ExtractedContext
 *    ↓
 * Stage 5: Policy Knowledge Base    → forbidden intent lookup
 *    ↓
 * Stage 6: Safe Pattern Matching    → bypass if awareness message
 *    ↓
 * Stage 7: Decision Engine          → FinalPolicyOutput
 * ```
 *
 * ## Two entry points
 *
 * **[evaluate]** — Synchronous, deterministic only.
 * Returns [PolicyEngineResult.HIGH_CONFIDENCE_FRAUD] or [PolicyEngineResult.UNKNOWN].
 * Use in unit tests or pre-filtering where AI is not needed.
 *
 * **[evaluateWithAi]** — Suspend, full pipeline including Part 2 AI scorer.
 * Returns HIGH_CONFIDENCE_FRAUD, AI_SUSPICIOUS, AI_SAFE, or (rarely) UNKNOWN.
 * Use from WorkManager workers (AseFilterWorker) for production message scanning.
 */
object DeterministicPolicyEngine {

    /**
     * Run the full pipeline from raw text + pre-built context.
     *
     * Use this when you have the raw message text and have already
     * built the [ExtractedContext] from database entities.
     *
     * @param rawText  the original message text (pre-normalization)
     * @param context  environmental signals from Stage 4
     * @return [FinalPolicyOutput] with the decision and all metadata
     */
    fun evaluate(rawText: String, context: ExtractedContext): FinalPolicyOutput {

        // ── Stage 1: Text Normalization ─────────────────────────────────
        val normalizedText = TextNormalizer.normalize(rawText)

        // ── Stage 2: Entity Extraction ──────────────────────────────────
        val claimedIdentity = EntityExtractor.extract(normalizedText)

        // ── Stage 3: Intent Extraction ──────────────────────────────────
        val detectedIntents = IntentExtractor.extract(normalizedText)

        // ── Stage 5 + 6 + 7: Policy Match Engine (uses KB + safe patterns) ──
        val matchResult = PolicyMatchEngine.evaluate(
            entity = claimedIdentity,
            intents = detectedIntents,
            context = context,
            normalizedText = normalizedText
        )

        // ── Build Final Output ──────────────────────────────────────────
        return buildOutput(matchResult, claimedIdentity, detectedIntents)
    }

    /**
     * Run the full pipeline from database entities.
     *
     * Use this when integrating with the ASE pipeline where you have
     * the [CommunicationEntity] and optional [UrlEntity] from Room.
     *
     * Stage 4 (Context Extraction) is handled internally.
     *
     * @param message   the captured communication from the database
     * @param urlEntity the extracted URL entity (nullable if no URL found)
     * @return [FinalPolicyOutput] with the decision and all metadata
     */
    fun evaluate(
        message: CommunicationEntity,
        urlEntity: UrlEntity?
    ): FinalPolicyOutput {

        // ── Stage 4: Context Extraction ─────────────────────────────────
        val context = ContextExtractor.extract(message, urlEntity)

        // Delegate to the text-based pipeline
        return evaluate(message.content, context)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PART 2 — AI-AUGMENTED ENTRY POINTS (suspend)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Run the full deterministic pipeline and, if the result is UNKNOWN,
     * forward to the [AiRiskScorer] (Part 2) for AI-based analysis.
     *
     * This is the **recommended production entry point** for ASE scanning.
     * Call from a WorkManager coroutine (AseFilterWorker) so the suspend
     * call runs on the IO dispatcher without blocking the main thread.
     *
     * @param androidContext Android context required for AI model access
     * @param rawText        The original message text (pre-normalization)
     * @param context        Environmental signals from Stage 4
     * @return [FinalPolicyOutput] — decision will be one of:
     *         HIGH_CONFIDENCE_FRAUD, AI_SUSPICIOUS, AI_SAFE, or UNKNOWN
     */
    suspend fun evaluateWithAi(
        androidContext: android.content.Context,
        rawText: String,
        context: ExtractedContext
    ): FinalPolicyOutput {

        // Run the deterministic pipeline first (Part 1)
        val deterministicOutput = evaluate(rawText, context)

        // If Part 1 reached a definitive conclusion, return immediately.
        // The AI scorer is only invoked for genuinely ambiguous messages.
        if (deterministicOutput.decision != PolicyEngineResult.UNKNOWN) {
            return deterministicOutput
        }

        // ── Part 2: AI Risk Scorer ──────────────────────────────────────
        // Re-run normalization and extraction so we can pass the typed
        // signals to AiRiskScorer (these are cheap, already cached by the
        // JIT after the deterministic run above).
        val normalizedText   = TextNormalizer.normalize(rawText)
        val claimedIdentity  = EntityExtractor.extract(normalizedText)
        val detectedIntents  = IntentExtractor.extract(normalizedText)

        val aiResult = AiRiskScorer.analyze(
            context         = androidContext,
            normalizedText  = normalizedText,
            claimedIdentity = claimedIdentity,
            detectedIntents = detectedIntents,
            extractedContext = context
        )

        // Map the AI risk level to a PolicyEngineResult
        val aiDecision = when (aiResult.riskLevel) {
            AiRiskLevel.HIGH,
            AiRiskLevel.MEDIUM -> PolicyEngineResult.AI_SUSPICIOUS
            AiRiskLevel.LOW    -> PolicyEngineResult.AI_SAFE
        }

        return FinalPolicyOutput(
            decision        = aiDecision,
            claimedIdentity = claimedIdentity,
            detectedIntents = detectedIntents.map { it.intent },
            violations      = emptyList(),  // AI decisions don't have deterministic violation codes
            reason          = aiResult.reasoning,
            aiResult        = aiResult
        )
    }

    /**
     * Convenience overload: evaluate from database entities with AI augmentation.
     *
     * @param androidContext Android context for AI model access
     * @param message        The captured communication from the database
     * @param urlEntity      The extracted URL entity (nullable if no URL)
     */
    suspend fun evaluateWithAi(
        androidContext: android.content.Context,
        message: CommunicationEntity,
        urlEntity: UrlEntity?
    ): FinalPolicyOutput {
        val context = ContextExtractor.extract(message, urlEntity)
        return evaluateWithAi(androidContext, message.content, context)
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Build the [FinalPolicyOutput] from the match engine result.
     *
     * When the decision is FRAUD:
     *   - Includes claimed identity, detected intents, and violation codes
     *   - Each violation gets a code like "BANK_NO_OTP" with severity 100
     *
     * When the decision is UNKNOWN:
     *   - Returns minimal output (no identity/intents/violations)
     */
    private fun buildOutput(
        matchResult: PolicyMatchResult,
        claimedIdentity: ClaimedIdentity?,
        detectedIntents: List<DetectedIntent>
    ): FinalPolicyOutput {

        return when (matchResult.decision) {
            PolicyEngineResult.HIGH_CONFIDENCE_FRAUD -> {
                // Build violation codes from the match result
                val violationEntries = if (matchResult.violations.isNotEmpty()) {
                    // Policy violations (Rule 4 in engine) — map each to a code
                    matchResult.violations.map { violation ->
                        PolicyViolationEntry(
                            policy = ViolationCodeMapper.code(
                                violation.entityCategory,
                                violation.violatedIntent
                            ),
                            severity = 100
                        )
                    }
                } else {
                    // Fraud from Rule 1 (known sender), Rule 2 (malicious URL),
                    // or Rule 5 (context-boosted) — no specific policy code,
                    // but we can generate codes from available entity+intent pairs
                    if (claimedIdentity != null && detectedIntents.isNotEmpty()) {
                        detectedIntents
                            .filter {
                                PolicyKnowledgeBase.isForbidden(
                                    claimedIdentity.category,
                                    it.intent
                                )
                            }
                            .map { intent ->
                                PolicyViolationEntry(
                                    policy = ViolationCodeMapper.code(
                                        claimedIdentity.category,
                                        intent.intent
                                    ),
                                    severity = 100
                                )
                            }
                            .ifEmpty {
                                // Context-boosted or sender/URL rule — generic violation
                                listOf(
                                    PolicyViolationEntry(
                                        policy = "CONTEXT_FRAUD_DETECTED",
                                        severity = 100
                                    )
                                )
                            }
                    } else {
                        // Known fraud sender or malicious URL with no entity/intent
                        listOf(
                            PolicyViolationEntry(
                                policy = "KNOWN_FRAUD_SIGNAL",
                                severity = 100
                            )
                        )
                    }
                }

                FinalPolicyOutput(
                    decision = PolicyEngineResult.HIGH_CONFIDENCE_FRAUD,
                    claimedIdentity = claimedIdentity,
                    detectedIntents = detectedIntents.map { it.intent },
                    violations = violationEntries,
                    reason = matchResult.reason
                )
            }

            PolicyEngineResult.UNKNOWN -> {
                // If a safe-pattern fired (awareness/security message), strip the
                // identity and intents so callers see a clean UNKNOWN with no false signals.
                // Otherwise preserve them so evaluateWithAi() can forward them to the AI scorer.
                val isSafePattern = matchResult.reason.startsWith("Safe pattern")
                FinalPolicyOutput(
                    decision        = PolicyEngineResult.UNKNOWN,
                    claimedIdentity = if (isSafePattern) null else claimedIdentity,
                    detectedIntents = if (isSafePattern) emptyList() else detectedIntents.map { it.intent },
                    violations      = emptyList(),
                    reason          = matchResult.reason
                )
            }

            // AI_SUSPICIOUS and AI_SAFE are only produced by evaluateWithAi(),
            // never by PolicyMatchEngine directly. This branch satisfies the
            // Kotlin exhaustive-when requirement after the new enum values were added.
            else -> FinalPolicyOutput(
                decision        = matchResult.decision,
                claimedIdentity = claimedIdentity,
                detectedIntents = detectedIntents.map { it.intent },
                violations      = emptyList(),
                reason          = matchResult.reason
            )
        }
    }
}
