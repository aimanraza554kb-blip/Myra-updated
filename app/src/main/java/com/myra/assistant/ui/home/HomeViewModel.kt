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

    // Live text of the reply currently streaming in (null when idle).
    private val _streamingText = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText

    private var perfReqCounter = 0

    private fun perfLog(reqId: Int, stage: String, since: Long) {
        android.util.Log.d(
            "MYRA_PERFORMANCE",
            "req=$reqId stage=$stage at +${System.currentTimeMillis() - since}ms"
        )
    }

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
    private var creatorFlow = false

    // SHA-256 of the owner's admin password (plain text is not kept in code).
    private val ADMIN_PASSWORD_SHA256 =
        "cc461a186ed679ec323ad9bd9c7dd8d094e391c93f69697e63e95a6b15083c56"

    private fun sha256(text: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun sendChatText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return
        val lower = trimmed.lowercase()
        // Owner's admin gate: chat commands toggle the unfiltered mode.
        // The password attempt is never saved and never sent to Google.
        if (awaitingAdminPassword) {
            awaitingAdminPassword = false
            val viaCreator = creatorFlow
            creatorFlow = false
            viewModelScope.launch {
                if (sha256(trimmed) == ADMIN_PASSWORD_SHA256) {
                    settings.setAdminMode(true)
                    conversation.add(
                        ChatMessage.Role.ASSISTANT,
                        if (viaCreator)
                            "Hello Salman, admin mode activated. Filtration is now at minimum. Type 'filtration on' to turn it back on."
                        else
                            "Admin mode ON. Filtration is now at minimum. Type 'filtration on' to turn it back on."
                    )
                } else {
                    settings.setAdminMode(false)
                    conversation.add(
                        ChatMessage.Role.ASSISTANT,
                        "Wrong password. Admin mode is off."
                    )
                }
            }
            return
        }
        val normalized = lower.replace(Regex("[^a-z ]"), "").replace(Regex("\\s+"), " ").trim()
        val isCreatorClaim = normalized.contains("i am your creator") ||
            normalized.contains("i am you your creator") ||
            normalized.contains("i am the creator")
        if (isCreatorClaim ||
            lower == "remove filtration" || lower == "remove filter" ||
            lower == "filtration hatao" || lower == "admin mode" ||
            lower == "filtration off"
        ) {
            viewModelScope.launch {
                if (settings.adminMode()) {
                    conversation.add(ChatMessage.Role.ASSISTANT, "Admin mode is already ON.")
                } else {
                    awaitingAdminPassword = true
                    creatorFlow = isCreatorClaim
                    conversation.add(ChatMessage.Role.ASSISTANT, "Enter admin password:")
                }
            }
            return
        }
        if (lower == "filtration lagao" || lower == "admin off" ||
            lower == "filtration on"
        ) {
            viewModelScope.launch {
                settings.setAdminMode(false)
                conversation.add(
                    ChatMessage.Role.ASSISTANT,
                    "Admin mode OFF. Filtration is back to normal."
                )
            }
            return
        }
        val imagePrompt = imagePromptFor(trimmed)
        if (imagePrompt != null) {
            generateImage(imagePrompt, trimmed)
            return
        }
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, trimmed)
            val perfReq = ++perfReqCounter
            val perfStart = System.currentTimeMillis()
            perfLog(perfReq, "submit", perfStart)
            _chatBusy.value = true
            try {
                val history = conversation.recentForContext(11).dropLast(1)
                when (val result = withContext(Dispatchers.IO) {
                    GeminiRestClient.ask(settings.apiKey(), trimmed, null, history, settings.memory(), settings.adminMode(), onPartial = { partial -> _streamingText.value = partial })
                }) {
                    is com.myra.assistant.gemini.RestResult.Ok -> {
                        conversation.add(ChatMessage.Role.ASSISTANT, result.text)
                        refreshMemory()
                    }
                    is com.myra.assistant.gemini.RestResult.Fail ->
                        conversation.add(ChatMessage.Role.ASSISTANT, "⚠️ ${result.reason}")
                }
                perfLog(perfReq, "total", perfStart)
            } finally {
                _chatBusy.value = false
                _streamingText.value = null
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
                        settings.apiKey(), q, prepared.map { it.second }, history, settings.memory(), settings.adminMode(),
                        onPartial = { partial -> _streamingText.value = partial }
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
                _streamingText.value = null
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
                    GeminiRestClient.askDocument(settings.apiKey(), full, pdfParts, history, settings.memory(), settings.adminMode(), onPartial = { partial -> _streamingText.value = partial })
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
                _streamingText.value = null
            }
        }
    }

    /** Delete every chat message (MYRA's memory of the user is kept). */
    fun clearChat() {
        viewModelScope.launch { conversation.clear() }
    }

    /**
     * The picture description when a chat message is clearly an
     * image-generation request ("image banao ...", "tasveer banao
     * ...", "generate image ...", "draw ..."), or null for ordinary
     * chat — ordinary messages keep flowing to the text reply path
     * exactly as before.
     */
    private fun imagePromptFor(text: String): String? {
        val lower = text.lowercase().trim()
        val prefixes = listOf(
            "image banao", "image bana", "photo banao", "photo bana",
            "tasveer banao", "tasveer bana", "picture banao", "pic banao",
            "generate image", "create image", "make an image",
            "make image", "image generate", "image of", "draw",
            "create an image", "generate an image", "create a image",
            "create a picture", "generate a picture", "make a picture",
            "create a photo", "generate a photo", "photo of",
            "picture of", "paint"
        )
        for (p in prefixes) {
            if (lower == p || lower.startsWith("$p ")) {
                val rest = text.substring(p.length)
                    .trim().trimStart(':', '-', ' ').trim()
                    .removePrefix("of ").trim()
                return rest.ifBlank { null }
            }
        }
        val contains = listOf(
            "ki image banao", "ki photo banao", "ki tasveer banao",
            "ka image banao", "ki image bana do", "ki photo bana do",
            "image bana do", "photo bana do", "tasveer bana do",
            "image bana de", "photo bana de",
            "create an image", "generate an image", "create a picture",
            "generate a picture", "make an image"
        )
        if (contains.any { lower.contains(it) }) return text

        // Mixed Roman Urdu / English requests in any word order:
        // an image noun plus a "make it" verb anywhere in the
        // sentence ("ek sher ki tasveer bnao", "mujhe image
        // chahiye", "photo bana do mujhe") also counts.
        val tokens = lower.split(Regex("[^a-z]+")).filter { it.isNotBlank() }
        val nouns = setOf(
            "image", "photo", "tasveer", "tasvir", "picture", "pic",
            "wallpaper", "logo", "poster", "sketch"
        )
        val verbs = setOf(
            "bana", "banao", "bnao", "banaao", "banani", "banana",
            "chahiye", "create", "generate", "make", "draw", "paint",
            "bhej", "bhejo", "dikhao", "dikha"
        )
        if (tokens.any { it in nouns } && tokens.any { it in verbs }) {
            return text
        }
        // Urdu script: a picture word with a make/want word.
        if (text.contains("تصویر") &&
            (text.contains("بن") || text.contains("چاہیے"))
        ) {
            return text
        }
        return null
    }

    /**
     * Paint the requested picture with Gemini's image model and drop
     * it into the chat as one of MYRA's photo bubbles (the same
     * rendering user photos already use). Nothing else in the chat
     * flow is touched.
     */
    private fun generateImage(prompt: String, originalText: String) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            conversation.add(ChatMessage.Role.USER, originalText)
            _chatBusy.value = true
            try {
                when (val result = withContext(Dispatchers.IO) {
                    com.myra.assistant.gemini.GeminiImageClient.generateImage(
                        settings.apiKey(), prompt
                    )
                }) {
                    is com.myra.assistant.gemini.ImageGenResult.Ok -> {
                        val saved = withContext(Dispatchers.IO) {
                            try {
                                val dir = File(context.filesDir, "chat_images")
                                    .apply { mkdirs() }
                                val ext = when (result.mimeType) {
                                    "image/jpeg" -> "jpg"
                                    "image/webp" -> "webp"
                                    else -> "png"
                                }
                                val file = File(
                                    dir,
                                    "gen_${System.currentTimeMillis()}.$ext"
                                )
                                file.writeBytes(result.bytes)
                                file.absolutePath
                            } catch (e: Exception) {
                                null
                            }
                        }
                        if (saved != null) {
                            conversation.add(
                                ChatMessage.Role.ASSISTANT, "",
                                imagePath = saved
                            )
                        } else {
                            conversation.add(
                                ChatMessage.Role.ASSISTANT,
                                "⚠️ Image ban gayi thi lekin save nahi ho saki."
                            )
                        }
                    }
                    is com.myra.assistant.gemini.ImageGenResult.Fail ->
                        conversation.add(
                            ChatMessage.Role.ASSISTANT,
                            "⚠️ ${result.reason}"
                        )
                }
            } finally {
                _chatBusy.value = false
            }
        }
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
