package com.example.finguard

import android.telecom.Call
import android.telecom.InCallService
import android.util.Log
import android.content.Intent
import com.example.finguard.data.local.database.AppDatabase
import com.example.finguard.data.repository.DataCaptureRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.os.Bundle
import android.media.AudioManager
import android.content.Context
import android.telecom.CallAudioState

class CallMonitorService : InCallService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentCallerNumber: String? = null
    
    // Transcription components
    private var speechRecognizer: SpeechRecognizer? = null
    private val uplinkBuilder = StringBuilder()
    private val downlinkBuilder = StringBuilder()
    private var isSpeakerMode = false
    // Real-time in-call warning: fire at most once per call.
    private var warnedThisCall = false

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        
        // Extract caller number
        val handle = call.details.handle
        currentCallerNumber = handle?.schemeSpecificPart
        warnedThisCall = false
        Log.d("CallMonitorService", "Call Added: $currentCallerNumber")
        
        // Use InCallService's onCallAudioStateChanged directly instead of Call.Callback
        // We will override it at the Service level.

        // Register a callback to track call states
        call.registerCallback(object : Call.Callback() {

            override fun onStateChanged(call: Call, state: Int) {
                super.onStateChanged(call, state)
                Log.d("CallMonitorService", "Call State Changed: $state")
                
                when (state) {
                    Call.STATE_ACTIVE -> {
                        // Call is actively ongoing. 
                        // Note: Getting a direct two-way audio stream here is heavily restricted in modern Android.
                        // We will only capture the user's voice (Uplink) natively.

                        startAudioCapture(call)
                    }
                    Call.STATE_DISCONNECTED -> {
                        Log.d("CallMonitorService", "Call Disconnected")
                        stopAudioCapture()
                        
                        // Wait for any remaining processing
                        val finalUplink = uplinkBuilder.toString().trim()
                        val finalDownlink = downlinkBuilder.toString().trim()
                        
                        val numberToSave = currentCallerNumber ?: "UNKNOWN"
                        
                        scope.launch {
                            try {
                                val db = AppDatabase.getDatabase(applicationContext)
                                val repository = DataCaptureRepository(db.communicationDao(), applicationContext)
                                
                                repository.captureAndTrigger(
                                    type = "CALL",
                                    platform = "TELECOM",
                                    senderId = numberToSave,
                                    senderName = null,
                                    content = "Call Transcribed", // fallback 
                                    contentUplink = finalUplink,
                                    contentDownlink = finalDownlink
                                )
                                Log.d("CallMonitorService", "Call transcript captured and pipeline triggered.")
                            } catch (e: Exception) {
                                Log.e("CallMonitorService", "Error saving call transcript", e)
                            }
                        }
                        
                        uplinkBuilder.clear()
                        downlinkBuilder.clear()
                    }
                }
            }
        })
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        isSpeakerMode = (audioState.route == CallAudioState.ROUTE_SPEAKER)
        Log.d("CallMonitorService", "Audio Route Changed. Speaker Mode: $isSpeakerMode")
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        Log.d("CallMonitorService", "Call Removed: $call")
    }
    
    private fun startAudioCapture(call: Call) {
        Log.d("CallMonitorService", "Starting audio capture / transcription pipeline...")
        
        // Note: Getting a direct two-way audio stream here is heavily restricted in modern Android.
        // We will only capture the user's voice (Uplink) natively.

        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                if (SpeechRecognizer.isRecognitionAvailable(this)) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
                    speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {}
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        
                        override fun onEndOfSpeech() {
                            // Restart listening dynamically if call is still active
                            startListening()
                        }
                        
                        override fun onError(error: Int) {
                            Log.e("CallMonitorService", "Speech Recognition Error: $error")
                            // Restart listening dynamically on error (e.g., timeout)
                            if (error != SpeechRecognizer.ERROR_CLIENT) {
                                startListening()
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            if (!matches.isNullOrEmpty()) {
                                val text = matches[0]
                                
                                if (isSpeakerMode) {
                                    // User manually switched to speakerphone. Mic picks up Downlink voice bleeding from speaker.
                                    // Without an audio-level diarization model, we capture the mixed text into both.
                                    uplinkBuilder.append(text).append(". ")
                                    downlinkBuilder.append(text).append(". ")
                                    Log.d("CallMonitorService", "Live Transcript (Mixed Speaker): $text")
                                } else {
                                    // Earpiece mode. Mic only picks up User's voice. Downlink stays empty.
                                    uplinkBuilder.append(text).append(". ")
                                    Log.d("CallMonitorService", "Live Transcript (Uplink Only): $text")
                                }

                                // ── Real-time in-call fraud warning ──────────
                                // Analyse the running transcript live and warn the
                                // user DURING the call (not just after it ends).
                                if (!warnedThisCall) {
                                    val running = (downlinkBuilder.toString() + " " + uplinkBuilder.toString()).trim()
                                    if (com.example.finguard.engine.InCallGuard.looksFraudulent(running)) {
                                        warnedThisCall = true
                                        com.example.finguard.util.FraudNotifier.notify(
                                            applicationContext, "CALL", currentCallerNumber, "FRAUD",
                                            "This caller is asking you to pay or share sensitive details",
                                            liveCall = true
                                        )
                                        Log.w("CallMonitorService", "⚠️ Live in-call fraud warning fired")
                                    }
                                }
                            }
                            startListening()
                        }
                        
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })

                    startListening()
                } else {
                    Log.w("CallMonitorService", "Speech Recognition strictly not available on this device.")
                }
            } catch (e: Exception) {
                Log.e("CallMonitorService", "Failed to start SpeechRecognizer", e)
            }
        }
    }
    
    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Can add more params to customize transcription length.
        }
        speechRecognizer?.startListening(intent)
    }

    private fun stopAudioCapture() {
        Log.d("CallMonitorService", "Stopping audio capture...")
        
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (e: Exception) {
                Log.e("CallMonitorService", "Error stopping SpeechRecognizer", e)
            }
        }
    }
}
