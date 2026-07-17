package com.example.finguard.ui.onboarding

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.example.finguard.accessibility.AccessibilityPrefs
import com.example.finguard.accessibility.ColorBlindMode
import com.example.finguard.accessibility.Languages
import com.example.finguard.accessibility.LocaleManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * First-run onboarding shown once on the login screen. Collects the three
 * personalisation choices the app then applies everywhere:
 *
 *  - **App language** — the UI language (persisted + applied via [LocaleManager]).
 *  - **Spoken language** — the chatbot's default reply language + the voice (TTS).
 *  - **Colour vision** — swaps in a colour-blind-safe palette app-wide.
 *
 * The same choices live in Settings (Accessibility) so they can be changed later.
 */
object OnboardingDialog {

    private val colorModes = listOf(
        ColorBlindMode.NONE,
        ColorBlindMode.DEUTERANOPIA,
        ColorBlindMode.PROTANOPIA,
        ColorBlindMode.TRITANOPIA
    )

    /** Show the dialog. [onApplied] is invoked after prefs are saved (recreate the screen). */
    fun show(activity: Activity, onApplied: () -> Unit) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }

        fun label(text: String, topGap: Int) {
            root.addView(TextView(activity).apply {
                this.text = text
                textSize = 13f
                setPadding(0, dp(topGap), 0, dp(4))
            })
        }

        fun spinner(items: List<String>, selected: Int): Spinner {
            val sp = Spinner(activity)
            val adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_item, items)
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            sp.adapter = adapter
            sp.setSelection(selected.coerceIn(0, items.lastIndex))
            root.addView(sp, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return sp
        }

        root.addView(TextView(activity).apply {
            text = "A quick setup so FinGuard fits you. You can change these later in Settings."
            textSize = 14f
            gravity = Gravity.START
            setPadding(0, 0, 0, dp(8))
        })

        // App language
        val appLangs = Languages.appLanguages
        label("App language", 12)
        val spApp = spinner(
            appLangs.map { it.nativeName },
            appLangs.indexOfFirst { it.tag == AccessibilityPrefs.appLanguage(activity) }
        )

        // Spoken language
        val spoken = Languages.spokenLanguages
        label("Language you speak (chatbot & voice)", 16)
        val spSpoken = spinner(
            spoken.map { Languages.label(it.tag) },
            spoken.indexOfFirst { it.tag == AccessibilityPrefs.spokenLanguage(activity) }
        )

        // Colour vision
        label("Colour vision", 16)
        val spColor = spinner(
            colorModes.map { it.label },
            colorModes.indexOf(AccessibilityPrefs.colorBlindMode(activity))
        )

        MaterialAlertDialogBuilder(activity)
            .setTitle("Welcome to FinGuard")
            .setView(root)
            .setCancelable(false)
            .setPositiveButton("Continue") { _, _ ->
                val app = activity.applicationContext
                val appTag = appLangs[spApp.selectedItemPosition].tag
                AccessibilityPrefs.setAppLanguage(app, appTag)
                AccessibilityPrefs.setSpokenLanguage(app, spoken[spSpoken.selectedItemPosition].tag)
                AccessibilityPrefs.setColorBlindMode(app, colorModes[spColor.selectedItemPosition])
                AccessibilityPrefs.setOnboardingDone(app, true)
                // Apply the UI language (recreates activities if it changed) …
                LocaleManager.apply(appTag)
                // … and recreate to pick up the colour-blind overlay for this screen.
                onApplied()
            }
            .show()
    }
}
