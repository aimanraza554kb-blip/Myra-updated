package com.myra.assistant.gemini

import android.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Result of one image-generation request. */
sealed class ImageGenResult {
    data class Ok(val bytes: ByteArray, val mimeType: String) : ImageGenResult()
    data class Fail(val reason: String, val modelUnavailable: Boolean = false) :
        ImageGenResult()
}

/**
 * Image generation through the Gemini API, with the same API key
 * the chat already uses. Kept in its own file on purpose: the text
 * chat path in GeminiRestClient stays exactly as it is.
 */
object GeminiImageClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Image-capable models, best first. When one is unavailable for
    // the key, the next is tried.
    private val MODELS = listOf(
        "gemini-2.5-flash-image",
        "gemini-3-pro-image-preview"
    )

    fun generateImage(apiKey: String, prompt: String): ImageGenResult {
        if (apiKey.isBlank()) {
            return ImageGenResult.Fail(
                "API key khali hai — Settings mein pehle Gemini API key daalo."
            )
        }
        var lastFail: ImageGenResult.Fail? = null
        for (model in MODELS) {
            val result = generateWith(model, apiKey, prompt)
            if (result is ImageGenResult.Ok) return result
            val fail = result as ImageGenResult.Fail
            lastFail = fail
            // A refusal or a bad prompt would only repeat on the next
            // model; a missing model or a busy one is worth a retry.
            if (!fail.modelUnavailable) return fail
        }
        // Gemini's free-plan image quota is tiny (and zero for the
        // Pro image model), so when it runs out the picture is made
        // by a free keyless service instead of failing outright.
        val free = generateViaPollinations(prompt)
        if (free is ImageGenResult.Ok) return free
        return lastFail ?: free
    }

    /** Free, no-key image generation (pollinations.ai). */
    private fun generateViaPollinations(prompt: String): ImageGenResult {
        val encoded = java.net.URLEncoder.encode(prompt, "UTF-8")
        val seed = (0..999999).random()
        val url = "https://image.pollinations.ai/prompt/" + encoded +
            "?width=1024&height=1024&nologo=true&seed=" + seed
        val request = Request.Builder().url(url).get().build()
        return try {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    ImageGenResult.Fail("Free image service error ${resp.code}")
                } else {
                    val mime = resp.body?.contentType()?.toString()
                        ?.substringBefore(";") ?: "image/jpeg"
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.size > 5000) {
                        ImageGenResult.Ok(bytes, mime)
                    } else {
                        ImageGenResult.Fail(
                            "Free image service ne khali jawab bheja."
                        )
                    }
                }
            }
        } catch (e: Exception) {
            ImageGenResult.Fail("Network problem: ${e.message ?: "unknown"}")
        }
    }

    private fun generateWith(
        model: String,
        apiKey: String,
        prompt: String
    ): ImageGenResult {
        val body = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put(
                "generationConfig",
                JSONObject().put(
                    "responseModalities",
                    JSONArray().put("TEXT").put("IMAGE")
                )
            )
        }
        val request = Request.Builder()
            .url(
                "https://generativelanguage.googleapis.com/v1beta/models/" +
                    "$model:generateContent?key=$apiKey"
            )
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return try {
            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val googleMsg = try {
                        JSONObject(raw).optJSONObject("error")
                            ?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        null
                    }
                    val unavailable = resp.code == 404 ||
                        resp.code == 429 || resp.code == 503 ||
                        (googleMsg?.contains("not found", true) == true)
                    ImageGenResult.Fail(
                        googleMsg ?: "Google error ${resp.code}",
                        modelUnavailable = unavailable
                    )
                } else {
                    parseImage(raw)
                }
            }
        } catch (e: Exception) {
            ImageGenResult.Fail("Network problem: ${e.message ?: "unknown"}")
        }
    }

    private fun parseImage(raw: String): ImageGenResult {
        return try {
            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val block = root.optJSONObject("promptFeedback")
                    ?.optString("blockReason")
                return ImageGenResult.Fail(
                    if (!block.isNullOrBlank())
                        "Google ne ye image banane se mana kar diya ($block). " +
                            "Thora mukhtalif alfaaz mein describe karke try karo."
                    else "Google returned an empty reply."
                )
            }
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return ImageGenResult.Fail("Google returned an empty reply.")
            var textNote: String? = null
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                val inline = part.optJSONObject("inlineData")
                if (inline != null) {
                    val data = inline.optString("data")
                    val mime = inline.optString("mimeType", "image/png")
                    if (data.isNotBlank()) {
                        val bytes = Base64.decode(data, Base64.DEFAULT)
                        return ImageGenResult.Ok(bytes, mime)
                    }
                }
                val t = part.optString("text")
                if (t.isNotBlank()) textNote = t
            }
            ImageGenResult.Fail(
                textNote?.take(300) ?: "Model ne image nahi bheji."
            )
        } catch (e: Exception) {
            ImageGenResult.Fail("Image parse nahi ho saki: ${e.message ?: "unknown"}")
        }
    }
}
