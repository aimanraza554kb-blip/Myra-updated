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

    /** True while a typed-chat reply is being fetched — drives the
     *  typing indicator bubble in the chat screen. */
    private val _chatBusy = kotlinx.coroutines.flow.MutableStateFlow(false)
    val chatBusy: StateFlow<Boolean> = _chatBusy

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
     * Typed chat send — ALWAYS answered through the REST client, whether
     * the voice session is running or stopped, so the chat never depends
     * on the Live connection and always replies. (Voice conversation
     * itself still runs over the microphone/Live session as before.)
     */
    fun sendChatText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, trimmed)
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                when (val result = withContext(Dispatchers.IO) {
                    GeminiRestClient.ask(settings.apiKey(), trimmed, null, history)
                }) {
                    is com.myra.assistant.gemini.RestResult.Ok ->
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
                }
            } finally {
                _chatBusy.value = false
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
        val q = question.trim().ifBlank { "Tell me about this photo — what's in it?" }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) { prepareImage(context, imageUri) }
            if (prepared == null) {
                conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ Couldn't open the photo. Please try again.")
                return@launch
            }
            val (path, base64) = prepared
            conversation.add(ChatMessage.Role.USER, q, imagePath = path)
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                when (val result = withContext(Dispatchers.IO) {
                    GeminiRestClient.ask(settings.apiKey(), q, base64, history)
                }) {
                    is com.myra.assistant.gemini.RestResult.Ok ->
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
                }
            } finally {
                _chatBusy.value = false
            }
        }
    }

    fun sendDocumentQuestion(docUri: Uri, docName: String, question: String) {
        val context = getApplication<Application>()
        val q = question.trim().ifBlank { "Tell me about this document — what's in it?" }
        viewModelScope.launch {
            val prepared = try {
                withContext(Dispatchers.IO) { prepareDocument(context, docUri, docName) }
            } catch (e: IllegalArgumentException) {
                val msg = when (e.message) {
                    "too_big" -> "⚠️ That file is too big — documents up to about 12 MB work."
                    else -> "⚠️ This file type isn't supported yet — PDF and text files (.txt, .md, .csv) work."
                }
                conversation.add(ChatMessage.Role.ASSISTANT, msg)
                return@launch
            }
            if (prepared == null) {
                conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ Couldn't read that document. Please try again.")
                return@launch
            }
            conversation.add(
                ChatMessage.Role.USER, q,
                docPath = prepared.path, docName = docName
            )
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                val result = withContext(Dispatchers.IO) {
                    if (prepared.pdfBase64 != null) {
                        GeminiRestClient.askDocument(
                            settings.apiKey(), q, prepared.pdfBase64,
                            "application/pdf", history
                        )
                    } else {
                        val full = "Here is a document named \"$docName\":\n\n" +
                            prepared.text + "\n\nQuestion: " + q
                        GeminiRestClient.ask(settings.apiKey(), full, null, history)
                    }
                }
                when (result) {
                    is com.myra.assistant.gemini.RestResult.Ok ->
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
                }
            } finally {
                _chatBusy.value = false
            }
        }
    }

    private data class PreparedDoc(
        val path: String,
        val pdfBase64: String?,
        val text: String?
    )

    /** Copy the picked document into app storage; PDFs go to Gemini as
     *  inline data, text files are read and embedded in the prompt. */
    private fun prepareDocument(context: Application, uri: Uri, name: String): PreparedDoc? {
        val mime = context.contentResolver.getType(uri)
        val lower = name.lowercase()
        val isPdf = mime == "application/pdf" || lower.endsWith(".pdf")
        val isText = mime?.startsWith("text/") == true ||
            lower.endsWith(".txt") || lower.endsWith(".md") ||
            lower.endsWith(".csv") || lower.endsWith(".json")
        if (!isPdf && !isText) throw IllegalArgumentException("unsupported")
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return null
            if (isPdf && bytes.size > 12 * 1024 * 1024) {
                throw IllegalArgumentException("too_big")
            }
            val dir = File(context.filesDir, "chat_docs").apply { mkdirs() }
            val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val file = File(dir, "${System.currentTimeMillis()}_$safeName")
            file.writeBytes(bytes)
            if (isPdf) {
                PreparedDoc(
                    file.absolutePath,
                    Base64.encodeToString(bytes, Base64.NO_WRAP),
                    null
                )
            } else {
                PreparedDoc(
                    file.absolutePath, null,
                    String(bytes, Charsets.UTF_8).take(60000)
                )
            }
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            null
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
