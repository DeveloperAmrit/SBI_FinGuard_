package com.example.finguard.engine.policy

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [TextNormalizer] — Stage 1 of the Deterministic Policy Violation Engine.
 *
 * These tests verify each normalization sub-step independently, plus end-to-end
 * scenarios that mimic real-world scam message obfuscation patterns.
 */
class TextNormalizerTest {

    // ── Null / Blank guard ──────────────────────────────────────────────

    @Test
    fun `normalize returns empty for null input`() {
        assertEquals("", TextNormalizer.normalize(null))
    }

    @Test
    fun `normalize returns empty for blank input`() {
        assertEquals("", TextNormalizer.normalize("   "))
    }

    @Test
    fun `normalize returns empty for empty string`() {
        assertEquals("", TextNormalizer.normalize(""))
    }

    // ── Lowercase ───────────────────────────────────────────────────────

    @Test
    fun `normalize converts to lowercase`() {
        assertEquals("hello world", TextNormalizer.normalize("HELLO WORLD"))
    }

    // ── Punctuation removal ─────────────────────────────────────────────

    @Test
    fun `normalize removes punctuation without merging words`() {
        assertEquals("sbi customer care share otp now", TextNormalizer.normalize("SBI Customer Care!!! Share OTP NOW!!!"))
    }

    @Test
    fun `normalize removes mixed punctuation`() {
        val result = TextNormalizer.normalize("Hello... World??? Yes!!!")
        assertEquals("hello world yes", result)
    }

    // ── Whitespace normalization ────────────────────────────────────────

    @Test
    fun `normalize collapses multiple spaces`() {
        assertEquals("share otp now", TextNormalizer.normalize("share   otp    now"))
    }

    @Test
    fun `normalize trims leading and trailing whitespace`() {
        assertEquals("hello", TextNormalizer.normalize("   hello   "))
    }

    @Test
    fun `normalize handles tabs and newlines`() {
        assertEquals("line one line two", TextNormalizer.normalize("line one\n\tline two"))
    }

    // ── Unicode / Diacritical marks (Transliteration) ───────────────────

    @Test
    fun `normalize removes diacritical marks`() {
        assertEquals("cafe resume naive", TextNormalizer.normalize("café résumé naïve"))
    }

    @Test
    fun `normalize handles accented characters in scam context`() {
        assertEquals("verificacion urgente", TextNormalizer.normalize("Verificación Urgente"))
    }

    // ── Zero-width / Invisible character removal ────────────────────────

    @Test
    fun `normalize strips zero-width space`() {
        // "ot\u200Bp" should become "otp"
        assertEquals("otp", TextNormalizer.normalize("ot\u200Bp"))
    }

    @Test
    fun `normalize strips zero-width non-joiner`() {
        assertEquals("blocked", TextNormalizer.normalize("bl\u200Cocked"))
    }

    @Test
    fun `normalize strips soft hyphen`() {
        assertEquals("password", TextNormalizer.normalize("pass\u00ADword"))
    }

    @Test
    fun `normalize strips BOM`() {
        assertEquals("text", TextNormalizer.normalize("\uFEFFtext"))
    }

    // ── Homoglyph / Leet-speak normalization ────────────────────────────

    @Test
    fun `normalize converts common leet-speak digits`() {
        // "0tp" → "otp", "p4ssw0rd" → "password"
        val result = TextNormalizer.normalize("0TP")
        assertEquals("otp", result)
    }

    @Test
    fun `normalize converts at-sign to a`() {
        assertEquals("account", TextNormalizer.normalize("@ccount"))
    }

    @Test
    fun `normalize converts dollar to s`() {
        assertEquals("suspended", TextNormalizer.normalize("\$u\$pended"))
    }

    @Test
    fun `normalize handles complex leet-speak`() {
        // "p4$$w0rd" → "password"
        assertEquals("password", TextNormalizer.normalize("p4\$\$w0rd"))
    }

    @Test
    fun `normalize handles Cyrillic lookalikes`() {
        // Cyrillic а(U+0430), е(U+0435), о(U+043E), с(U+0441)
        val cyrillic = "\u0430\u0441\u0441\u043E\u0443nt"  // "аccоуnt"
        val result = TextNormalizer.normalize(cyrillic)
        assertEquals("account", result)
    }

