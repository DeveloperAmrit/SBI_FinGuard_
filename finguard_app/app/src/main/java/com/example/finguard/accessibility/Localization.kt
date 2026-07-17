package com.example.finguard.accessibility

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.example.finguard.R

/** A selectable language (BCP-47 tag + English + native display names). */
data class AppLanguage(val tag: String, val englishName: String, val nativeName: String)

/**
 * Catalogs of languages offered in onboarding and settings.
 *
 * [appLanguages] must each have a matching `values-<tag>/strings.xml` (the UI is
 * actually translated into these). [spokenLanguages] is a superset used only for
 * the chatbot's default reply language + the text-to-speech voice, so it can list
 * more languages than the UI is translated into.
 */
object Languages {

    val appLanguages: List<AppLanguage> = listOf(
        AppLanguage("en", "English", "English"),
        AppLanguage("hi", "Hindi", "हिन्दी"),
    )

    val spokenLanguages: List<AppLanguage> = listOf(
        AppLanguage("auto", "Auto-detect", "Auto-detect"),
        AppLanguage("en", "English", "English"),
        AppLanguage("hi", "Hindi", "हिन्दी"),
        AppLanguage("bn", "Bengali", "বাংলা"),
        AppLanguage("ta", "Tamil", "தமிழ்"),
        AppLanguage("te", "Telugu", "తెలుగు"),
        AppLanguage("mr", "Marathi", "मराठी"),
        AppLanguage("gu", "Gujarati", "ગુજરાતી"),
        AppLanguage("kn", "Kannada", "ಕನ್ನಡ"),
        AppLanguage("ml", "Malayalam", "മലയാളം"),
        AppLanguage("pa", "Punjabi", "ਪੰਜਾਬੀ"),
        AppLanguage("ur", "Urdu", "اردو"),
    )

    /** Label to show in a picker (native name; "Auto-detect" for auto). */
    fun label(tag: String): String =
        spokenLanguages.firstOrNull { it.tag == tag }?.let {
            if (it.tag == "auto") it.englishName else "${it.englishName} · ${it.nativeName}"
        } ?: tag

    /** English name of a language tag, for prompts sent to the assistant/TTS. */
    fun englishName(tag: String): String =
        spokenLanguages.firstOrNull { it.tag == tag }?.englishName ?: tag
}

/** Applies the user's chosen app UI language via the AndroidX per-app locale API. */
object LocaleManager {

    /** Apply a BCP-47 language tag ("" / "auto" resets to system default). */
    fun apply(tag: String) {
        val locales =
            if (tag.isBlank() || tag == "auto") LocaleListCompat.getEmptyLocaleList()
            else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /** Re-apply the stored language (safe no-op if already applied). */
    fun applyStored(context: Context) = apply(AccessibilityPrefs.appLanguage(context))
}

/**
 * Applies the colour-blind palette **app-wide** by layering a [ThemeOverlay] over
 * the activity's theme. Semantic colours in layouts/drawables read the overlaid
 * `?attr/color{Safe,Suspicious,Fraud,Info}` attributes, so the whole app recolours.
 * Call [applyColorBlind] at the very top of each Activity's onCreate, before
 * setContentView.
 */
object AppTheme {

    private fun overlayFor(mode: ColorBlindMode): Int = when (mode) {
        ColorBlindMode.NONE -> 0
        ColorBlindMode.DEUTERANOPIA -> R.style.ThemeOverlay_FinGuard_Deuteranopia
        ColorBlindMode.PROTANOPIA -> R.style.ThemeOverlay_FinGuard_Protanopia
        ColorBlindMode.TRITANOPIA -> R.style.ThemeOverlay_FinGuard_Tritanopia
    }

    fun applyColorBlind(activity: Activity) {
        val overlay = overlayFor(AccessibilityPrefs.colorBlindMode(activity))
        if (overlay != 0) activity.theme.applyStyle(overlay, /* force = */ true)
    }
}
