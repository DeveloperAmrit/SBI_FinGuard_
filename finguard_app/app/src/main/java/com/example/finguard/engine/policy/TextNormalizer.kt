package com.example.finguard.engine.policy

import java.text.Normalizer

/**
 * Stage 1 — Text Normalization (Deterministic Policy Violation Engine)
 *
 * Prepares raw message text for downstream entity/intent/context extraction
 * and policy matching by applying a deterministic normalization pipeline.
 *
 * Pipeline order:
 *  1. Null / blank guard
 *  2. Zero-width & invisible character removal
 *  3. Unicode normalization (NFD)
 *  4. Diacritical mark removal (transliteration)
 *  5. Devanagari to Latin transliteration (Hindi scam messages)
 *  6. Homoglyph / leet-speak normalization
 *  7. Emoji & symbol stripping
 *  8. Lowercase
 *  9. Punctuation removal (replaced with space to avoid word merge)
 * 10. Whitespace collapse & trim
 * 11. Repeated character collapse (e.g. "urgenttt" → "urgent")
 */
object TextNormalizer {

    // ── Homoglyph / Leet-speak map ──────────────────────────────────────
    // Maps visually similar characters & common substitutions back to ASCII.
    // Covers: leet-speak, Cyrillic look-alikes, fullwidth Latin, and common
    // Unicode confusables used by scammers to evade keyword filters.
    private val homoglyphMap: Map<Char, Char> = buildMap {
        // Leet-speak digits
        put('0', 'o')
        put('1', 'l')
        put('3', 'e')
        put('4', 'a')
        put('5', 's')
        put('7', 't')
        put('8', 'b')

        // Symbol substitutions
        put('@', 'a')
        put('$', 's')

        // Cyrillic look-alikes (lowercase)
        put('\u0430', 'a') // а
        put('\u0435', 'e') // е
        put('\u043E', 'o') // о
        put('\u0440', 'p') // р
        put('\u0441', 'c') // с
        put('\u0443', 'u') // у (Cyrillic у)
        put('\u0445', 'x') // х

        // Fullwidth Latin → ASCII (A-Z mapped to a-z, 0-9)
        for (c in '\uFF21'..'\uFF3A') put(c, 'a' + (c - '\uFF21'))  // Ａ–Ｚ
        for (c in '\uFF41'..'\uFF5A') put(c, 'a' + (c - '\uFF41'))  // ａ–ｚ
    }

    // ── Devanagari → Latin phonetic map ─────────────────────────────────
    // Common Hindi words used in Indian banking scams transliterated to
    // their Latin equivalents so downstream keyword matching works uniformly.
    private val devanagariWordMap: Map<String, String> = mapOf(
        "खाता" to "khata",       // account
        "बैंक" to "bank",
        "पैसा" to "paisa",       // money
        "पैसे" to "paise",       // money (plural)
        "ओटीपी" to "otp",
        "लिंक" to "link",
        "सत्यापन" to "verification",
        "सत्यापित" to "verify",
        "तुरंत" to "turant",     // urgent / immediately
        "जल्दी" to "jaldi",     // quickly
        "कार्ड" to "card",
        "पासवर्ड" to "password",
        "ब्लॉक" to "block",
        "निलंबित" to "suspended",
        "अपडेट" to "update",
        "क्लिक" to "click",
        "रिफंड" to "refund",
        "इनाम" to "prize",       // prize / reward
        "जीत" to "win",
        "लॉटरी" to "lottery"
    )

    // ── Zero-width / invisible characters ───────────────────────────────
    private val invisibleCharsRegex = Regex(
        "[\u200B\u200C\u200D\u200E\u200F\uFEFF\u00AD\u034F\u061C\u115F\u1160\u17B4\u17B5\u180E]"
    )

    // ── Emoji regex (covers most common emoji ranges) ───────────────────
    private val emojiRegex = Regex(
        "[" +
            "\u2600-\u27BF" +          // Misc symbols & dingbats
            "\uD83C\uDF00-\uD83D\uDDFF" + // Misc symbols & pictographs
            "\uD83D\uDE00-\uD83D\uDE4F" + // Emoticons
            "\uD83D\uDE80-\uD83D\uDEFF" + // Transport & map symbols
            "\uD83E\uDD00-\uD83E\uDDFF" + // Supplemental symbols
            "\u2702-\u27B0" +          // Dingbats
            "\u24C2-\u24FF" +          // Enclosed chars
            "\uD83C\uDDE0-\uD83C\uDDFF" + // Flags
            "\uD83C\uDFF0-\uD83C\uDFFF" + // Additional misc
            "]"
    )

    // ── Repeated-char collapse ──────────────────────────────────────────
    // "urgenttttt" → "urgentt" (max 2 consecutive identical chars)
    private val repeatedCharRegex = Regex("(.)\\1{2,}")

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Full normalization pipeline.
     *
     * @param input raw message text (may be null)
     * @return normalized, lowercase, ASCII-friendly text ready for
     *         entity extraction / policy matching; empty string if input
     *         is null or blank.
     */
    fun normalize(input: String?): String {
        if (input.isNullOrBlank()) return ""

        var text = input

        // 1. Strip zero-width / invisible characters
        text = removeInvisibleChars(text)

        // 2. Unicode normalization (NFD — decomposes combined glyphs)
        text = Normalizer.normalize(text, Normalizer.Form.NFD)

        // 3. Remove diacritical / accent marks  (é → e, ñ → n, etc.)
        text = text.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "")

        // 4. Devanagari word-level transliteration
        text = transliterateDevanagari(text)

        // 5. Homoglyph / leet-speak normalization
        text = normalizeHomoglyphs(text)

        // 6. Remove emojis and miscellaneous symbols
        text = removeEmojis(text)

        // 7. Lowercase
        text = text.lowercase()

        // 8. Remove punctuation (replace with space to prevent word merge)
        text = text.replace("\\p{Punct}".toRegex(), " ")

        // 9. Whitespace collapse & trim
        text = text.trim().replace("\\s+".toRegex(), " ")

        // 10. Collapse excessive repeated characters
        text = collapseRepeatedChars(text)

        return text
    }

    // ═══════════════════════════════════════════════════════════════════
    //  INTERNAL STEPS  (package-private for unit testing)
    // ═══════════════════════════════════════════════════════════════════

    internal fun removeInvisibleChars(text: String): String =
        invisibleCharsRegex.replace(text, "")

    internal fun transliterateDevanagari(text: String): String {
        var result = text
        for ((devanagari, latin) in devanagariWordMap) {
            result = result.replace(devanagari, latin, ignoreCase = false)
        }
        return result
    }

    internal fun normalizeHomoglyphs(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(homoglyphMap[ch] ?: ch)
        }
        return sb.toString()
    }

    internal fun removeEmojis(text: String): String =
        emojiRegex.replace(text, " ")

    internal fun collapseRepeatedChars(text: String): String =
        repeatedCharRegex.replace(text, "$1$1")
}
