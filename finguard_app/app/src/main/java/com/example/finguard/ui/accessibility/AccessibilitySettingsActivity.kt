package com.example.finguard.ui.accessibility

import android.os.Bundle
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.finguard.R
import com.example.finguard.accessibility.AccessibilityColors
import com.example.finguard.accessibility.AccessibilityPrefs
import com.example.finguard.accessibility.AppTheme
import com.example.finguard.accessibility.ColorBlindMode
import com.example.finguard.accessibility.Languages
import com.example.finguard.accessibility.LocaleManager
import com.example.finguard.accessibility.SpeechAnnouncer
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * User controls for personalisation: **app language**, **spoken language**
 * (chatbot + voice), the **colour-blind palette** (recolours the whole app), and
 * **voice notifications** (spoken alerts). Mirrors the first-run onboarding.
 */
class AccessibilitySettingsActivity : AppCompatActivity() {

    private lateinit var swSafe: TextView
    private lateinit var swWarn: TextView
    private lateinit var swDanger: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppTheme.applyColorBlind(this)
        setContentView(R.layout.activity_accessibility_settings)

        setupLanguagePickers()

        swSafe = findViewById(R.id.swSafe)
        swWarn = findViewById(R.id.swWarn)
        swDanger = findViewById(R.id.swDanger)

        val group = findViewById<RadioGroup>(R.id.radioColorBlind)
        when (AccessibilityPrefs.colorBlindMode(this)) {
            ColorBlindMode.NONE -> group.check(R.id.radioCbNone)
            ColorBlindMode.DEUTERANOPIA -> group.check(R.id.radioCbDeuter)
            ColorBlindMode.PROTANOPIA -> group.check(R.id.radioCbProtan)
            ColorBlindMode.TRITANOPIA -> group.check(R.id.radioCbTritan)
        }
        group.setOnCheckedChangeListener { _, id ->
            val newMode = modeFor(id)
            if (newMode != AccessibilityPrefs.colorBlindMode(this)) {
                AccessibilityPrefs.setColorBlindMode(this, newMode)
                // Recreate so the new palette overlay recolours the whole app immediately.
                recreate()
            }
        }

        val audio = findViewById<SwitchMaterial>(R.id.switchAudio)
        audio.isChecked = AccessibilityPrefs.audioWarnings(this)
        audio.setOnCheckedChangeListener { _, checked ->
            AccessibilityPrefs.setAudioWarnings(this, checked)
        }

        findViewById<Button>(R.id.btnTestAudio).setOnClickListener {
            SpeechAnnouncer.test(
                this,
                "This is a FinGuard fraud warning. Do not share your OTP or PIN, and do not transfer money."
            )
        }

        refreshPreview()
    }

    /** App-language + spoken-language dropdowns. */
    private fun setupLanguagePickers() {
        val appLangs = Languages.appLanguages
        val spApp = findViewById<Spinner>(R.id.spAppLanguage)
        spApp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, appLangs.map { it.nativeName }
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spApp.setSelection(
            appLangs.indexOfFirst { it.tag == AccessibilityPrefs.appLanguage(this) }.coerceAtLeast(0)
        )
        spApp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                val tag = appLangs[pos].tag
                if (tag != AccessibilityPrefs.appLanguage(this@AccessibilitySettingsActivity)) {
                    AccessibilityPrefs.setAppLanguage(applicationContext, tag)
                    LocaleManager.apply(tag) // recreates activities in the new language
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val spoken = Languages.spokenLanguages
        val spSpoken = findViewById<Spinner>(R.id.spSpokenLanguage)
        spSpoken.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_item, spoken.map { Languages.label(it.tag) }
        ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        spSpoken.setSelection(
            spoken.indexOfFirst { it.tag == AccessibilityPrefs.spokenLanguage(this) }.coerceAtLeast(0)
        )
        spSpoken.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                AccessibilityPrefs.setSpokenLanguage(applicationContext, spoken[pos].tag)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun refreshPreview() {
        val p = AccessibilityColors.palette(this)
        swSafe.setBackgroundColor(p.safe)
        swWarn.setBackgroundColor(p.warning)
        swDanger.setBackgroundColor(p.danger)
    }

    private fun modeFor(id: Int): ColorBlindMode = when (id) {
        R.id.radioCbDeuter -> ColorBlindMode.DEUTERANOPIA
        R.id.radioCbProtan -> ColorBlindMode.PROTANOPIA
        R.id.radioCbTritan -> ColorBlindMode.TRITANOPIA
        else -> ColorBlindMode.NONE
    }
}
