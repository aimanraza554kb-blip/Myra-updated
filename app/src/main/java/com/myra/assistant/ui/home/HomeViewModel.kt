package com.myra.assistant.ui.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myra.assistant.data.ServiceLocator
import com.myra.assistant.data.model.ChatMessage
import com.myra.assistant.data.model.ConnectionState
import com.myra.assistant.gemini.GeminiRestClient
import com.myra.assistant.service.MyraForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/** Drives the main voice screen and the chat screen. */
class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val session = ServiceLocator.voiceSessionManager
    private val conversation = ServiceLocator.conversationRepository
    private val settings = ServiceLocator.settingsRepository

    val connectionState: StateFlow<ConnectionState> = session.connectionState
    val inputTranscript: StateFlow<String> = session.inputTranscript
    val outputTranscript: StateFlow<String> = session.outputTranscript
    val amplitude: StateFlow<Float> = session.amplitude
    val micMuted: StateFlow<Boolean> = session.micMuted
    val playbackMuted: StateFlow<Boolean> = session.playbackMuted
    val active: StateFlow<Boolean> = session.active
    val lastError: StateFlow<String> = session.lastError

    val messages: StateFlow<List<ChatMessage>> =
        ServiceLocator.conversationRepository.observeMessages()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun toggleSession() {
        val context = getApplication<Application>()
        if (active.value) {
            MyraForegroundService.stop(context)
        } else {
            MyraForegroundService.startSession(context)
        }
    }

    fun toggleMic() = session.toggleMic()
    fun togglePlayback() = session.togglePlayback()
    fun interrupt() = session.interrupt()
    fun sendText(text: String) = session.sendText(text)

    /**
     * Typed chat send. While the voice session is live the text goes to
     * that session (MYRA can also act on it, e.g. phone tools); when the
     * session is off the chat still works through the REST client, so the
     * chat screen is never a dead end.
     */
    fun sendChatText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        if (active.value) {
            session.sendText(trimmed)
            return
        }
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, trimmed)
            val history = conversation.recentForContext(11).dropLast(1)
            when (val result = withContext(Dispatchers.IO) {
                GeminiRestClient.ask(settings.apiKey(), trimmed, null, history)
            }) {
                is com.myra.assistant.gemini.RestResult.Ok ->
                    conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                is com.myra.assistant.gemini.RestResult.Fail ->
                    conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
            }
        }
    }

    /**
     * Send a photo with an optional question. The photo is downscaled,
     * saved into the app's private storage (so it stays in the chat
     * history) and asked about through the vision-capable REST model.
     */
    fun sendPhotoQuestion(imageUri: Uri, question: String) {
        val context = getApplication<Application>()
        val q = question.trim().ifBlank { "Is photo ke baare mein batao — isme kya hai?" }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) { prepareImage(context, imageUri) }
            if (prepared == null) {
                conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ Photo khul nahi saki. Dobara try karo.")
                return@launch
            }
            val (path, base64) = prepared
            conversation.add(ChatMessage.Role.USER, q, imagePath = path)
            val history = conversation.recentForContext(11).dropLast(1)
            when (val result = withContext(Dispatchers.IO) {
                GeminiRestClient.ask(settings.apiKey(), q, base64, history)
            }) {
                is com.myra.assistant.gemini.RestResult.Ok ->
                    conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                is com.myra.assistant.gemini.RestResult.Fail ->
                    conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
            }
        }
    }

    /** Downscale to max 1024px, save as JPEG, return (file path, base64). */
    private fun prepareImage(context: Application, uri: Uri): Pair<String, String>? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val original = input.use { BitmapFactory.decodeStream(it) } ?: return null

            val maxDim = 1024
            val scale = minOf(1f, maxDim.toFloat() / maxOf(original.width, original.height))
            val bitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else original

            val dir = File(context.filesDir, "chat_images").apply { mkdirs() }
            val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out) }

            val bytes = ByteArrayOutputStream()
                .also { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                .toByteArray()
            file.absolutePath to Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }
}