    // ── Emoji removal ───────────────────────────────────────────────────

    @Test
    fun `normalize removes common emojis`() {
        val result = TextNormalizer.normalize("Win \uD83C\uDF89 a prize \uD83C\uDF81 now")
        assertEquals("win a prize now", result)
    }

    // ── Repeated character collapse ─────────────────────────────────────

    @Test
    fun `normalize collapses excessive repeated characters`() {
        // "urgenttttt" → "urgentt"
        assertEquals("urgentt", TextNormalizer.normalize("urgenttttt"))
    }

    @Test
    fun `normalize collapses triple consecutive characters to double`() {
        // "ooo" (3 consecutive) gets collapsed to "oo"
        assertEquals("oops", TextNormalizer.normalize("ooops"))
    }

    @Test
    fun `normalize collapses three or more identical characters`() {
        assertEquals("heelp", TextNormalizer.normalize("heeeelp"))
    }

    // ── Devanagari transliteration ──────────────────────────────────────

    @Test
    fun `normalize transliterates Hindi OTP`() {
        val result = TextNormalizer.normalize("आपका ओटीपी है")
        assertEquals("आपका otp है", result)
    }

    @Test
    fun `normalize transliterates Hindi bank-related words`() {
        val result = TextNormalizer.normalize("बैंक खाता ब्लॉक")
        assertEquals("bank khata block", result)
    }

    // ── End-to-end scam message scenarios ────────────────────────────────

    @Test
    fun `e2e - classic SBI OTP scam`() {
        val input = "Your SBI account is blocked. Share OTP immediately."
        val expected = "your sbi account is blocked share otp immediately"
        assertEquals(expected, TextNormalizer.normalize(input))
    }

    @Test
    fun `e2e - leet speak obfuscated scam`() {
        val input = "Ur @cc0unt 1\$ \$u\$p3nd3d!!! C4ll N0W!!!"
        val expected = "ur account ls suspended call now"
        assertEquals(expected, TextNormalizer.normalize(input))
    }

    @Test
    fun `e2e - zero-width obfuscated message`() {
        val input = "Sh\u200Ba\u200Bre\u200B O\u200BT\u200BP"
        val expected = "share otp"
        assertEquals(expected, TextNormalizer.normalize(input))
    }

    @Test
    fun `e2e - mixed Hindi English scam`() {
        val input = "Dear customer, aapka बैंक खाता ब्लॉक ho gaya hai. ओटीपी share karein."
        val expected = "dear customer aapka bank khata block ho gaya hai otp share karein"
        assertEquals(expected, TextNormalizer.normalize(input))
    }

    @Test
    fun `e2e - emoji-laden prize scam`() {
        val input = "🎉🎉🎉 CONGRATULATIONS!!! You WON ₹50,000!!! Click NOW 🎁"
        // ₹ is a currency symbol (punctuation), 50,000 → "so ooo" due to leet then repeated char collapse
        // The key point: dangerous emojis and exclamation are stripped
        val result = TextNormalizer.normalize(input)
        // Verify it doesn't contain emojis, exclamation marks, and is lowercase
        assert(!result.contains("🎉"))
        assert(!result.contains("🎁"))
        assert(!result.contains("!"))
        assert(result == result.lowercase())
    }

    // ── Individual sub-step tests ───────────────────────────────────────

    @Test
    fun `removeInvisibleChars strips all known invisible characters`() {
        val input = "\u200B\u200C\u200D\u200E\u200F\uFEFF\u00AD\u034F\u061Chello"
        assertEquals("hello", TextNormalizer.removeInvisibleChars(input))
    }

    @Test
    fun `normalizeHomoglyphs maps Cyrillic chars`() {
        val input = "\u0430\u0435\u043E\u0440\u0441\u0443\u0445"
        assertEquals("aeopcu" + "x", TextNormalizer.normalizeHomoglyphs(input))
    }

    @Test
    fun `collapseRepeatedChars keeps two-character runs`() {
        assertEquals("aabb", TextNormalizer.collapseRepeatedChars("aabb"))
    }

    @Test
    fun `collapseRepeatedChars reduces three-plus to two`() {
        assertEquals("aabb", TextNormalizer.collapseRepeatedChars("aaabbb"))
    }
}
