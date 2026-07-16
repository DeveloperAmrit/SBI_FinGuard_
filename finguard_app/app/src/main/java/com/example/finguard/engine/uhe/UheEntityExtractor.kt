package com.example.finguard.engine.uhe

/**
 * UHE Layer 3 — Rule-based Entity Extractor (on-device, deterministic).
 *
 * Direct Kotlin port of the reference `policy_engine/entity.py` (v2: expanded
 * Hinglish + positive suppressor). Entities are the broad life-area of a
 * situation (employment, finance, relationship, personal_loss, health).
 *
 * Why rules here (and ML for intent/emotion)? Entities are stable, high-recall
 * categories that benefit from explainable, predictable matching — while the
 * *meaning* inside a category (job lost vs. job found) needs the language
 * model. This mirrors the pipeline's documented hybrid design.
 *
 * All matching is regex over lower-cased text, tuned for Indian English +
 * Hinglish. A positive/recovery context down-weights matches so "loan finally
 * closed" doesn't read as financial distress.
 */
object UheEntityExtractor {

    // Ordered to match the reference LEXICONS dict iteration order.
    private val LEXICONS: List<Pair<UheEntity, List<Regex>>> = listOf(
        UheEntity.EMPLOYMENT to listOf(
            "\\bjob\\b", "\\bfired\\b", "\\blaid off\\b", "\\blayoff\\b",
            "\\bterminated\\b", "\\bunemployed\\b", "\\bsacked\\b",
            "\\bpink slip\\b",
            "naukri", "n[o]?kri", "nau[ck]ri",
            "nikal diya", "nikala",
            "chali gayi", "chali gai", "chhoot gayi",
            "kaam.*chala gaya", "job.*gay[ia]"
        ),
        UheEntity.FINANCE to listOf(
            "\\bemi\\b", "\\bloan\\b", "\\bdebt\\b", "\\bcredit\\b",
            "\\bmoney\\b", "\\bbank\\b", "\\bdues\\b",
            "payment.*fail", "\\bsavings\\b", "\\bbounce\\b", "\\brecovery\\b",
            "credit score",
            "karz[aa]?", "\\bpaise\\b", "\\bpaisa\\b",
            "loan.*pressure", "emi.*pressure",
            "bank.*call", "cheque.*bounce",
            "rent.*nahi", "fees.*nahi",
            "paise.*khatam", "paisa.*nahi",
            "kharcha.*nahi"
        ),
        UheEntity.RELATIONSHIP to listOf(
            "\\bbreakup\\b", "\\bdivorce\\b", "\\bgf\\b", "\\bbf\\b",
            "\\bwife\\b", "\\bhusband\\b", "\\bmarriage\\b", "\\bshaadi\\b",
            "\\bfamily\\b", "\\bfighting\\b", "\\bjhagda\\b",
            "chod diya", "t[o]?o?t gay[ia]",
            "tala[kq]"
        ),
        UheEntity.PERSONAL_LOSS to listOf(
            "\\bpassed away\\b", "\\bdied\\b", "\\bdeath\\b", "\\baccident\\b",
            "nahi rahe", "guzar gaye", "death ho gay[ia]",
            "father.*\\b(gone|dead|passed)",
            "mother.*\\b(gone|dead|passed)",
            "\\bpapa\\b", "\\bmummy\\b"
        ),
        UheEntity.HEALTH to listOf(
            "\\bhospital\\b", "\\billness\\b", "\\bsurgery\\b", "\\bdiagnosed\\b",
            "\\bmedical\\b", "\\bemergency\\b", "\\boperation\\b", "\\bdoctor\\b",
            "\\bcancer\\b", "\\bicu\\b",
            "hospital.*mein", "health.*kharab", "bimari"
        )
    ).map { (e, pats) -> e to pats.map { Regex(it) } }

    // Positive / recovery cues that suppress false-positive distress matches.
    private val POSITIVE_NEGATORS = listOf(
        "\\b(job|naukri).{0,20}(got|mil gayi|offer|promot|increment|hike)",
        "\\b(loan|emi|karza).{0,20}(clear|closed|khatam|paid|free|done)",
        "\\b(divorce|shaadi).{0,20}(done|completed|fix|peaceful|happy)",
        "\\bhealth.*\\b(normal|good|recovered|clear|fine)\\b",
        "(promot|hired|selected|passed|recovered|clear|free|relief)",
        "(mil gaya|ho gaya|achha|badhiya|khush)"
    ).map { Regex(it) }

    private fun isPositiveContext(textL: String): Boolean =
        POSITIVE_NEGATORS.any { it.containsMatchIn(textL) }

    /** Entities that get down-weighted in a positive/recovery context. */
    private val SUPPRESSIBLE = setOf(
        UheEntity.EMPLOYMENT, UheEntity.FINANCE, UheEntity.RELATIONSHIP,
        UheEntity.HEALTH, UheEntity.PERSONAL_LOSS
    )

    data class EntityHit(val entity: UheEntity, val confidence: Float)

    /**
     * Extract all matched entities with confidences, ranked descending.
     * Confidence rises with the number of distinct pattern hits and is
     * dampened in a positive/recovery context.
     */
    fun extractEntities(text: String): List<EntityHit> {
        val textL = text.lowercase()
        val positive = isPositiveContext(textL)
        val hits = mutableListOf<EntityHit>()

        for ((entity, patterns) in LEXICONS) {
            var matched = 0
            for (p in patterns) if (p.containsMatchIn(textL)) matched++
            if (matched > 0) {
                var conf = minOf(0.5f + matched * 0.22f, 0.95f)
                if (positive && entity in SUPPRESSIBLE) conf *= 0.45f
                if (conf >= 0.35f) {
                    hits.add(EntityHit(entity, round2(conf)))
                }
            }
        }
        return hits.sortedByDescending { it.confidence }
    }

    /** Primary entity, or general_distress@0.55 when nothing matched. */
    fun extractPrimary(text: String): EntityHit =
        extractEntities(text).firstOrNull() ?: EntityHit(UheEntity.GENERAL_DISTRESS, 0.55f)

    private fun round2(v: Float): Float = Math.round(v * 100f) / 100f
}
