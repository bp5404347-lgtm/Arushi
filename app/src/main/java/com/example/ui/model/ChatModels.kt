package com.example.ui.model

enum class MessageSender {
    USER,
    ARUSHI,
    SYSTEM
}

enum class VoiceOrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    EXECUTING_TOOL
}

data class ToolExecutionData(
    val toolName: String,
    val arguments: Map<String, Any?> = emptyMap(),
    val resultStatus: String = "SUCCESS",
    val resultMessage: String = "",
    val target: String = "",
    val detailNumber: String? = null
)

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val sender: MessageSender,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val languageTag: String? = null,
    val toolExecution: ToolExecutionData? = null,
    val isGenerating: Boolean = false
)

data class LanguageOption(
    val id: String,
    val displayName: String,
    val flagEmoji: String,
    val speechCode: String,
    val description: String
)

val AVAILABLE_LANGUAGES = listOf(
    LanguageOption(
        id = "auto",
        displayName = "Auto Multilingual",
        flagEmoji = "✨",
        speechCode = "hi-IN",
        description = "Detects Hindi, English, Hinglish & Marathi automatically"
    ),
    LanguageOption(
        id = "hinglish",
        displayName = "Hinglish (हिंदी + Eng)",
        flagEmoji = "🇮🇳",
        speechCode = "en-IN",
        description = "Natural Indian conversational mix (WhatsApp, YouTube kholo)"
    ),
    LanguageOption(
        id = "hindi",
        displayName = "Hindi (हिन्दी)",
        flagEmoji = "🇮🇳",
        speechCode = "hi-IN",
        description = "शुद्ध एवं सहज हिन्दी वार्तालाप"
    ),
    LanguageOption(
        id = "english",
        displayName = "English (Indian)",
        flagEmoji = "🌐",
        speechCode = "en-IN",
        description = "Warm Indian English accent and phrasing"
    ),
    LanguageOption(
        id = "marathi",
        displayName = "Marathi (मराठी)",
        flagEmoji = "🚩",
        speechCode = "mr-IN",
        description = "सहज आणि स्पष्ट मराठी संवाद"
    )
)
