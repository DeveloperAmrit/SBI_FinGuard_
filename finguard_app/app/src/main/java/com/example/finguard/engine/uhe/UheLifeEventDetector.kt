package com.example.finguard.engine.uhe

/**
 * UHE — Critical Life-Event Detector (deterministic, regex-based).
 * ================================================================
 *
 * This is the **authoritative** high-distress detector and the core job of the
 * UHE: reliably flag the life events that make a user most vulnerable to
 * financial manipulation, and mark them **HIGH** — every time, on-device, with
 * no dependency on the ML model.
 *
 * Detected categories (each forces HIGH vulnerability in [UheEngine]):
 *   • Loss of life        (death of a family member / close person)
 *   • Divorce
 *   • Breakup
 *   • Financial loss      (bankruptcy, big money loss, loan default)
 *   • Fired / job loss
 *   • Job rejection
 *   • Loss of property    (house/property destroyed, robbery, theft)
 *
 * Matching is regex over lower-cased text, tuned for Indian English + Hinglish.
 * It runs BEFORE the ML classifier so these events are caught even when the
 * TFLite model is unavailable or wrong. Deterministic and explainable by design.
 */
object UheLifeEventDetector {

    enum class LifeEventCategory(val label: String) {
        LOSS_OF_LIFE("loss of life"),
        DIVORCE("divorce"),
        BREAKUP("breakup"),
        FINANCIAL_LOSS("financial loss"),
        JOB_LOSS("fired / job loss"),
        JOB_REJECTION("job rejection"),
        LOSS_OF_PROPERTY("loss of property")
    }

    /** A single detected critical event. */
    data class Event(
        val category: LifeEventCategory,
        val intent: UheIntent,
        val entity: UheEntity,
        val emotion: UheEmotion,
        val matched: String
    )

    private data class Rule(
        val category: LifeEventCategory,
        val intent: UheIntent,
        val entity: UheEntity,
        val emotion: UheEmotion,
        val patterns: List<String>
    )

    // Priority order: most severe first. A family/person word list reused below.
    private const val KIN =
        "(father|mother|papa|mummy|mom|dad|daddy|bhai|behen|brother|sister|wife|husband|" +
        "son|daughter|dada|dadi|nana|nani|uncle|aunty|aunt|grandfather|grandmother|" +
        "beta|beti|maa|baap|pita|patni|pati)"

