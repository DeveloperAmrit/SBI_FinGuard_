package com.example.finguard.engine.uhe

/**
 * UHE Layer 3 — Rule-based intent/emotion/severity fallback + correction layer.
 *
 * Kotlin port of the rule paths in the reference `model_training/test.py`
 * (predict_rules, check_negation, severity heuristics). Two jobs:
 *
 *  1. **Fallback** — when the TFLite model is unavailable (first launch, OOM,
 *     missing asset) this produces intent + emotion from keyword matching so
 *     the engine still works. Mirrors the ASE MobileBERT→heuristic pattern.
 *  2. **Correction** — even when the model runs, these rules apply negation
 *     handling, a low-confidence emotion fallback, and severity inference on
 *     top of the ML output (the pipeline's "hybrid ML + rule correction").
 *
 * All matching is lower-cased keyword / regex, tuned for English + Hinglish.
 */
object UheTextRules {

    private val INTENT_KEYWORDS: List<Pair<UheIntent, List<String>>> = listOf(
        UheIntent.JOB_LOSS to listOf(
            "job", "naukri", "fired", "laid off", "terminated", "nikal diya",
            "chali gayi", "unemployed", "sacked", "pink slip", "resign", "layoff"
        ),
        UheIntent.FINANCIAL_PRESSURE to listOf(
            "emi", "loan", "debt", "karza", "paise", "dues", "credit", "bank",
            "salary delay", "rent", "fees", "udhaar", "cheque bounce", "cibil", "recovery"
        ),
        UheIntent.RELATIONSHIP_PROBLEM to listOf(
            "breakup", "divorce", "gf", "bf", "wife", "husband", "shaadi",
            "jhagda", "fighting", "talak", "talaq", "separated"
        ),
        UheIntent.PERSONAL_LOSS to listOf(
            "passed away", "died", "death", "nahi rahe", "accident",
            "guzar gaye", "maa nahi", "papa nahi"
        ),
        UheIntent.HEALTH_PROBLEM to listOf(
            "hospital", "illness", "surgery", "medical", "doctor", "diagnosed",
            "icu", "cancer", "heart attack", "operation", "admit"
        )
    )

    private val EMOTION_KEYWORDS: List<Pair<UheEmotion, List<String>>> = listOf(
        UheEmotion.STRESS to listOf("stress", "pressure", "tension", "tenshan", "pressure hai", "tension hai"),
        UheEmotion.SADNESS to listOf("sad", "crying", "ro", "low", "dukhi", "nani rahe", "chala gaya", "tut gayi", "akela", "alone"),
        UheEmotion.FEAR to listOf("fear", "scared", "darr", "dar", "dhamki", "scare"),
        UheEmotion.ANXIETY to listOf("anxiety", "worry", "tension", "nervous", "kya hoga", "kaise", "worried", "panic"),
        UheEmotion.HOPELESS to listOf("finished", "khatam", "nothing left", "hopeless", "thak gaya", "haar maan", "akela", "sab khatam", "life se haar", "over"),
        UheEmotion.POSITIVE to listOf("good", "great", "happy", "promoted", "achha", "best", "recovered", "clear", "free", "mil gaya", "fix ho gayi", "finally", "relief", "offer", "hike", "normal", "peaceful", "relaxed", "all good", "fine")
    )

    private val NEGATION_RE = Regex(
        "\\b(not|no|never|n't|nahi|nai|mat|without|no longer|no more|not anymore)\\b.{0,30}\\b(stress|tense|worry|anxious|fear|scared|sad|depress|hopeless|pressure|tension)\\b",
        RegexOption.IGNORE_CASE
    )
    private val POSITIVE_RECOVERY_RE = Regex(
        "\\b(clear|free|closed|done|recovered|normal|good|great|happy|promot|hired|offer|hike|fix|relief|relaxed)\\b",
        RegexOption.IGNORE_CASE
    )

    private val DISTRESS_EMOTIONS = setOf(
        UheEmotion.STRESS, UheEmotion.SADNESS, UheEmotion.FEAR, UheEmotion.ANXIETY, UheEmotion.HOPELESS
    )

    data class RulePrediction(
        val intents: List<IntentHypothesis>,
        val emotion: UheEmotion,
        val emotionConfidence: Float
    )

    /**
     * Negation / recovery correction. Returns a corrected emotion + confidence
     * when a distress emotion is actually negated or in a recovery context,
     * else (emotion, null) to signal "no change".
     */
    fun checkNegation(text: String, emotion: UheEmotion): Pair<UheEmotion, Float?> {
        val tl = text.lowercase()
        if (emotion in DISTRESS_EMOTIONS) {
            if (NEGATION_RE.containsMatchIn(tl)) return UheEmotion.POSITIVE to 0.78f
            if (POSITIVE_RECOVERY_RE.containsMatchIn(tl)) {
                val distressHit = EMOTION_KEYWORDS.any { (emo, kws) ->
                    emo in DISTRESS_EMOTIONS && kws.any { tl.contains(it) }
                }
                if (!distressHit) return UheEmotion.POSITIVE to 0.75f
            }
        }
        return emotion to null
    }

    /** Pure rule-based intent+emotion prediction (Layer 3 ML fallback). */
    fun predict(text: String): RulePrediction {
        val tl = text.lowercase()

        // intents by keyword hit count
        val intentScores = INTENT_KEYWORDS
            .map { (intent, kws) -> intent to kws.count { tl.contains(it) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }

        val intents = if (intentScores.isNotEmpty()) {
            intentScores.take(2).mapIndexed { i, (intent, _) ->
                IntentHypothesis(intent, if (i == 0) 0.75f else 0.60f)
            }
        } else {
            listOf(IntentHypothesis(UheIntent.GENERAL_DISTRESS, 0.55f))
        }

        // emotion by keyword hit count
        val emotionScores = EMOTION_KEYWORDS
            .map { (emo, kws) -> emo to kws.count { tl.contains(it) } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }

        var emotion = emotionScores.firstOrNull()?.first ?: UheEmotion.NEUTRAL
        var emotionConf = if (emotionScores.isNotEmpty()) 0.72f else 0.55f

        val (negEmo, negConf) = checkNegation(text, emotion)
        if (negConf != null) { emotion = negEmo; emotionConf = negConf }

        return RulePrediction(intents, emotion, emotionConf)
    }

    // High-intensity phrases → severity HIGH; recovery cues → severity LOW.
    private val HIGH_STRESS_PHRASES = listOf(
        "cannot", "can't", "nahi ho raha", "killing", "finished", "khatam",
        "mar gaya", "drowning", "bahut tension", "bahut stress",
        "too much pressure", "can't handle", "handle nahi", "control nahi"
    )
    private val LOW_STRESS_PHRASES = listOf(
        "good", "better", "achha", "promot", "clear", "recover",
        "peaceful", "relax", "free", "normal", "fine"
    )

    fun inferSeverity(text: String): Severity {
        val tl = text.lowercase()
        return when {
            HIGH_STRESS_PHRASES.any { tl.contains(it) } -> Severity.HIGH
            LOW_STRESS_PHRASES.any { tl.contains(it) }  -> Severity.LOW
            else                                        -> Severity.MEDIUM
        }
    }
}
