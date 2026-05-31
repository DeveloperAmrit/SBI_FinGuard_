package com.example.finguard.engine.policy

import com.example.finguard.data.local.entities.CommunicationEntity
import com.example.finguard.data.local.entities.UrlEntity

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
 * Outputs ONLY:
 *   - [PolicyEngineResult.HIGH_CONFIDENCE_FRAUD] — deterministic fraud detected
 *   - [PolicyEngineResult.UNKNOWN] — forward to Part 2 AI Risk Engine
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
                FinalPolicyOutput(
                    decision = PolicyEngineResult.UNKNOWN,
                    claimedIdentity = null,
                    detectedIntents = emptyList(),
                    violations = emptyList(),
                    reason = matchResult.reason
                )
            }
        }
    }
}
