package com.example.finguard.ui.chat

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.finguard.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streaming Speech-to-Text client for Sarvam AI (`saaras:v3`).
 *
 * ## Why this class is shaped the way it is (accessibility goal)
 * The chatbot mic is a core accessibility feature for users who speak many Indian
 * languages/dialects and who often can't describe a problem fluently — they pause,
 * hesitate, restart. The naive integration cut them off after every pause because:
 *   1. The server-side VAD used aggressive defaults and finalized/closed the socket
 *      the moment the user went quiet.
 *   2. On that close, the app reconnected, but audio spoken during the reconnect
 *      gap was dropped — so the first words after a pause vanished.
 *
 * This client fixes both:
 *   - **Pause-tolerant VAD.** We pass `saaras:v3` VAD tuning params (see
 *     [buildUrl]) so the server waits much longer before declaring end-of-speech.
 *     The *user* ends the turn by tapping the mic (which triggers a `flush`), not
 *     the VAD.
 *   - **Loss-resilient reconnect.** Reconnection is handled *inside* this client.
 *     Recent audio is kept in a ring buffer ([audioRing]) and **replayed** on
 *     reconnect, so no speech is lost across a server close or a network blip.
 *
 * ## Session model
 * One [SarvamWebSocketClient] lives for the whole recording session. Call [start]
 * once, stream chunks via [sendAudio], and [stop] when the user taps the mic. The
 * server may emit several `data` messages (one per finalized utterance) during a
 * single session — each is delivered via [onTranscriptReceived] as a new segment
 * to append.
 *
 * ## Callbacks
 * @param onTranscriptReceived Fired for each finalized transcript segment.
 * @param onError              Fired on a fatal, non-recoverable error (e.g. auth).
 * @param onListeningChanged   Optional: true when the socket is live and streaming,
 *                             false while (re)connecting. Drives UI state.
 */
