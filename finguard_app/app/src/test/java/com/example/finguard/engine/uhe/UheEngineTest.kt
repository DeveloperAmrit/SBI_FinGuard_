package com.example.finguard.engine.uhe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the pure (non-Android) UHE components: the critical life-event
 * detector, the Layer-4 policy engine, the entity extractor, and the keyword
 * rule layer. UHE is fully regex/keyword based (no ML model), so every path is
 * covered here in plain JVM unit tests.
 *
 * Policy ground-truth values match the reference `policy_engine/policy.py`.
 */
class UheEngineTest {

    // ── Layer 0 — critical life-event detector (always the 7 HIGH categories) ─

    @Test fun lifeEvent_lossOfLife_fatherPassed() {
        val ev = UheLifeEventDetector.detect("Sorry to say but your father passed away this morning")
        assertTrue(ev.any { it.category == UheLifeEventDetector.LifeEventCategory.LOSS_OF_LIFE })
        assertEquals(UheIntent.PERSONAL_LOSS, ev.first().intent)
    }

    @Test fun lifeEvent_lossOfLife_passedOut() {
        // the exact screenshot case that previously scored LOW
        assertTrue(UheLifeEventDetector.isCritical("your father passed out this morning"))
    }

    @Test fun lifeEvent_divorce_breakup_fired_rejection_property_financial() {
        val cat = UheLifeEventDetector.LifeEventCategory
        assertTrue(UheLifeEventDetector.detect("we are getting a divorce").any { it.category == cat.DIVORCE })
        assertTrue(UheLifeEventDetector.detect("my girlfriend broke up with me").any { it.category == cat.BREAKUP })
        assertTrue(UheLifeEventDetector.detect("I got fired from my job today").any { it.category == cat.JOB_LOSS })
        assertTrue(UheLifeEventDetector.detect("I got rejected in the interview").any { it.category == cat.JOB_REJECTION })
        assertTrue(UheLifeEventDetector.detect("our house burned down last night").any { it.category == cat.LOSS_OF_PROPERTY })
        assertTrue(UheLifeEventDetector.detect("I lost all my money, went bankrupt").any { it.category == cat.FINANCIAL_LOSS })
    }

    @Test fun lifeEvent_hinglish() {
        assertTrue(UheLifeEventDetector.isCritical("papa guzar gaye"))
        assertTrue(UheLifeEventDetector.isCritical("meri naukri chali gayi"))
    }

    @Test fun lifeEvent_normalTextIsNotCritical() {
        assertFalse(UheLifeEventDetector.isCritical("Going out with friends today, feeling great"))
        assertFalse(UheLifeEventDetector.isCritical("I passed the exam and got a new job offer"))
    }

    // ── Layer 4 — policy engine (matches policy.py evaluate_intents) ──────────

