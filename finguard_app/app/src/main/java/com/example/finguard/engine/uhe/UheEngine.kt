package com.example.finguard.engine.uhe

import android.content.Context
import android.util.Log
import com.example.finguard.util.UheLogger

/**
 * UHE — User Health Engine · orchestrator (Layers 2→3→4).
 * ======================================================
 *
 * Single public entry point: [getVulnerabilityContext]. Given one piece of
 * user text it returns a structured [VulnerabilityContext] describing how
 * emotionally/situationally vulnerable the user currently appears — nothing
 * more. It never warns, blocks, or persists raw text.
 *
 * ### Fully deterministic (regex / keyword) — no ML model
 * Detection is 100% rule-based, like the ASE Layer-5 policy engine, so results
 * are explainable and reproducible on every device:
 *
 * 0. **[UheLifeEventDetector]** runs FIRST. If it finds a critical high-distress
 *    life event (loss of life, divorce, breakup, financial loss, fired/job loss,
 *    job rejection, loss of property) the context is forced to **HIGH** — this
 *    is the UHE's core job and never depends on anything else.
 * 1. Otherwise Layer 3 runs: entities via [UheEntityExtractor], intent + emotion
 *    via [UheTextRules] (keyword rules), plus negation correction and
 *    entity→intent boosting for multi-intent situations, then severity + fused
 *    confidence.
 * 2. Layer 4 ([UhePolicyEngine]) turns the structured situation into the 0–100
 *    score and band.
 *
 * ### Privacy
 * The raw `text` is used only inside this call and is never stored or attached
 * to the returned context. The latest result published to
 * [UheContextHolder] contains structured signals only.
 */
object UheEngine {

    private const val TAG = "UheEngine"

    // entity → the intent it implies (for multi-intent boosting)
    private val ENTITY_INTENT = mapOf(
        UheEntity.EMPLOYMENT    to UheIntent.JOB_LOSS,
        UheEntity.FINANCE       to UheIntent.FINANCIAL_PRESSURE,
        UheEntity.RELATIONSHIP  to UheIntent.RELATIONSHIP_PROBLEM,
        UheEntity.HEALTH        to UheIntent.HEALTH_PROBLEM,
        UheEntity.PERSONAL_LOSS to UheIntent.PERSONAL_LOSS
    )

    /**
     * Full UHE pipeline for one text.
     *
     * @param context   Android context (for the UHE log stream)
     * @param text      raw user-associated text (used transiently, never stored)
     * @param publish   if true, publishes the result to [UheContextHolder]
     */
    fun getVulnerabilityContext(
        context: Context,
        text: String,
        publish: Boolean = true
    ): VulnerabilityContext {
        if (text.isBlank()) return VulnerabilityContext.safeDefault()
        // Privacy: log only a coarse length, never the content itself.
        UheLogger.info(context, UheLogger.CAPTURE,
            "📥 Text received for on-device analysis",
            "chars=${text.length}")
        return try {
            // ── Authoritative high-distress detection (deterministic) ────────
            // Critical life events are caught here FIRST and forced to HIGH,
            // independent of the ML model. This is the UHE's core job.
            val critical = UheLifeEventDetector.detect(text)
            val ctx = if (critical.isNotEmpty()) {
                buildCriticalContext(context, critical)
            } else {
                val l3 = layer3Analyze(context, text)
                UhePolicyEngine.evaluate(l3.intents, l3.emotion, l3.severity, l3.confidence)
            }
            if (publish) UheContextHolder.update(ctx)

            val factors = ctx.detectedFactors.joinToString(", ") { it.key }
            val breakdown = ctx.breakdown.joinToString("; ") { "${it.intent.key}=${it.contribution}" }
            UheLogger.log(context, UheLogger.L4_POLICY, levelToLogLevel(ctx.level),
                "🩺 Vulnerability ${ctx.level} — distress score ${ctx.distressScore}/100",
                "factors=[$factors] | emotion=${ctx.emotion.key} | severity=${ctx.severity.key} | " +
                        "conf=${ctx.confidence} | breakdown=$breakdown")

            Log.d(TAG, "UHE score=${ctx.distressScore} level=${ctx.level} " +
                    "factors=${ctx.detectedFactors.map { it.key }} critical=${critical.isNotEmpty()}")
            ctx
        } catch (e: Exception) {
            Log.w(TAG, "UHE pipeline error: ${e.message}")
            UheLogger.error(context, UheLogger.SYSTEM, "⚠ UHE pipeline error — returned safe default",
                "error=${e.message}")
            VulnerabilityContext.safeDefault()
        }
    }

    /**
     * Vulnerability score floor for any detected critical life event. Guarantees
     * these events land firmly in the HIGH band regardless of the additive
     * policy math (e.g. a lone breakup would otherwise score MEDIUM).
     */
    private const val CRITICAL_FLOOR = 75

