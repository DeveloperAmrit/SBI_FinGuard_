package com.example.finguard.ui.chat

enum class MessageType {
    TEXT,
    MCQ,
    FILL_IN_BLANK
}

enum class SenderType {
    USER,
    BOT
}

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val sender: SenderType,
    val type: MessageType = MessageType.TEXT,
    val options: List<String>? = null, // For MCQ
    val onOptionSelected: ((String) -> Unit)? = null, // Callback for MCQ selection
    val onFillInBlankSubmit: ((String) -> Unit)? = null // Callback for Fill-in-the-blank submission
)
