package com.example.finguard.ui.chat

import android.util.Log
import com.example.finguard.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages a WebSocket connection to Sarvam AI's streaming STT endpoint.
 *
 * Key behaviors:
 * - Auto-reconnect: The caller provides [onDisconnected] which is invoked
 *   whenever the *server* closes the connection (e.g. after a VAD silence).
 *   The caller can then create a new SarvamWebSocketClient and keep streaming.
 * - Thread-safe via AtomicBooleans.
 * - Sends a flush signal before user-initiated close.
 */
class SarvamWebSocketClient(
    private val onTranscriptReceived: (transcript: String, languageCode: String?) -> Unit,
    private val onError: (String) -> Unit,
    private val onDisconnected: () -> Unit = {}
) {
    companion object {
        private const val TAG = "SarvamWS"
    }

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private val isConnected = AtomicBoolean(false)
    private val isStopped = AtomicBoolean(false)

    fun start() {
        isStopped.set(false)

        val url = buildString {
            append("wss://api.sarvam.ai/speech-to-text/ws")
            append("?language-code=unknown")
            append("&model=saaras:v3")
            append("&mode=transcribe")
            append("&sample_rate=16000")
            append("&input_audio_codec=pcm_s16le")
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("api-subscription-key", BuildConfig.SARVAM_API_KEY)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "Connected")
                isConnected.set(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d(TAG, "Received: $text")
                if (isStopped.get()) return
                try {
                    val json = JSONObject(text)
                    when (json.optString("type", "")) {
                        "data" -> {
                            val data = json.getJSONObject("data")
                            val transcript = data.optString("transcript", "")
                            if (transcript.isNotBlank()) {
                                val langCode = data.optString("language_code", null)
                                onTranscriptReceived(transcript, langCode)
                            }
                        }
                        "error" -> {
                            val data = json.optJSONObject("data")
                            val msg = data?.optString("message")
                                ?: data?.optString("error")
                                ?: "Unknown API Error"
                            Log.e(TAG, "Server error: $msg")
                            onError(msg)
                        }
                        "events" -> {
                            Log.d(TAG, "VAD event: $text")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Parse error", e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Failure: ${t.message}")
                isConnected.set(false)
                if (!isStopped.get()) {
                    Log.d(TAG, "onFailure → triggering onDisconnected")
                    onDisconnected()
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Server closing: $code $reason, isStopped=${isStopped.get()}")
                isConnected.set(false)
                // Complete the close handshake
                webSocket.close(1000, null)
                // If WE didn't initiate the stop, the server closed on us
                if (!isStopped.get()) {
                    Log.d(TAG, "onClosing → triggering onDisconnected")
                    onDisconnected()
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Closed: $code $reason")
                isConnected.set(false)
            }
        })
    }

    fun sendAudio(data: ByteArray) {
        if (!isConnected.get() || isStopped.get()) return

        val base64Audio = android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)
        val message = JSONObject().apply {
            put("audio", JSONObject().apply {
                put("data", base64Audio)
                put("sample_rate", "16000")
                put("encoding", "audio/wav")
            })
        }
        webSocket?.send(message.toString())
    }

    fun stop() {
        isStopped.set(true)
        if (isConnected.getAndSet(false)) {
            try {
                val flushMessage = JSONObject().apply { put("type", "flush") }
                webSocket?.send(flushMessage.toString())
            } catch (_: Exception) { }
        }
        try {
            webSocket?.close(1000, "User stopped recording")
        } catch (_: Exception) { }
        webSocket = null
    }
}
