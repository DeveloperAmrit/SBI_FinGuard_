package com.example.finguard.engine.policy

import java.text.Normalizer

object TextNormalizer {
    /**
     * Stage 1: Text Normalization
     * Applies lowercase, punctuation removal, unicode/transliteration normalization,
     * and whitespace normalization.
     */
    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""

        // 1. Unicode Normalization (NFD)
        var normalized = Normalizer.normalize(input, Normalizer.Form.NFD)

        // 2. Transliteration (Remove diacritical marks/accents)
        normalized = normalized.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")

        // 3. Lowercase
        normalized = normalized.lowercase()

        // 4. Remove punctuation (Replace with space to avoid word merging)
        normalized = normalized.replace("\\p{Punct}".toRegex(), " ")

        // 5. Whitespace normalization (collapse multiple spaces and trim)
        normalized = normalized.trim().replace("\\s+".toRegex(), " ")

        return normalized
    }
}

