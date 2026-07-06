package com.example.finguard.ui.chat

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captures 16kHz / 16-bit / Mono PCM audio from the device microphone.
 *
 * Key design choices for accessibility:
 * - Uses a 4× min-buffer to avoid dropping frames on slower emulators / devices.
 * - Sends audio in fixed-size chunks (3200 bytes = 100 ms at 16 kHz 16-bit mono)
 *   so the server gets a steady, predictable stream even when the speaker pauses.
 * - Runs on a dedicated Thread (not a coroutine) to avoid dispatcher starvation.
 */
class VoiceRecorder(
    private val onAudioData: (ByteArray) -> Unit,
    private val onError: (Exception) -> Unit
) {
    companion object {
        private const val TAG = "VoiceRecorder"
        private const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        // 100 ms chunk: 16000 samples/s × 2 bytes × 0.1 s = 3200 bytes
        private const val CHUNK_SIZE_BYTES = 3200
    }

    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private val isRecording = AtomicBoolean(false)
    private val minBufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRecording.get()) return

        try {
            val bufferSize = maxOf(minBufferSize * 4, CHUNK_SIZE_BYTES * 4)
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, // Better for speech than MIC
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                onError(Exception("AudioRecord initialization failed"))
                return
            }

            audioRecord?.startRecording()
            isRecording.set(true)

            recordThread = Thread({
                Log.d(TAG, "Recording thread started")
                val buffer = ByteArray(CHUNK_SIZE_BYTES)
                while (isRecording.get()) {
                    val bytesRead = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                    when {
                        bytesRead > 0 -> {
                            val dataToSend = if (bytesRead == buffer.size) {
                                buffer.clone()
                            } else {
                                buffer.copyOf(bytesRead)
                            }
                            try {
                                onAudioData(dataToSend)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in onAudioData callback", e)
                            }
                        }
                        bytesRead == AudioRecord.ERROR_INVALID_OPERATION -> {
                            Log.e(TAG, "ERROR_INVALID_OPERATION during read")
                            break
                        }
                        bytesRead == AudioRecord.ERROR_BAD_VALUE -> {
                            Log.e(TAG, "ERROR_BAD_VALUE during read")
                            break
                        }
                    }
                }
                Log.d(TAG, "Recording thread finished")
            }, "AudioRecordThread").also { it.priority = Thread.MAX_PRIORITY }

            recordThread?.start()
        } catch (e: Exception) {
            onError(e)
            stop()
        }
    }

    fun stop() {
        isRecording.set(false)
        recordThread?.join(500) // Wait max 500ms for the thread to finish
        recordThread = null
        try {
            audioRecord?.stop()
        } catch (_: Exception) { }
        audioRecord?.release()
        audioRecord = null
    }
}
