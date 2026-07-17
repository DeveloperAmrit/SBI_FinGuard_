package com.example.finguard.accessibility

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Spoken **audio notifications** — for users who have difficulty reading, the app
 * can read out fraud warnings aloud (the "audio notifications" accessibility
 * feature). Backed by Android [TextToSpeech].
 *
 * Only speaks when the user has enabled it ([AccessibilityPrefs.audioWarnings]).
 * The engine is lazily initialised and reused; queued utterances flush once ready.
 */
object SpeechAnnouncer {

    private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    private val pending = mutableListOf<String>()

    private fun ensure(context: Context) {
        if (tts != null) return
        val appCtx = context.applicationContext
        tts = TextToSpeech(appCtx) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                applyVoiceLanguage(appCtx)
                synchronized(pending) {
                    pending.forEach { speakNow(it) }
                    pending.clear()
                }
            } else {
                Log.w("SpeechAnnouncer", "TextToSpeech init failed ($status)")
            }
        }
    }

    /** Set the TTS voice to the user's chosen spoken language ("auto" → system). */
    private fun applyVoiceLanguage(context: Context) {
        val tag = AccessibilityPrefs.spokenLanguage(context)
        val locale = if (tag == "auto") {
            Locale.getDefault().takeIf { it.language.isNotBlank() } ?: Locale.ENGLISH
        } else {
            Locale.forLanguageTag(tag)
        }
        val res = tts?.setLanguage(locale)
        // Fall back to English if the device has no voice data for this language.
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.language = Locale.ENGLISH
        }
    }

    /** Speak [text] aloud if audio warnings are enabled. Safe to call from anywhere. */
    fun announce(context: Context, text: String) {
        if (!AccessibilityPrefs.audioWarnings(context)) return
        ensure(context)
        if (ready) {
            applyVoiceLanguage(context)
            speakNow(text)
        } else synchronized(pending) { pending.add(text) }
    }

    private fun speakNow(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "finguard_${text.hashCode()}")
    }

    /** Speak regardless of the pref (used by the settings "Test" button). */
    fun test(context: Context, text: String) {
        ensure(context)
        if (ready) {
            applyVoiceLanguage(context)
            speakNow(text)
        } else synchronized(pending) { pending.add(text) }
    }
}