class SarvamWebSocketClient(
    private val onTranscriptReceived: (transcript: String, languageCode: String?) -> Unit,
    private val onError: (String) -> Unit,
    private val onListeningChanged: (listening: Boolean) -> Unit = {}
) {
    companion object {
        private const val TAG = "SarvamWS"

        private const val SAMPLE_RATE = 16000

        // ── VAD tuning (saaras:v3) — phrase-level live transcription ─────────
        // IMPORTANT: Sarvam's streaming API does NOT emit word-by-word partial
        // transcripts. It emits ONE *final* transcript per speech segment, when
        // the VAD detects end-of-speech (enough trailing silence) or on a flush.
        // So "when text appears" == "how quickly a segment finalizes".
        //
        // We set a moderate silence boundary (~1.2 s) so a segment finalizes at
        // each natural pause and text shows up phrase-by-phrase in near real time.
        // This does NOT cut the user off: finalizing a segment only *commits* that
        // phrase — the connection stays open (and reconnects with audio replay if
        // the server drops it), so the user keeps speaking and later phrases are
        // appended. The user still ends the whole turn by tapping the mic (→ flush).
        //
        // One VAD frame = 512 samples = 32 ms at 16 kHz (per Sarvam docs).
        //   negative_frames_count  : silence frames needed to END a segment.
        //                            38 × 32 ms ≈ 1.2 s. (server default ≈ 18)
        //   negative_frames_window : sliding window the count is measured over;
        //                            must be ≥ count. A speech frame inside the
        //                            window resets the silence tally, so brief
        //                            mid-phrase breaths don't finalize early.
        //   negative_speech_threshold : frames below this VAD prob = silence
        //                            (default 0.45). Slightly lower ⇒ a touch more
        //                            tolerance for low-energy mid-phrase moments.
        //   min_speech_frames      : consecutive speech frames needed to START a
        //                            segment — filters coughs / short noise.
        //   pre_speech_pad_frames  : audio prepended before detected onset so the
        //                            first syllable after a pause isn't clipped.
        //
        // TUNING GUIDE: lower COUNT → snappier/more real-time but more fragments;
        // higher COUNT → fewer, longer phrases but text appears later.
        private const val VAD_NEGATIVE_FRAMES_COUNT  = 38    // ~1.2 s pause finalizes a phrase
        private const val VAD_NEGATIVE_FRAMES_WINDOW = 52    // ≥ count
        private const val VAD_NEGATIVE_SPEECH_THRESHOLD = "0.40"
        private const val VAD_MIN_SPEECH_FRAMES = 4
        private const val VAD_PRE_SPEECH_PAD_FRAMES = 12

        // ── Reconnect / buffering ───────────────────────────────────────────
        // Ring buffer of recent audio chunks replayed after a reconnect so the
        // words spoken during a server-close/network-gap are not lost. At 100 ms
        // per chunk, 25 chunks ≈ 2.5 s of replay.
        private const val AUDIO_RING_MAX_CHUNKS = 25
        private const val RECONNECT_BASE_DELAY_MS = 200L
        private const val RECONNECT_MAX_DELAY_MS  = 2000L
        private const val RECONNECT_MAX_ATTEMPTS  = 8
    }

    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)   // keep the socket warm during silence
        .build()

    private val mainHandler = Handler(Looper.getMainLooper())

    private var webSocket: WebSocket? = null
    private val isConnected = AtomicBoolean(false)
    private val isStopped = AtomicBoolean(false)
    private var reconnectAttempts = 0

    // Recent audio for replay-on-reconnect. Guarded by its own monitor.
    private val audioRing = ArrayDeque<ByteArray>()

    // ────────────────────────────────────────────────────────────────────────
    //  Public API
    // ────────────────────────────────────────────────────────────────────────

    fun start() {
        isStopped.set(false)
        reconnectAttempts = 0
        connect()
    }

    fun sendAudio(data: ByteArray) {
        if (isStopped.get()) return

        // Always keep the most recent audio, even while disconnected, so we can
        // replay it once the (re)connection opens.
        synchronized(audioRing) {
            audioRing.addLast(data)
            while (audioRing.size > AUDIO_RING_MAX_CHUNKS) audioRing.removeFirst()
        }

        if (isConnected.get()) sendChunk(data)
        // If not connected we simply buffer; reconnect() will replay the ring.
    }

    fun stop() {
        isStopped.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        if (isConnected.getAndSet(false)) {
            try {
                // Ask the server to finalize any buffered tail audio.
                webSocket?.send(JSONObject().put("type", "flush").toString())
            } catch (_: Exception) { }
        }
        try {
            webSocket?.close(1000, "User stopped recording")
        } catch (_: Exception) { }
        webSocket = null
        synchronized(audioRing) { audioRing.clear() }
    }

    // ────────────────────────────────────────────────────────────────────────
    //  Connection
    // ────────────────────────────────────────────────────────────────────────

    private fun buildUrl(): String = buildString {
        append("wss://api.sarvam.ai/speech-to-text/ws")
        append("?language-code=unknown")                 // auto-detect language/dialect
        append("&model=saaras:v3")
        append("&mode=transcribe")                        // original-language transcript
        append("&sample_rate=$SAMPLE_RATE")
        append("&input_audio_codec=pcm_s16le")
        // Pause-tolerant VAD (see constants above)
        append("&high_vad_sensitivity=false")
        append("&negative_frames_count=$VAD_NEGATIVE_FRAMES_COUNT")
        append("&negative_frames_window=$VAD_NEGATIVE_FRAMES_WINDOW")
        append("&negative_speech_threshold=$VAD_NEGATIVE_SPEECH_THRESHOLD")
        append("&min_speech_frames=$VAD_MIN_SPEECH_FRAMES")
        append("&pre_speech_pad_frames=$VAD_PRE_SPEECH_PAD_FRAMES")
        append("&vad_signals=true")                       // explicit speech start/stop events
    }

    private fun connect() {
        if (isStopped.get()) return

        val request = Request.Builder()
            .url(buildUrl())
            .addHeader("api-subscription-key", BuildConfig.SARVAM_API_KEY)
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "Connected")
                isConnected.set(true)
                reconnectAttempts = 0
                notifyListening(true)
                replayBufferedAudio()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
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
                            // Auth/quota errors are fatal — surface and stop.
                            onError(msg)
                        }
                        "events" -> Log.d(TAG, "VAD event: $text")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Parse error", e)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "Failure: ${t.message}")
                isConnected.set(false)
                notifyListening(false)
                scheduleReconnect()
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Server closing: $code $reason, isStopped=${isStopped.get()}")
                isConnected.set(false)
                try { webSocket.close(1000, null) } catch (_: Exception) { }
                notifyListening(false)
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "Closed: $code $reason")
                isConnected.set(false)
            }
        })
    }

    /**
     * Reconnect after a *server-initiated* close or a network failure, with
     * capped exponential backoff. No-op if the user already stopped. Because the
     * ring buffer is replayed on reconnect, audio spoken during the gap is not
     * lost — so from the user's perspective a pause never ends their turn.
     */
    private fun scheduleReconnect() {
        if (isStopped.get()) return
        if (reconnectAttempts >= RECONNECT_MAX_ATTEMPTS) {
            Log.e(TAG, "Max reconnect attempts reached — giving up")
            onError("Voice connection lost. Please tap the mic to try again.")
            return
        }
        val delay = (RECONNECT_BASE_DELAY_MS * (1L shl reconnectAttempts))
            .coerceAtMost(RECONNECT_MAX_DELAY_MS)
        reconnectAttempts++
        Log.d(TAG, "Reconnecting in ${delay}ms (attempt $reconnectAttempts)")
        mainHandler.postDelayed({ if (!isStopped.get()) connect() }, delay)
    }

    private fun replayBufferedAudio() {
        val snapshot: List<ByteArray>
        synchronized(audioRing) { snapshot = audioRing.toList() }
        if (snapshot.isEmpty()) return
        Log.d(TAG, "Replaying ${snapshot.size} buffered chunk(s) after (re)connect")
        for (chunk in snapshot) sendChunk(chunk)
    }

    private fun sendChunk(data: ByteArray) {
        val base64Audio = android.util.Base64.encodeToString(data, android.util.Base64.NO_WRAP)
        val message = JSONObject().apply {
            put("audio", JSONObject().apply {
                put("data", base64Audio)
                put("sample_rate", SAMPLE_RATE.toString())
                put("encoding", "audio/wav")
            })
        }
        try {
            webSocket?.send(message.toString())
        } catch (e: Exception) {
            Log.e(TAG, "send failed", e)
        }
    }

    private fun notifyListening(listening: Boolean) {
        if (isStopped.get() && listening) return
        mainHandler.post { onListeningChanged(listening) }
    }
}
