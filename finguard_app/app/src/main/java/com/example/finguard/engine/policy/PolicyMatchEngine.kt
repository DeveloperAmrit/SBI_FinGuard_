package com.example.finguard.engine.policy

/**
 * Stage 5 + 6 — Policy Match Engine (Deterministic Policy Violation Engine)
 *
 * The final decision maker.  Combines outputs from all prior stages:
 *   - Stage 1: Normalized text (passed through for safe-pattern check)
 *   - Stage 2: [ClaimedIdentity] (who the message claims to be)
 *   - Stage 3: [DetectedIntent]  (what actions the message requests)
 *   - Stage 4: [ExtractedContext] (environmental signals)
 *   - Stage 6: [SafePatternMatcher] (false-positive suppression)
 *
 * Decision logic (evaluated top-to-bottom, first match wins):
 *
 * 1. **Known Fraud Sender** → HIGH_CONFIDENCE_FRAUD
 *    If the sender is already flagged in the fraud database.
 *    (Cannot be overridden by safe patterns — known fraud is known fraud.)
 *
 * 2. **Malicious URL** → HIGH_CONFIDENCE_FRAUD
 *    If the message contains a URL that was scanned as malicious.
 *    (Cannot be overridden by safe patterns — malicious URL is malicious.)
 *
 * 3. **Safe Pattern Match** → UNKNOWN (bypass violations)
 *    If the message contains a legitimate awareness/security pattern
 *    (e.g. "SBI: Never share your OTP with anyone"), skip the policy
 *    violation check to prevent false positives.
 *
 * 4. **Policy Violation** → HIGH_CONFIDENCE_FRAUD
 *    If an impersonated entity requests a forbidden intent
 *    (e.g. "SBI" + SHARE_OTP → violation).
 *
 * 5. **Context-Boosted Suspicion** → HIGH_CONFIDENCE_FRAUD
 *    If entity + suspicious intents + untrusted URL from a non-contact sender.
 *
 * 6. **Unknown** → UNKNOWN
 *    Forward to Part 2 (AI Risk Engine) for probabilistic analysis.
 *
 * Outputs ONLY:
 *   - [PolicyEngineResult.HIGH_CONFIDENCE_FRAUD]
 *   - [PolicyEngineResult.UNKNOWN]
 */
object PolicyMatchEngine {

    /**
     * Run the full deterministic policy evaluation.
     *
     * @param entity         the claimed identity (nullable — no entity may be detected)
     * @param intents        all detected scam intents
     * @param context        environmental context signals
     * @param normalizedText the normalized message text (for safe-pattern checking)
     * @return [PolicyMatchResult] with the decision, violations, and human-readable reason
     */
    fun evaluate(
        entity: ClaimedIdentity?,
        intents: List<DetectedIntent>,
        context: ExtractedContext,
        normalizedText: String = ""
    ): PolicyMatchResult {

        val violations = mutableListOf<PolicyViolation>()

        // ─── Rule 1: Known Fraud Sender ────────────────────────────────
        // Cannot be overridden by safe patterns.
        if (context.senderIsKnownFraud) {
            return PolicyMatchResult(
                decision = PolicyEngineResult.HIGH_CONFIDENCE_FRAUD,
                violations = emptyList(),
                reason = "Sender is a known fraud number in the database."
            )
        }

        // ─── Rule 2: Malicious URL ─────────────────────────────────────
        // Cannot be overridden by safe patterns.
        if (context.containsUrl && context.urlScanResult == "malicious") {
            return PolicyMatchResult(
                decision = PolicyEngineResult.HIGH_CONFIDENCE_FRAUD,
                violations = emptyList(),
                reason = "Message contains a URL flagged as malicious."
            )
        }

        // ─── Rule 3: Safe Pattern Match (Stage 6) ──────────────────────
        // If the message is a legitimate awareness/security message,
        // bypass the policy violation check to prevent false positives.
        // Example: "SBI: Never share your OTP with anyone."
        if (normalizedText.isNotBlank() && SafePatternMatcher.isSafeMessage(normalizedText)) {
            val matched = SafePatternMatcher.matchedPatterns(normalizedText)
            return PolicyMatchResult(
                decision = PolicyEngineResult.UNKNOWN,
                violations = emptyList(),
                reason = "Safe pattern detected — legitimate awareness message. " +
                         "Matched: ${matched.joinToString(", ") { "'$it'" }}. " +
                         "Forwarding to AI Risk Engine for confirmation."
            )
        }

        // ─── Rule 4: Entity + Forbidden Intent (Policy Violation) ──────
        if (entity != null && intents.isNotEmpty()) {
            for (detectedIntent in intents) {
                if (PolicyKnowledgeBase.isForbidden(entity.category, detectedIntent.intent)) {
                    violations.add(
                        PolicyViolation(
                            entityCategory = entity.category,
                            entityName = entity.name,
                            violatedIntent = detectedIntent.intent,
                            matchedKeyword = detectedIntent.matched,
                            rule = "Entity '${entity.name}' (${entity.category}) " +
                                   "requested forbidden action ${detectedIntent.intent} " +
                                   "(matched: '${detectedIntent.matched}')."
                        )
                    )
                }
            }

            if (violations.isNotEmpty()) {
                val summary = violations.joinToString("; ") { it.rule }
                return PolicyMatchResult(
                    decision = PolicyEngineResult.HIGH_CONFIDENCE_FRAUD,
                    violations = violations,
                    reason = "Policy violation(s): $summary"
                )
            }
        }

        // ─── Rule 5: Context-Boosted Suspicion ─────────────────────────
        // Entity impersonation + suspicious intent + untrusted URL + non-contact sender
        if (entity != null &&
            intents.isNotEmpty() &&
            context.containsUrl &&
            !context.urlIsTrusted &&
            (!context.senderIsContact || context.senderIsHistoricallySuspicious)
        ) {
            val highRiskIntents = setOf(
                ScamIntent.SHARE_OTP,
                ScamIntent.SHARE_CVV,
                ScamIntent.SHARE_UPI_PIN,
                ScamIntent.SHARE_PIN,
                ScamIntent.SHARE_PASSWORD,
                ScamIntent.INSTALL_REMOTE_APP,
                ScamIntent.CRYPTO_PAYMENT,
                ScamIntent.SEND_MONEY
            )
            val hasHighRiskIntent = intents.any { it.intent in highRiskIntents }
            if (hasHighRiskIntent) {
                return PolicyMatchResult(
                    decision = PolicyEngineResult.HIGH_CONFIDENCE_FRAUD,
                    violations = emptyList(),
                    reason = "High-risk intent detected from impersonating entity " +
                             "'${entity.name}' with untrusted URL from non-contact sender."
                )
            }
        }

        // ─── Rule 6: Fallthrough → UNKNOWN ─────────────────────────────
        // Not enough deterministic evidence. Forward to AI Risk Engine.
        return PolicyMatchResult(
            decision = PolicyEngineResult.UNKNOWN,
            violations = emptyList(),
            reason = "No deterministic policy violation found. Forwarding to AI Risk Engine."
        )
    }
}