    private val RULES: List<Pair<Rule, List<Regex>>> = listOf(
        Rule(
            LifeEventCategory.LOSS_OF_LIFE, UheIntent.PERSONAL_LOSS, UheEntity.PERSONAL_LOSS, UheEmotion.SADNESS,
            listOf(
                "\\bpassed away\\b", "\\bpassed on\\b", "\\bpassed out\\b",
                "\\bpassed\\s+away\\b",
                "\\bno longer with us\\b", "\\bis no more\\b", "\\bare no more\\b",
                "\\bdied\\b", "\\bdeath\\b", "\\bexpired\\b", "\\bdemise\\b",
                "\\bfuneral\\b", "\\bcremation\\b", "\\blast rites\\b",
                "\\brest in peace\\b", "\\bmar gaye?\\b", "\\bmar gayi\\b", "\\bmaut\\b",
                "$KIN.{0,20}(passed|died|no more|gone forever|expired|nahi rahe|guzar)",
                "nahi rahe", "nahi rahi", "guzar ga(ye|ya|yi)", "chal basa", "dehant",
                "\\bwe lost (my|our|him|her)\\b", "\\blost (my|our) $KIN\\b"
            )
        ),
        Rule(
            LifeEventCategory.DIVORCE, UheIntent.RELATIONSHIP_PROBLEM, UheEntity.RELATIONSHIP, UheEmotion.SADNESS,
            listOf(
                "\\bdivorce\\b", "\\bdivorced\\b", "\\bdivorcing\\b",
                "filing for divorce", "getting divorced",
                "\\btalaq\\b", "\\btalak\\b",
                "separated from (my )?(wife|husband|spouse|partner)"
            )
        ),
        Rule(
            LifeEventCategory.BREAKUP, UheIntent.RELATIONSHIP_PROBLEM, UheEntity.RELATIONSHIP, UheEmotion.SADNESS,
            listOf(
                "\\bbreakup\\b", "\\bbroke up\\b", "\\bbroken up\\b",
                "(she|he|gf|bf|girlfriend|boyfriend) (left|dumped) me",
                "\\bdumped me\\b", "relationship (ended|is over|khatam)",
                "\\bcheated on me\\b", "chod diya", "chhod diya",
                "rishta (toot|tut)", "breakup ho gaya"
            )
        ),
        Rule(
            LifeEventCategory.JOB_LOSS, UheIntent.JOB_LOSS, UheEntity.EMPLOYMENT, UheEmotion.STRESS,
            listOf(
                "\\bfired\\b", "got fired", "\\blaid off\\b", "\\blayoff\\b", "\\bretrenched\\b",
                "\\bterminated\\b", "\\bsacked\\b",
                "lost (my|his|her) job", "no longer employed", "removed from (my )?job",
                "let go from (my )?job",
                "(naukri|job|kaam).{0,10}(chali gayi|chali gai|chhoot gayi|chhut gayi|gayi|nikal)",
                "nikal diya", "naukri gayi"
            )
        ),
        Rule(
            LifeEventCategory.JOB_REJECTION, UheIntent.JOB_LOSS, UheEntity.EMPLOYMENT, UheEmotion.SADNESS,
            listOf(
                "job rejection", "got rejected", "application (was )?rejected",
                "did ?n[o']?t get the job", "didnt get the job", "not selected",
                "rejected (in|for|from).{0,15}(interview|job|placement|company)",
                "interview (rejected|failed)", "reject kar diya", "placement nahi hua"
            )
        ),
        Rule(
            LifeEventCategory.FINANCIAL_LOSS, UheIntent.FINANCIAL_PRESSURE, UheEntity.FINANCE, UheEmotion.STRESS,
            listOf(
                "lost (all )?(my |our )?money", "lost everything",
                "\\bhuge loss\\b", "\\bbig loss\\b", "\\bmassive loss\\b",
                "\\bbankrupt\\b", "\\bbankruptcy\\b", "went bankrupt",
                "financial(ly)? (ruined|destroyed|devastat)", "\\bruined\\b",
                "loan default", "\\bdefaulted\\b",
                "can ?n[o']?t pay.{0,15}(loan|emi|debt|rent|fees)",
                "cannot pay.{0,15}(loan|emi|debt|rent|fees)",
                "business (failed|loss|shut down|collapsed|doob)",
                "\\bdiwaliya\\b", "\\bkangaal\\b", "paisa (doob|dub) gaya", "sab paisa (chala gaya|gaya)"
            )
        ),
        Rule(
            LifeEventCategory.LOSS_OF_PROPERTY, UheIntent.FINANCIAL_PRESSURE, UheEntity.FINANCE, UheEmotion.STRESS,
            listOf(
                "house (burned|burnt|destroyed|gone)", "lost (my|our) (house|home|property|land|shop)",
                "\\brobbed\\b", "\\brobbery\\b", "\\bburglary\\b", "\\bburgled\\b",
                "everything (was )?stolen", "got robbed",
                "ghar (loot|lut)", "chori ho ga(ya|yi)", "loot liya",
                "flood (destroyed|washed away)", "fire (destroyed|burned)"
            )
        )
    ).map { rule -> rule to rule.patterns.map { Regex(it, RegexOption.IGNORE_CASE) } }

    /**
     * Detect all distinct critical life events in [text] (priority-ordered).
     * Empty when none of the high-distress categories are present.
     */
    fun detect(text: String): List<Event> {
        val tl = text.lowercase()
        val out = LinkedHashMap<LifeEventCategory, Event>()
        for ((rule, regexes) in RULES) {
            for (r in regexes) {
                val m = r.find(tl)
                if (m != null) {
                    out[rule.category] = Event(rule.category, rule.intent, rule.entity, rule.emotion, m.value.trim())
                    break
                }
            }
        }
        return out.values.toList()
    }

    /** True when [text] contains any high-distress critical life event. */
    fun isCritical(text: String): Boolean = detect(text).isNotEmpty()
}