    /**
     * Build a forced-HIGH context from one or more detected critical life
     * events. Bypasses the ML/rule fusion so the result is deterministic. Emits
     * the Layer-3 stage logs so the monitor shows the reasoning.
     */
    private fun buildCriticalContext(
        context: Context,
        events: List<UheLifeEventDetector.Event>
    ): VulnerabilityContext {
        val categories = events.joinToString(", ") { it.category.label }

        UheLogger.warn(context, UheLogger.L3_ENTITY,
            "🔍 Critical life event detected — $categories",
            events.joinToString(" | ") { "${it.category.label}: \"${it.matched}\" → ${it.entity.key}" })

        val hyps = events.map { IntentHypothesis(it.intent, 0.9f) }.distinctBy { it.intent }
        val emotion = events.first().emotion

        UheLogger.warn(context, UheLogger.L3_SITUATION,
            "🧠 High-distress life event (deterministic detector)",
            "events=[$categories] | intents=${hyps.joinToString(", ") { it.intent.key }} | " +
                    "emotion=${emotion.key} | severity=high | via=life_event")

        val base = UhePolicyEngine.evaluate(hyps, emotion, Severity.HIGH, 0.9f)
        return base.copy(
            distressScore = maxOf(base.distressScore, CRITICAL_FLOOR),
            level = VulnerabilityLevel.HIGH
        )
    }

    /** Map a vulnerability level to a log level purely for dot-color emphasis. */
    private fun levelToLogLevel(level: VulnerabilityLevel): String = when (level) {
        VulnerabilityLevel.HIGH   -> UheLogger.ERROR
        VulnerabilityLevel.MEDIUM -> UheLogger.WARN
        VulnerabilityLevel.LOW    -> UheLogger.INFO
    }

    /** Layer 3 — situation understanding (regex entity + keyword intent/emotion). */
    internal fun layer3Analyze(context: Context, text: String): Layer3Result {
        val entities = UheEntityExtractor.extractEntities(text)
        val primary  = UheEntityExtractor.extractPrimary(text)

        UheLogger.info(context, UheLogger.L3_ENTITY,
            "🔍 Entity extraction — primary: ${primary.entity.key}",
            if (entities.isEmpty()) "no entity matched → general_distress"
            else entities.joinToString(", ") { "${it.entity.key}(${it.confidence})" })

        // intent + emotion: deterministic keyword rules (ASE Layer-5-style policy)
        val rp = UheTextRules.predict(text)
        var intents: List<IntentHypothesis> = rp.intents
        var emotion: UheEmotion = rp.emotion
        var emotionConf: Float = rp.emotionConfidence
        var resolvedBy = "rules"

        UheLogger.info(context, UheLogger.L3_SITUATION,
            "🧠 Intent + emotion via keyword rules",
            "intents=${intents.joinToString(", ") { "${it.intent.key}(${it.confidence})" }} | " +
                    "emotion=${emotion.key}($emotionConf) | via=$resolvedBy")

        // negation / recovery correction
        val (negEmo, negConf) = UheTextRules.checkNegation(text, emotion)
        if (negConf != null && negEmo != emotion) {
            emotion = negEmo; emotionConf = negConf; resolvedBy += "+negation"
        }

        // multi-intent via entity boosting
        val intentMap = LinkedHashMap<UheIntent, Float>()
        for (h in intents) intentMap[h.intent] = h.confidence
        for (hit in entities) {
            val mapped = ENTITY_INTENT[hit.entity] ?: continue
            val boosted = round3(hit.confidence * 0.8f)
            if ((intentMap[mapped] ?: -1f) < boosted) {
                intentMap[mapped] = boosted
                if (!resolvedBy.contains("entity_boost")) resolvedBy += "+entity_boost"
            }
        }

        // filter → keep >=0.15 or the top; drop normal/general_distress unless sole
        val topIntent = intentMap.maxByOrNull { it.value }?.key
        var ranked = intentMap.entries
            .filter { it.value >= 0.15f || it.key == topIntent }
            .map { IntentHypothesis(it.key, it.value) }
        val nonFiller = ranked.filter { it.intent != UheIntent.NORMAL && it.intent != UheIntent.GENERAL_DISTRESS }
        if (nonFiller.isNotEmpty()) ranked = nonFiller
        ranked = ranked.sortedByDescending { it.confidence }.take(2)
        if (ranked.isEmpty()) ranked = listOf(IntentHypothesis(UheIntent.GENERAL_DISTRESS, 0.55f))

        val intentConf = ranked.first().confidence
        val severity = UheTextRules.inferSeverity(text)
        val fusedConf = round3(primary.confidence * 0.5f + intentConf * 0.3f + emotionConf * 0.2f)
        if (fusedConf < 0.65f || primary.entity == UheEntity.GENERAL_DISTRESS) resolvedBy += "+escalate"

        UheLogger.info(context, UheLogger.L3_SITUATION,
            "🧩 Situation fused — ${ranked.joinToString(" + ") { it.intent.key }}, ${emotion.key}",
            "factors=${ranked.joinToString(", ") { "${it.intent.key}(${it.confidence})" }} | " +
                    "severity=${severity.key} | fused_conf=$fusedConf | resolved_by=$resolvedBy")

        return Layer3Result(
            primaryEntity = primary.entity,
            secondaryEntities = entities.drop(1).take(2).map { it.entity },
            intents = ranked,
            emotion = emotion,
            emotionConfidence = emotionConf,
            severity = severity,
            confidence = fusedConf,
            resolvedBy = resolvedBy
        )
    }

    private fun round3(v: Float): Float = Math.round(v * 1000f) / 1000f
}