    @Test fun policy_jobLoss_plus_financial_medium_stress() {
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(
                IntentHypothesis(UheIntent.JOB_LOSS, 0.89f),
                IntentHypothesis(UheIntent.FINANCIAL_PRESSURE, 0.71f)
            ),
            emotion = UheEmotion.STRESS, severity = Severity.MEDIUM, confidence = 0.89f
        )
        assertEquals(74, ctx.distressScore)
        assertEquals(VulnerabilityLevel.HIGH, ctx.level)
        assertEquals(
            listOf(UheIntent.JOB_LOSS, UheIntent.FINANCIAL_PRESSURE),
            ctx.detectedFactors
        )
    }

    @Test fun policy_personalLoss_high_sadness_bankersRounding() {
        // raw 72.5 must round to 72 (round-half-to-even), not 73
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(IntentHypothesis(UheIntent.PERSONAL_LOSS, 0.97f)),
            emotion = UheEmotion.SADNESS, severity = Severity.HIGH, confidence = 0.97f
        )
        assertEquals(72, ctx.distressScore)
        assertEquals(VulnerabilityLevel.HIGH, ctx.level)
    }

    @Test fun policy_normal_positive_low_clampsToZero() {
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(IntentHypothesis(UheIntent.NORMAL, 0.90f)),
            emotion = UheEmotion.POSITIVE, severity = Severity.LOW, confidence = 0.90f
        )
        assertEquals(0, ctx.distressScore)
        assertEquals(VulnerabilityLevel.LOW, ctx.level)
    }

    @Test fun policy_financialPressure_medium_anxiety() {
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(IntentHypothesis(UheIntent.FINANCIAL_PRESSURE, 0.95f)),
            emotion = UheEmotion.ANXIETY, severity = Severity.MEDIUM, confidence = 0.95f
        )
        assertEquals(42, ctx.distressScore)   // 40 + anxiety(5)*0.5 = 42.5 -> 42
        assertEquals(VulnerabilityLevel.MEDIUM, ctx.level)
    }

    @Test fun policy_health_medium_fear() {
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(IntentHypothesis(UheIntent.HEALTH_PROBLEM, 0.80f)),
            emotion = UheEmotion.FEAR, severity = Severity.MEDIUM, confidence = 0.80f
        )
        assertEquals(40, ctx.distressScore)   // 35 + fear(10)*0.5 = 40
        assertEquals(VulnerabilityLevel.MEDIUM, ctx.level)
    }

    @Test fun policy_multiIntent_high_severity_clampsTo100() {
        val ctx = UhePolicyEngine.evaluate(
            intents = listOf(
                IntentHypothesis(UheIntent.JOB_LOSS, 0.89f),
                IntentHypothesis(UheIntent.FINANCIAL_PRESSURE, 0.85f)
            ),
            emotion = UheEmotion.STRESS, severity = Severity.HIGH, confidence = 0.89f
        )
        assertEquals(100, ctx.distressScore)  // 49 + 56 + 2.5 -> min(.,100)
        assertEquals(VulnerabilityLevel.HIGH, ctx.level)
    }

    // ── Layer 3 — entity extractor (matches entity.py) ───────────────────────

    @Test fun entity_job_and_loan_ranksFinanceThenEmployment() {
        val hits = UheEntityExtractor.extractEntities("My job is gone and I have loan pressure")
        assertEquals(UheEntity.FINANCE, hits[0].entity)
        assertEquals(0.94f, hits[0].confidence, 0.001f)
        assertEquals(UheEntity.EMPLOYMENT, hits[1].entity)
        assertEquals(0.72f, hits[1].confidence, 0.001f)
    }

    @Test fun entity_positiveContext_suppressesMatches() {
        // "loan finally closed, free at last" -> recovery context, no distress entity
        val hits = UheEntityExtractor.extractEntities("loan finally closed, free at last")
        assertTrue(hits.isEmpty())
        assertEquals(UheEntity.GENERAL_DISTRESS, UheEntityExtractor.extractPrimary("loan finally closed, free at last").entity)
    }

    @Test fun entity_passedAway_reproducesReferenceSuppressionQuirk() {
        // "passed" is a positive negator in the reference, so personal_loss is
        // down-weighted: 0.94 * 0.45 = 0.42 (parity with entity.py).
        val hit = UheEntityExtractor.extractPrimary("My father passed away")
        assertEquals(UheEntity.PERSONAL_LOSS, hit.entity)
        assertEquals(0.42f, hit.confidence, 0.001f)
    }

    // ── Layer 3 — rule fallback (matches test.py predict_rules/check_negation) ─

    @Test fun rules_detectJobLossAndFinancialPressure() {
        val p = UheTextRules.predict("Bhai meri naukri chali gayi, loan ka pressure hai")
        val intents = p.intents.map { it.intent }
        assertTrue(intents.contains(UheIntent.JOB_LOSS))
        assertTrue(intents.contains(UheIntent.FINANCIAL_PRESSURE))
        assertEquals(UheEmotion.STRESS, p.emotion)
    }

    @Test fun rules_negationFlipsToPositive() {
        // Matches the reference NEGATION_RE (negation word + a distress keyword
        // like "tension" within 30 chars). Note the reference does NOT match
        // "stressed" (only the bare word "stress"), so we use "tension" here.
        val (emo, conf) = UheTextRules.checkNegation("no job tension now, finally relaxed", UheEmotion.STRESS)
        assertEquals(UheEmotion.POSITIVE, emo)
        assertTrue(conf != null && conf >= 0.75f)
    }

    @Test fun severity_highOnCatastrophicWording() {
        assertEquals(Severity.HIGH, UheTextRules.inferSeverity("everything is finished, khatam"))
        assertEquals(Severity.LOW, UheTextRules.inferSeverity("feeling peaceful and fine now"))
    }
}
