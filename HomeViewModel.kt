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
    private var awaitingAdminPassword = false
    /** True when the password prompt came from "I am your creator". */
    private var creatorLogin = false

    private fun sha256(text: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private enum class FilterCommand { ON, OFF }

    /**
     * Understands short filtration commands in plain English:
     * "filtration on" / "filtration off" (also "remove filtration",
     * "filter off", and the older Roman-Urdu forms). Longer sentences
     * are never treated as commands, so normal chat is not affected.
     */
    private fun parseFilterCommand(text: String): FilterCommand? {
        val words = text.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .trim()
            .split(Regex("\\s+"))
        if (words.isEmpty() || words.size > 3) return null
        if (words.none { it.startsWith("filtrat") || it.startsWith("filter") }) return null
        val off = words.any { it in setOf("off", "remove", "hatao", "hata", "disable") }
        val on = words.any { it in setOf("on", "lagao", "lgao", "lga", "add", "enable") }
        return when {
            off && !on -> FilterCommand.OFF
            on && !off -> FilterCommand.ON
            else -> null
        }
    }

    /** "I am your creator" and close variants (short messages only). */
    private fun isCreatorClaim(text: String): Boolean {
        val words = text.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .trim()
            .split(Regex("\\s+"))
        if (words.isEmpty() || words.size > 6) return false
        if (words.none { it == "creator" }) return false
        return words.any { it in setOf("i", "im", "am", "main", "hoon", "hun") }
    }

    /** Shows the command the user typed, then MYRA's status reply. */
    private fun filterReply(userText: String, reply: String) {
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, userText)
            conversation.add(ChatMessage.Role.ASSISTANT, reply)
        }
    }

    fun sendChatText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val command = parseFilterCommand(trimmed)
        val creatorClaim = isCreatorClaim(trimmed)

        // Waiting for the admin password: whatever is typed next is the
        // password attempt. It is never saved in the chat and never sent
        // to Google. (Typing a filtration command instead cancels the wait.)
        if (awaitingAdminPassword && command == null && !creatorClaim) {
            awaitingAdminPassword = false
            val forCreator = creatorLogin
            creatorLogin = false
            viewModelScope.launch {
                if (sha256(trimmed) == settings.adminPasswordHash()) {
                    settings.setAdminMode(true)
                    conversation.add(
                        ChatMessage.Role.ASSISTANT,
                        if (forCreator) "Hello Salman, Creator mode is ON. Filtration is OFF."
                        else "Correct password. Filtration is now OFF."
                    )
                } else {
                    conversation.add(
                        ChatMessage.Role.ASSISTANT,
                        if (forCreator) "Wrong password. I can't verify you as my creator."
                        else "Wrong password. Filtration stays ON. Type \"filtration off\" to try again."
                    )
                }
            }
            return
        }
        awaitingAdminPassword = false
        creatorLogin = false

        if (creatorClaim) {
            if (settings.adminMode()) {
                filterReply(trimmed, "Hello Salman, Creator mode is already ON.")
            } else {
                awaitingAdminPassword = true
                creatorLogin = true
                filterReply(trimmed, "Enter the admin password:")
            }
            return
        }

        when (command) {
            FilterCommand.OFF -> {
                if (settings.adminMode()) {
                    filterReply(trimmed, "Filtration is already OFF.")
                } else {
                    awaitingAdminPassword = true
                    filterReply(trimmed, "Enter the admin password:")
                }
                return
            }
            FilterCommand.ON -> {
                if (settings.adminMode()) {
                    settings.setAdminMode(false)
                    filterReply(trimmed, "Filtration is now ON.")
                } else {
                    filterReply(trimmed, "Filtration is already ON.")
                }
                return
            }
            null -> Unit
        }
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, trimmed)
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                when (val result = withContext(Dispatchers.IO) {
                    GeminiRestClient.ask(settings.apiKey(), trimmed, null, history, settings.memory(), settings.adminMode())
                }) {
                    is com.myra.assistant.gemini.RestResult.Ok -> {
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                        refreshMemory()
                    }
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
    fun sendPhotoQuestion(imageUris: List<Uri>, question: String) {
        val context = getApplication<Application>()
        val q = question.trim().ifBlank {
            if (imageUris.size > 1) "Tell me about these photos \u2014 what's in them?"
            else "Tell me about this photo \u2014 what's in it?"
        }
        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                imageUris.take(6).mapNotNull { prepareImage(context, it) }
            }
            if (prepared.isEmpty()) {
                conversation.add(ChatMessage.Role.ASSISTANT, "\u26a0\ufe0f Couldn't open the photo. Please try again.")
                return@launch
            }
            conversation.add(
                ChatMessage.Role.USER, q,
                imagePath = prepared.joinToString("\n") { it.first }
            )
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                when (val result = withContext(Dispatchers.IO) {
                    GeminiRestClient.askPhotos(
                        settings.apiKey(), q, prepared.map { it.second }, history, settings.memory(), settings.adminMode()
                    )
                }) {
                    is com.myra.assistant.gemini.RestResult.Ok -> {
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                        refreshMemory()
                    }
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "\u26a0\ufe0f ${result.reason}")
                }
            } finally {
                _chatBusy.value = false
            }
        }
    }

    fun sendDocumentQuestion(docs: List<Pair<Uri, String>>, question: String) {
        val context = getApplication<Application>()
        val q = question.trim().ifBlank {
            if (docs.size > 1) "Tell me about these documents \u2014 what's in them?"
            else "Tell me about this document \u2014 what's in it?"
        }
        viewModelScope.launch {
            val prepared = mutableListOf<Triple<PreparedDoc, String, String>>()
            var firstError: String? = null
            for ((uri, name) in docs.take(5)) {
                try {
                    val p = withContext(Dispatchers.IO) { prepareDocument(context, uri, name) }
                    if (p != null) {
                        prepared.add(Triple(p, name, p.path))
                    } else if (firstError == null) {
                        firstError = "read"
                    }
                } catch (e: IllegalArgumentException) {
                    if (firstError == null) firstError = e.message
                }
            }
            if (prepared.isEmpty()) {
                val msg = when (firstError) {
                    "too_big" -> "\u26a0\ufe0f That file is too big \u2014 documents up to about 12 MB work."
                    "unsupported" -> "\u26a0\ufe0f This file type isn't supported yet \u2014 PDF and text files (.txt, .md, .csv) work."
                    else -> "\u26a0\ufe0f Couldn't read that document. Please try again."
                }
                conversation.add(ChatMessage.Role.ASSISTANT, msg)
                return@launch
            }
            conversation.add(
                ChatMessage.Role.USER, q,
                docPath = prepared.joinToString("\n") { it.third },
                docName = prepared.joinToString("\n") { it.second }
            )
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                val result = withContext(Dispatchers.IO) {
                    val pdfParts = prepared.mapNotNull { (p, _, _) ->
                        p.pdfBase64?.let { "application/pdf" to it }
                    }
                    val textSections = prepared.mapNotNull { (p, name, _) ->
                        p.text?.let { "Document \"$name\":\n$it" }
                    }
                    val full = if (textSections.isNotEmpty()) {
                        "Here are documents:\n\n" +
                            textSections.joinToString("\n\n").take(60000) +
                            "\n\nQuestion: " + q
                    } else {
                        q
                    }
                    GeminiRestClient.askDocument(settings.apiKey(), full, pdfParts, history, settings.memory(), settings.adminMode())
                }
                when (result) {
                    is com.myra.assistant.gemini.RestResult.Ok -> {
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                        refreshMemory()
                    }
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "\u26a0\ufe0f ${result.reason}")
                }
            } finally {
                _chatBusy.value = false
            }
        }
    }

    /** Delete every chat message (MYRA's memory of the user is kept). */
    fun clearChat() {
        viewModelScope.launch { conversation.clear() }
    }

    /**
     * Best-effort memory update after a reply: MYRA re-reads the recent
     * chat and saves durable facts about the user, so new chats still
     * remember him. Runs quietly in the background.
     */
    private fun refreshMemory() {
        viewModelScope.launch {
            try {
                val chat = conversation.recentForContext(10)
                val updated = withContext(Dispatchers.IO) {
                    GeminiRestClient.updateMemory(
                        settings.apiKey(), settings.memory(), chat
                    )
                }
                if (updated != null && updated != settings.memory()) {
                    settings.setMemory(updated)
                }
            } catch (e: Exception) {
                // Memory is best-effort — never disturb the chat for it.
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
            val file = File(dir, "${System.currentTimeMillis()}_${(0..999999).random()}_$safeName")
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
            val file = File(dir, "img_${System.currentTimeMillis()}_${(0..999999).random()}.jpg")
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
