package com.myra.assistant.gemini

import com.myra.assistant.data.model.ChatMessage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Outcome of a REST chat call — failures carry Google's own error text. */
sealed class RestResult {
    data class Ok(val text: String) : RestResult()
    data class Fail(val reason: String) : RestResult()
}

/**
 * Plain REST access to Gemini (generateContent) for the typed chat.
 *
 * The voice conversation runs over the Live websocket; typed chat uses
 * this client so it always works — even when the voice session is off —
 * and so photos can be attached (inlineData) for vision questions.
 * Uses the same API key the user saved for the Live session, passed the
 * same way the Live client passes it (query parameter).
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
     */
    fun ask(
        apiKey: String,
        question: String,
        jpegBase64: String? = null,
        history: List<ChatMessage> = emptyList()
    ): RestResult {
        val key = apiKey.trim()
        if (key.isBlank()) return RestResult.Fail("API key khali hai — Settings mein pehle Gemini API key daalo.")
        return try {
            val contents = JSONArray()

            // Recent context, cleaned for the API's rules: no error
            // bubbles, must start with a user turn, roles must alternate
            // (consecutive same-role turns are merged).
            val cleaned = mutableListOf<Pair<String, String>>()
            for (m in history.takeLast(10)) {
                val text = m.text.trim()
                if (text.isBlank() || text.startsWith("⚠️")) continue
                val role = if (m.role == ChatMessage.Role.USER) "user" else "model"
                if (cleaned.isEmpty() && role != "user") continue
                if (cleaned.isNotEmpty() && cleaned.last().first == role) {
                    val prev = cleaned.removeAt(cleaned.lastIndex)
                    cleaned.add(role to prev.second + "\n" + text)
                } else {
                    cleaned.add(role to text)
                }
            }
            // A trailing model turn would collide with the new user turn
            // appended below only if roles repeat — model-then-user is
            // fine, but a trailing user turn must be merged into it.
            var pendingUserPrefix = ""
            if (cleaned.isNotEmpty() && cleaned.last().first == "user") {
                pendingUserPrefix = cleaned.removeAt(cleaned.lastIndex).second + "\n"
            }
            for ((role, text) in cleaned) {
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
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
            parts.put(JSONObject().put("text", pendingUserPrefix + question))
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
                .url("$ENDPOINT?key=$key")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val googleMsg = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        null
                    }
                    return RestResult.Fail(
                        "Google error ${resp.code}: ${googleMsg ?: "koi tafseel nahi mili"}"
                    )
                }
                val json = JSONObject(raw)
                val partsOut = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: return RestResult.Fail("Google se khaali jawab aaya — dobara try karo.")
                val sb = StringBuilder()
                for (i in 0 until partsOut.length()) {
                    val p = partsOut.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought")) continue // skip internal reasoning parts
                    p.optString("text").let { sb.append(it) }
                }
                val text = sb.toString().trim()
                if (text.isBlank()) RestResult.Fail("Google se khaali jawab aaya — dobara try karo.")
                else RestResult.Ok(text)
            }
        } catch (e: Exception) {
            RestResult.Fail("Network masla: ${e.message ?: "internet nahi chal raha"}")
        }
    }
}
