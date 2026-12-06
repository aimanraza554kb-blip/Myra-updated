package com.myra.assistant.gemini

import com.myra.assistant.data.model.ChatMessage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Plain REST access to Gemini (generateContent) for the typed chat.
 *
 * The voice conversation runs over the Live websocket; typed chat uses
 * this client so it always works — even when the voice session is off —
 * and so photos can be attached (inlineData) for vision questions.
 * Uses the same API key the user saved for the Live session.
 */
object GeminiRestClient {

    // Vision-capable, fast and cheap — used for chat + photo questions
    // regardless of which Live voice model is selected in Settings.
    private const val CHAT_MODEL = "gemini-2.5-flash"
    private const val ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/$CHAT_MODEL:generateContent"

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * Ask Gemini a question, optionally with a JPEG photo attached.
     * [history] carries earlier chat turns so follow-up questions work.
     * Returns the reply text, or null on any failure.
     */
    fun ask(
        apiKey: String,
        question: String,
        jpegBase64: String? = null,
        history: List<ChatMessage> = emptyList()
    ): String? {
        if (apiKey.isBlank()) return null
        return try {
            val contents = JSONArray()

            // Recent context (text turns only), oldest first.
            for (m in history.takeLast(10)) {
                if (m.text.isBlank()) continue
                contents.put(
                    JSONObject()
                        .put("role", if (m.role == ChatMessage.Role.USER) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.text)))
                )
            }

            val parts = JSONArray()
            if (jpegBase64 != null) {
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", jpegBase64)
                    )
                )
            }
            parts.put(JSONObject().put("text", question))
            contents.put(JSONObject().put("role", "user").put("parts", parts))

            val body = JSONObject()
                .put("contents", contents)
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                "You are MYRA, a friendly assistant. Reply helpfully and briefly, " +
                                    "in the same language the user writes in (Urdu, Roman Urdu or English)."
                            )
                        )
                    )
                )

            val request = Request.Builder()
                .url(ENDPOINT)
                .header("x-goog-api-key", apiKey)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string() ?: return null)
                val partsOut = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return null
                val sb = StringBuilder()
                for (i in 0 until partsOut.length()) {
                    partsOut.optJSONObject(i)?.optString("text")?.let { sb.append(it) }
                }
                sb.toString().trim().ifBlank { null }
            }
        } catch (e: Exception) {
            null
        }
    }
}
