package com.example.finguard.engine

import com.example.finguard.engine.policy.EntityExtractor
import com.example.finguard.engine.policy.IntentExtractor
import com.example.finguard.engine.policy.ScamIntent
import com.example.finguard.engine.policy.TextNormalizer

/**
 * A fast, synchronous fraud check for **live call transcripts**, so the app can
 * warn the user *during* a call rather than only after it ends.
 *
 * It reuses the deterministic policy signals (entity impersonation + high-risk
 * intent) but skips the DB / AI so it can run cheaply on each transcript chunk.
 * It deliberately fires only on a **strong** combination — someone impersonating
 * an institution/authority AND asking for money or credentials — so a legitimate
 * call (e.g. a real "please stay on the line" call) is not flagged. This matches
 * the demo: the lottery "convenience fee" call is caught; the ambiguous police
 * call is left for POE to correlate.
 */
object InCallGuard {

    private val HIGH_RISK: Set<ScamIntent> = setOf(
        ScamIntent.SEND_MONEY,
        ScamIntent.SHARE_OTP,
        ScamIntent.SHARE_UPI_PIN,
        ScamIntent.SHARE_PIN,
        ScamIntent.SHARE_CARD_NUMBER,
        ScamIntent.INSTALL_REMOTE_APP,
        ScamIntent.CRYPTO_PAYMENT
    )

    /** True if the running transcript looks like an active phone scam. */
    fun looksFraudulent(transcript: String): Boolean {
        if (transcript.length < 12) return false
        val norm = TextNormalizer.normalize(transcript)
        val entity = EntityExtractor.extract(norm)
        val highRiskAsk = IntentExtractor.extract(norm).any { it.intent in HIGH_RISK }
        return entity != null && highRiskAsk
    }
}
