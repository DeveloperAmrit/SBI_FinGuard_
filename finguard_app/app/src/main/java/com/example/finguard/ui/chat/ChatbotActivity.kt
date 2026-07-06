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
import com.example.finguard.R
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
        
        // Initial Greeting
        simulateBotResponse("Hello! I'm FinGuard Assistant. How can I help you protect your finances today?")
        
        // Example MCQ
        CoroutineScope(Dispatchers.Main).launch {
            delay(1000)
            addMessage(ChatMessage(
                text = "Are you facing any issues with a recent transaction?",
                sender = SenderType.BOT,
                type = MessageType.MCQ,
                options = listOf("Yes, I suspect fraud", "No, just checking", "I want to report a number"),
                onOptionSelected = { selectedOption ->
                    addUserMessage(selectedOption)
                    simulateBotResponse("You selected: $selectedOption. Let me help you with that.")
                    // Add a fill in the blank example next
                    CoroutineScope(Dispatchers.Main).launch {
                        delay(1000)
                        addMessage(ChatMessage(
                            text = "Please provide the transaction ID (if any):",
                            sender = SenderType.BOT,
                            type = MessageType.FILL_IN_BLANK,
                            onFillInBlankSubmit = { input ->
                                addUserMessage(input)
                                simulateBotResponse("Thank you. We are analyzing transaction $input.")
                            }
                        ))
                    }
                }
            ))
        }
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
                
                // Simulate processing
                simulateBotResponse("I'm analyzing your request: \"$text\"...")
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
     * Creates (or re-creates) the WebSocket connection to Sarvam.
     * Called on initial start and also when the server closes the
     * connection mid-session (e.g. after a VAD silence).
     */
    private fun startSarvamConnection() {
        // Don't call stop() on the old client — it's already closed by the server.
        // Just drop the reference and create a fresh one.
        sarvamWsClient = null
        sarvamWsClient = SarvamWebSocketClient(
            onTranscriptReceived = { transcript, _ ->
                runOnUiThread {
                    if (!isRecording) return@runOnUiThread
                    // Append this transcript segment
                    val before = accumulatedTranscript.toString()
                    val separator = if (before.isNotEmpty() && !before.endsWith(" ")) " " else ""
                    val fullText = before + separator + transcript
                    // Use Editable.replace() to avoid stealing focus / opening keyboard
                    etMessageInput.text.replace(0, etMessageInput.text.length, fullText)
                    // Update accumulated
                    accumulatedTranscript.clear()
                    accumulatedTranscript.append(fullText)
                }
            },
            onError = { error ->
                Log.e("ChatbotActivity", "STT Error: $error")
                runOnUiThread {
                    if (!isRecording) return@runOnUiThread
                    if (error.contains("403", ignoreCase = true)) {
                        Toast.makeText(this@ChatbotActivity, "Voice error: $error", Toast.LENGTH_SHORT).show()
                        stopRecording()
                    }
                }
            },
            onDisconnected = {
                // Server closed the connection (e.g. after VAD silence).
                // Auto-reconnect if the user is still recording.
                runOnUiThread {
                    if (isRecording) {
                        Log.d("ChatbotActivity", "Server closed WS, reconnecting...")
                        startSarvamConnection()
                    }
                }
            }
        )
        sarvamWsClient?.start()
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
