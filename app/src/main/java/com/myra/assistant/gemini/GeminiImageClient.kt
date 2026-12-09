package com.myra.assistant.gemini

import android.net.Uri
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Result of one image-generation request. */
sealed class ImageGenResult {
    data class Ok(val bytes: ByteArray, val mimeType: String) : ImageGenResult()
    data class Fail(val reason: String, val rateLimited: Boolean = false) :
        ImageGenResult()
}

/**
 * Image generation through a free third-party service
 * (pollinations.ai) — no Gemini image models and no API key.
 * Google's free plan gives its image models no usable quota
 * (the Pro image model sits at limit 0), so pictures are made
 * here instead. Kept in its own file on purpose: the text chat
 * path stays exactly as it is.
 */
object GeminiImageClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // The owner's own free Pollinations key, embedded directly at
    // his instruction (no Settings field). It only unlocks bigger
    // pictures and skips the anonymous wait — if it ever stops
    // working, the anonymous flow below still delivers an image.
    private const val POLLINATIONS_KEY =
        "sk_tZYlm5YJpxV4fKNsyosvrcLeBQolitFj"

    /**
     * The apiKey parameter stays only so the existing chat code
     * does not change — this service needs no key at all.
     */
    fun generateImage(apiKey: String, prompt: String): ImageGenResult {
        val clean = prompt.trim()
        if (clean.isBlank()) {
            return ImageGenResult.Fail("Image ke liye description khali hai.")
        }

        // Keyed service first: bigger, clearer pictures and no
        // per-IP wait. Any failure falls through to anonymous.
        val keyed = generateViaKeyed(clean)
        if (keyed is ImageGenResult.Ok) return keyed

        // Best quality first. The free service allows roughly one
        // image every 45 seconds per IP, so a 402 (busy) is retried
        // after a short wait instead of failing the whole request.
        var fluxFail: ImageGenResult.Fail? = null
        val waits = longArrayOf(0L, 20000L, 35000L)
        for (waitMs in waits) {
            if (waitMs > 0) {
                try {
                    Thread.sleep(waitMs)
                } catch (e: InterruptedException) {
                    break
                }
            }
            val result = generateViaPollinations(clean, "flux")
            if (result is ImageGenResult.Ok) return result
            fluxFail = result as ImageGenResult.Fail
            if (!fluxFail.rateLimited) break
        }

        // One shot on the faster pool, whatever went wrong above.
        val turbo = generateViaPollinations(clean, "turbo")
        if (turbo is ImageGenResult.Ok) return turbo
        val turboFail = turbo as ImageGenResult.Fail

        if (fluxFail?.rateLimited == true || turboFail.rateLimited) {
            return ImageGenResult.Fail(
                "Image service abhi busy hai (free limit). " +
                    "Ek minute baad phir try karo."
            )
        }
        return fluxFail ?: turboFail
    }

    private fun generateViaKeyed(prompt: String): ImageGenResult {
        val encoded = Uri.encode(prompt)
        val url = "https://gen.pollinations.ai/image/" + encoded +
            "?model=flux&width=1280&height=1280"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + POLLINATIONS_KEY)
            .get()
            .build()
        return try {
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    ImageGenResult.Fail("Keyed image service error ${resp.code}")
                } else {
                    val mime = resp.body?.contentType()?.toString()
                        ?.substringBefore(";") ?: "image/jpeg"
                    val bytes = resp.body?.bytes()
                    if (bytes != null && bytes.size > 5000) {
                        ImageGenResult.Ok(bytes, mime)
                    } else {
                        ImageGenResult.Fail(
                            "Keyed image service ne khali jawab bheja."
                        )
                    }
                }
            }
        } catch (e: Exception) {
            ImageGenResult.Fail("Network problem: ${e.message ?: "unknown"}")
        }
    }

    private fun generateViaPollinations(
        prompt: String,
        model: String
    ): ImageGenResult {
        val encoded = Uri.encode(prompt)
        val seed = (0..999999).random()
        val url = "https://image.pollinations.ai/prompt/" + encoded +
            "?width=1280&height=1280&nologo=true" +
            "&model=" + model + "&seed=" + seed
        val request = Request.Builder().url(url).get().build()
        return try {
            http.newCall(request).execute().use { resp ->
                when {
                    resp.code == 402 -> ImageGenResult.Fail(
                        "busy", rateLimited = true
                    )
                    !resp.isSuccessful -> ImageGenResult.Fail(
                        "Image service error ${resp.code}"
                    )
                    else -> {
                        val mime = resp.body?.contentType()?.toString()
                            ?.substringBefore(";") ?: "image/jpeg"
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.size > 5000) {
                            ImageGenResult.Ok(bytes, mime)
                        } else {
                            ImageGenResult.Fail(
                                "Image service ne khali jawab bheja."
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            ImageGenResult.Fail("Network problem: ${e.message ?: "unknown"}")
        }
    }
}
