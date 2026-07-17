package com.example.finguard.ui.chat

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.animation.LinearInterpolator
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.finguard.R
import com.example.finguard.engine.assistant.AssistantOrchestrator
import com.example.finguard.engine.assistant.AssistantReply
import com.example.finguard.engine.assistant.ClarificationType
import com.example.finguard.ui.BaseActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class ChatbotActivity : BaseActivity() {

    private lateinit var rvChatMessages: RecyclerView
    private lateinit var etMessageInput: EditText
    private lateinit var btnSendMessage: ImageButton
    private lateinit var btnVoiceInput: ImageButton
    private lateinit var chatAdapter: ChatAdapter

    private val messages = mutableListOf<ChatMessage>()

    // ── Voice recording state ──────────────────────────────────────
    private var isRecording = false
    private var isTransitioning = false  // Prevents button spam
    private var voiceRecorder: VoiceRecorder? = null
    private var sarvamWsClient: SarvamWebSocketClient? = null
    private var pulseAnimator: ObjectAnimator? = null

    // Accumulates all final transcripts across the session
    private val accumulatedTranscript = StringBuilder()

    // The conversational "brain" — NLU + response/action generation.
    private val orchestrator by lazy { AssistantOrchestrator(applicationContext) }
    // Last committed segment — used to drop an exact duplicate re-emitted after a
    // reconnect (audio replay can re-produce the same final transcript).
    private var lastCommittedSegment: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chatbot)

        setupCommonNavigation()
        setActiveNavTab(R.id.navChatbot)

        rvChatMessages = findViewById(R.id.rvChatMessages)
        etMessageInput = findViewById(R.id.etMessageInput)
        btnSendMessage = findViewById(R.id.btnSendMessage)
        btnVoiceInput = findViewById(R.id.btnVoiceInput)

        chatAdapter = ChatAdapter()
        rvChatMessages.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true // Start from bottom
        }
        rvChatMessages.adapter = chatAdapter

        setupListeners()

        // Greeting + quick-start options. Everything the user says next (typed or
        // spoken, in any language) is routed through the assistant orchestrator,
        // which replies in the user's own language.
        // Greet in the user's chosen language (the assistant then adapts to whatever
        // the user actually types/speaks).
        val hi = com.example.finguard.accessibility.AccessibilityPrefs.spokenLanguage(this) == "hi" ||
            com.example.finguard.accessibility.AccessibilityPrefs.appLanguage(this) == "hi"
        addMessage(ChatMessage(
            text = if (hi)
                "नमस्ते! मैं फिनगार्ड असिस्टेंट हूँ। बताइए क्या हुआ — आप टाइप कर सकते हैं, " +
                    "या माइक दबाकर अपनी भाषा में बोल सकते हैं।"
            else
                "Hello! I'm FinGuard Assistant. Tell me what happened — you can type, " +
                    "or tap the mic and speak in your own language.",
            sender = SenderType.BOT
        ))
        addMessage(ChatMessage(
            text = if (hi) "मैं आपकी कैसे मदद कर सकता हूँ?" else "How can I help you today?",
            sender = SenderType.BOT,
            type = MessageType.MCQ,
            options = if (hi) listOf(
                "मेरे पैसे चले गए / अनधिकृत लेन-देन",
                "अभी कोई मुझ पर दबाव डाल रहा है",
                "क्या यह संदेश या नंबर स्कैम है?",
                "किसी संदिग्ध नंबर की रिपोर्ट करें"
            ) else listOf(
                "I lost money / unauthorized transaction",
                "Someone is pressuring me right now",
                "Is this message or number a scam?",
                "Report a suspicious number"
            ),
            onOptionSelected = { selected ->
                addUserMessage(selected)
                sendToAssistant(selected)
            }
        ))
    }

    private fun setupListeners() {
        btnSendMessage.setOnClickListener {
            val text = etMessageInput.text.toString().trim()
            if (text.isNotEmpty()) {
                // If we're recording, stop first
                if (isRecording) {
                    stopRecording()
                }
                addUserMessage(text)
                etMessageInput.text.clear()

                sendToAssistant(text)
            }
        }

        btnVoiceInput.setOnClickListener {
            // Prevent double-taps during state transitions
            if (isTransitioning) return@setOnClickListener

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1001)
                return@setOnClickListener
            }
            toggleRecording()
        }
    }

    private fun addUserMessage(text: String) {
        addMessage(ChatMessage(text = text, sender = SenderType.USER))
    }

    private fun simulateBotResponse(text: String) {
        CoroutineScope(Dispatchers.Main).launch {
            delay(500) // Simulate network delay
            addMessage(ChatMessage(text = text, sender = SenderType.BOT))
        }
    }

    private fun addMessage(message: ChatMessage) {
        messages.add(message)
        chatAdapter.submitList(messages.toList())
        rvChatMessages.smoothScrollToPosition(messages.size - 1)
    }

    // ═══════════════════════════════════════════════════════════════
    //  ASSISTANT (NLU + response / action generation)
    // ═══════════════════════════════════════════════════════════════

    /** Send a user message to the orchestrator and render whatever it returns. */
    private fun sendToAssistant(userText: String) {
        val typingId = showTyping()
        lifecycleScope.launch {
            val replies = orchestrator.handleUserMessage(userText)
            removeMessage(typingId)
            renderReplies(replies)
        }
    }

    /** Turn orchestrator replies into chat bubbles, wiring answers back to it. */
    private fun renderReplies(replies: List<AssistantReply>) {
        for (reply in replies) {
            when (reply) {
                is AssistantReply.Text -> addMessage(
                    ChatMessage(text = reply.text, sender = SenderType.BOT)
                )

                is AssistantReply.Question -> addMessage(
                    ChatMessage(
                        text = reply.text,
                        sender = SenderType.BOT,
                        type = if (reply.type == ClarificationType.MCQ)
                            MessageType.MCQ else MessageType.FILL_IN_BLANK,
                        options = reply.options.takeIf { it.isNotEmpty() },
                        onOptionSelected = { opt ->
                            addUserMessage(opt); sendToAssistant(opt)
                        },
                        onFillInBlankSubmit = { input ->
                            addUserMessage(input); sendToAssistant(input)
                        }
                    )
                )

                is AssistantReply.Confirm -> addMessage(
                    ChatMessage(
                        text = reply.text,
                        sender = SenderType.BOT,
                        type = MessageType.MCQ,
                        options = listOf(reply.yesLabel, reply.noLabel),
                        onOptionSelected = { opt ->
                            addUserMessage(opt)
                            val accepted = opt == reply.yesLabel
                            val typingId = showTyping()
                            lifecycleScope.launch {
                                val r = orchestrator.confirmPendingAction(accepted)
                                removeMessage(typingId)
                                renderReplies(r)
                            }
                        }
                    )
                )
            }
        }
    }

    /** Transient "…" bot bubble shown while the assistant is thinking. */
    private fun showTyping(): String {
        val typing = ChatMessage(text = "…", sender = SenderType.BOT)
        messages.add(typing)
        chatAdapter.submitList(messages.toList())
        rvChatMessages.smoothScrollToPosition(messages.size - 1)
        return typing.id
    }

    private fun removeMessage(id: String) {
        val idx = messages.indexOfFirst { it.id == id }
        if (idx >= 0) {
            messages.removeAt(idx)
            chatAdapter.submitList(messages.toList())
        }
    }

    // ═══════════════════════════════════════════════════════════════
    //  VOICE RECORDING
    // ═══════════════════════════════════════════════════════════════

    private fun toggleRecording() {
        if (isRecording) {
            stopRecording()
        } else {
            startRecording()
        }
    }

    private fun startRecording() {
        isTransitioning = true

        // Remember whatever text is already in the input box
        val existingText = etMessageInput.text.toString()
        accumulatedTranscript.clear()
        lastCommittedSegment = ""
        if (existingText.isNotEmpty()) {
            accumulatedTranscript.append(existingText)
            if (!existingText.endsWith(" ")) {
                accumulatedTranscript.append(" ")
            }
        }

        // Update UI to "recording" state
        isRecording = true
        etMessageInput.hint = "\uD83C\uDFA4 Listening... Speak now"
        // Prevent the EditText from stealing focus and popping the keyboard
        etMessageInput.isFocusable = false
        etMessageInput.isFocusableInTouchMode = false
        // Hide keyboard if it's currently showing
        val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(etMessageInput.windowToken, 0)
        btnVoiceInput.setColorFilter(ContextCompat.getColor(this, android.R.color.holo_red_light))
        startPulseAnimation()

        startSarvamConnection()

        // Create audio recorder
        voiceRecorder = VoiceRecorder(
            onAudioData = { data ->
                sarvamWsClient?.sendAudio(data)
            },
            onError = { e ->
                Log.e("ChatbotActivity", "Audio error", e)
                runOnUiThread { stopRecording() }
            }
        )
        voiceRecorder?.start()

        isTransitioning = false
    }

    /**
     * Opens ONE long-lived Sarvam connection for the whole recording session.
     *
     * Reconnection, audio buffering and pause tolerance are all handled inside
     * [SarvamWebSocketClient] now, so the activity no longer tears down and
     * re-creates the client on every VAD silence. Each finalized utterance
     * arrives via [onTranscriptReceived] as a separate segment to append.
     */
    private fun startSarvamConnection() {
        sarvamWsClient?.stop()
        sarvamWsClient = SarvamWebSocketClient(
            onTranscriptReceived = { transcript, _ ->
                runOnUiThread { appendTranscriptSegment(transcript) }
            },
            onError = { error ->
                Log.e("ChatbotActivity", "STT Error: $error")
                runOnUiThread {
                    if (!isRecording) return@runOnUiThread
                    Toast.makeText(this@ChatbotActivity, "Voice error: $error", Toast.LENGTH_SHORT).show()
                    stopRecording()
                }
            },
            onListeningChanged = { listening ->
                runOnUiThread {
                    if (!isRecording) return@runOnUiThread
                    // Reflect (re)connection state without cutting the user off —
                    // audio keeps buffering while we reconnect.
                    etMessageInput.hint = if (listening)
                        "🎤 Listening... Speak now"
                    else
                        "⏳ Reconnecting... keep speaking"
                }
            }
        )
        sarvamWsClient?.start()
    }

    /**
     * Appends one finalized transcript segment to the input box.
     *
     * Sarvam emits one *final* `data` message per speech segment (there are no
     * word-by-word partials), so the live "typing" effect comes from segments
     * finalizing at ~1.2 s pauses (see VAD tuning in [SarvamWebSocketClient]).
     * Segments are concatenated, not replaced. A segment identical to the one we
     * just committed is dropped, to absorb the rare duplicate re-emitted after a
     * reconnect audio-replay.
     */
    private fun appendTranscriptSegment(segment: String) {
        if (!isRecording) return
        val clean = segment.trim()
        if (clean.isEmpty()) return
        if (clean == lastCommittedSegment) return  // duplicate replay after reconnect
        lastCommittedSegment = clean

        val before = accumulatedTranscript.toString()
        val separator = if (before.isNotEmpty() && !before.endsWith(" ")) " " else ""
        val fullText = before + separator + clean
        // Editable.replace() updates text without stealing focus / opening keyboard
        etMessageInput.text.replace(0, etMessageInput.text.length, fullText)
        accumulatedTranscript.clear()
        accumulatedTranscript.append(fullText)
    }

    private fun stopRecording() {
        if (!isRecording && !isTransitioning) return
        isTransitioning = true
        isRecording = false

        // Stop audio first so no more data gets sent
        voiceRecorder?.stop()
        voiceRecorder = null

        // Flush and close WebSocket
        sarvamWsClient?.stop()
        sarvamWsClient = null

        // Reset UI — re-enable EditText focus
        etMessageInput.isFocusable = true
        etMessageInput.isFocusableInTouchMode = true
        etMessageInput.hint = "Type a message..."
        btnVoiceInput.clearColorFilter()
        stopPulseAnimation()

        isTransitioning = false
    }

    // ── Pulse animation on the mic button while recording ──────────
    private fun startPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = ObjectAnimator.ofFloat(btnVoiceInput, "alpha", 1f, 0.3f).apply {
            duration = 600
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopPulseAnimation() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        btnVoiceInput.alpha = 1f
    }

    // ── Permissions ────────────────────────────────────────────────
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            toggleRecording()
        } else if (requestCode == 1001) {
            Toast.makeText(this, "Microphone permission required for voice input", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isRecording) {
            stopRecording()
        }
    }
}
