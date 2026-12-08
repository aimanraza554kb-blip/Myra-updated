package com.myra.assistant.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val text: String,
    val timestamp: Long,
    /** Local file path of an attached photo, if any. */
    val imagePath: String? = null,
    /** Local file path + display name of an attached document, if any. */
    val docPath: String? = null,
    val docName: String? = null
)
