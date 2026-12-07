package com.myra.assistant.data.model

/** A single line of conversation shown in chat history and the live transcript. */
data class ChatMessage(
    val id: Long = 0,
    val role: Role,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    /** Local file path of an attached photo, when the message carries one. */
    val imagePath: String? = null,
    /** Local file path + display name of an attached document, if any. */
    val docPath: String? = null,
    val docName: String? = null
) {
    enum class Role { USER, ASSISTANT }
}
