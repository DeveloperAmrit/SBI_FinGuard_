package com.example.finguard.accessibility

import android.content.Context

/**
 * Accessibility preferences + a **color-blind-safe** semantic palette.
 *
 * The app conveys state with colour (green=safe, amber=suspicious, red=fraud).
 * For color-blind users those hues collapse, so we swap in an
 * [Okabe-Ito](https://jfly.uni-koeln.de/color/) palette tuned per deficiency —
 * the "app changes theme for color-blind people" accessibility feature.
 *
 * Consumers ask for a role colour ([SemanticPalette]) instead of hard-coding hex,
 * so the whole app recolours when the user picks a mode.
 */
enum class ColorBlindMode(val label: String) {
    NONE("Default colours"),
    DEUTERANOPIA("Red-green (deuteranopia)"),
    PROTANOPIA("Red-green (protanopia)"),
    TRITANOPIA("Blue-yellow (tritanopia)")
}

/** Colours for semantic roles, as ARGB ints. */
data class SemanticPalette(
    val safe: Int,
    val warning: Int,
    val danger: Int,
    val info: Int
)

object AccessibilityPrefs {
    private const val PREFS = "finguard_a11y"
    private const val KEY_CB = "color_blind_mode"
    private const val KEY_AUDIO = "audio_warnings"
    private const val KEY_SPOKEN_LANG = "spoken_lang"
    private const val KEY_APP_LANG = "app_lang"
    private const val KEY_ONBOARDED = "onboarding_done"

    /** Default app UI language (BCP-47). "en" until the user chooses otherwise. */
    const val DEFAULT_APP_LANG = "en"
    /** Default spoken language for the chatbot/voice. "auto" = detect from speech. */
    const val DEFAULT_SPOKEN_LANG = "auto"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun colorBlindMode(context: Context): ColorBlindMode {
        val name = prefs(context).getString(KEY_CB, ColorBlindMode.NONE.name)
        return runCatching { ColorBlindMode.valueOf(name!!) }.getOrDefault(ColorBlindMode.NONE)
    }

    fun setColorBlindMode(context: Context, mode: ColorBlindMode) =
        prefs(context).edit().putString(KEY_CB, mode.name).apply()

    fun audioWarnings(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUDIO, false)

    fun setAudioWarnings(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean(KEY_AUDIO, enabled).apply()

    /** App UI language as a BCP-47 tag (e.g. "en", "hi"). */
    fun appLanguage(context: Context): String =
        prefs(context).getString(KEY_APP_LANG, DEFAULT_APP_LANG) ?: DEFAULT_APP_LANG

    fun setAppLanguage(context: Context, tag: String) =
        prefs(context).edit().putString(KEY_APP_LANG, tag).apply()

    /**
     * The language the user speaks — used as the chatbot's default reply language
     * and the text-to-speech voice. "auto" means detect from the user's speech.
     */
    fun spokenLanguage(context: Context): String =
        prefs(context).getString(KEY_SPOKEN_LANG, DEFAULT_SPOKEN_LANG) ?: DEFAULT_SPOKEN_LANG

    fun setSpokenLanguage(context: Context, tag: String) =
        prefs(context).edit().putString(KEY_SPOKEN_LANG, tag).apply()

    /** Whether the first-run onboarding (language + accessibility) has been shown. */
    fun onboardingDone(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ONBOARDED, false)

    fun setOnboardingDone(context: Context, done: Boolean) =
        prefs(context).edit().putBoolean(KEY_ONBOARDED, done).apply()
}

/**
 * Redundant, colour-independent cues. Accessibility guidance is emphatic that
 * meaning must never rely on colour alone — every coloured state also carries a
 * shape/symbol (and ideally a text label), so it survives greyscale and any
 * colour-vision deficiency. Prefix a badge/verdict with these glyphs.
 */
object SemanticSymbols {
    /** ✓ safe · ▲ suspicious · ✕ fraud. */
    fun forVerdict(verdict: String?): String = when (verdict?.uppercase()) {
        "FRAUD" -> "✕"        // ✕
        "SUSPICIOUS" -> "▲"   // ▲
        "SAFE" -> "✓"         // ✓
        else -> "●"           // ●
    }

    /** Map a POE severity to a symbol. */
    fun forSeverity(severity: String?): String = when (severity?.uppercase()) {
        "CRITICAL", "HIGH" -> "✕" // ✕
        "MEDIUM" -> "▲"           // ▲
        "LOW" -> "✓"              // ✓
        else -> "●"
    }
}

object AccessibilityColors {

    // Okabe-Ito color-blind-safe swatches.
    private const val BLUE = 0xFF0072B2.toInt()
    private const val SKY = 0xFF56B4E9.toInt()
    private const val BLUISH_GREEN = 0xFF009E73.toInt()
    private const val YELLOW = 0xFFF0E442.toInt()
    private const val ORANGE = 0xFFE69F00.toInt()
    private const val VERMILION = 0xFFD55E00.toInt()
    private const val REDDISH_PURPLE = 0xFFCC79A7.toInt()

    // Default (full-colour) roles — kept in sync with the @color/sem_* resources
    // and the ?attr/color* theme defaults so code and XML always agree.
    private const val D_SAFE = 0xFF2E7D32.toInt()
    private const val D_WARN = 0xFFF57C00.toInt()
    private const val D_DANGER = 0xFFD32F2F.toInt()
    private const val D_INFO = 0xFF2979FF.toInt()

    fun palette(context: Context): SemanticPalette = when (AccessibilityPrefs.colorBlindMode(context)) {
        ColorBlindMode.NONE -> SemanticPalette(D_SAFE, D_WARN, D_DANGER, D_INFO)
        // Red-green deficiencies: replace the green/red contrast with blue vs
        // vermilion, warning as yellow.
        ColorBlindMode.DEUTERANOPIA,
        ColorBlindMode.PROTANOPIA -> SemanticPalette(
            safe = BLUE, warning = ORANGE, danger = VERMILION, info = SKY
        )
        // Blue-yellow deficiency: keep red-green contrast, avoid blue/yellow pair.
        ColorBlindMode.TRITANOPIA -> SemanticPalette(
            safe = BLUISH_GREEN, warning = ORANGE, danger = D_DANGER, info = REDDISH_PURPLE
        )
    }

    /** Semantic role colours for the active mode (use in code instead of R.color.status_*). */
    fun safe(context: Context): Int = palette(context).safe
    fun warning(context: Context): Int = palette(context).warning
    fun danger(context: Context): Int = palette(context).danger
    fun info(context: Context): Int = palette(context).info

    /** Convenience: colour for a verdict string. */
    fun forVerdict(context: Context, verdict: String?): Int {
        val p = palette(context)
        return when (verdict?.uppercase()) {
            "FRAUD" -> p.danger
            "SUSPICIOUS" -> p.warning
            "SAFE" -> p.safe
            else -> p.info
        }
    }
}
