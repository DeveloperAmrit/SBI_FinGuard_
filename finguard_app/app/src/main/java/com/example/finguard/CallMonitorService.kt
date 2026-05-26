package com.example.finguard

import android.telecom.Call
import android.telecom.InCallService
import android.util.Log

class CallMonitorService : InCallService() {

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        Log.d("CallMonitorService", "Call Added: $call")
        
        // Register a callback to track call states
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) {
                super.onStateChanged(call, state)
                Log.d("CallMonitorService", "Call State Changed: $state")
                
                when (state) {
                    Call.STATE_ACTIVE -> {
                        // Call is actively ongoing. 
                        // Note: Getting a direct two-way audio stream here is heavily restricted in modern Android.
                        startAudioCapture(call)
                    }
                    Call.STATE_DISCONNECTED -> {
                        Log.d("CallMonitorService", "Call Disconnected")
                        stopAudioCapture()
                    }
                }
            }
        })
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        Log.d("CallMonitorService", "Call Removed: $call")
    }
    
    private fun startAudioCapture(call: Call) {
        // TODO: Implement your AudioRecord logic here using MediaRecorder.AudioSource.VOICE_COMMUNICATION or MIC.
        // Third-party applications typically can only capture the microphone (uplink) unless the phone is rooted 
        // or the app is a privileged system application.
        Log.d("CallMonitorService", "Starting audio capture / transcription pipeline...")
    }

    private fun stopAudioCapture() {
        Log.d("CallMonitorService", "Stopping audio capture...")
    }
}
