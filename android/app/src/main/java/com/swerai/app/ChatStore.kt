package com.swerai.app

data class ChatMessage(
    val role: String,
    val text: String,
    val isError: Boolean = false,
    val isTyping: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * In-memory chat history for the current app session. Keeping it here means
 * the conversation survives configuration changes without a database.
 */
object ChatStore {
    const val ROLE_USER = "user"
    const val ROLE_MODEL = "model"

    val messages: MutableList<ChatMessage> = mutableListOf()
    var awaitingName: Boolean = false

    fun add(message: ChatMessage) {
        messages.add(message)
    }

    fun clear() {
        messages.clear()
        awaitingName = false
    }
}
