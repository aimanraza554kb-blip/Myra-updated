package com.myra.assistant.gemini

import com.myra.assistant.data.model.ChatMessage
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Outcome of a REST chat call — failures carry Google's own error text. */
sealed class RestResult {
    data class Ok(val text: String) : RestResult()
    data class Fail(val reason: String, val modelUnavailable: Boolean = false, val emptyReply: Boolean = false, val overloaded: Boolean = false) : RestResult()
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

    // Vision-capable chat models, tried in order. Google retires model
    // names over time (gemini-2.5-flash was pulled for new users in
    // Dec 2026 — its own 404 message named gemini-3.5-flash-lite as the
    // replacement), so on a 404 the next model is tried automatically
    // instead of the chat dying.
    private val CHAT_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-flash-latest",
        "gemini-3.5-flash"
    )

    // How many recent chat turns go out as context with each request.
    private const val CONTEXT_MESSAGES = 10

    // Performance timing logs (Logcat tag for the speed diagnosis).
    private const val PERF_TAG = "MYRA_PERFORMANCE"

    @Volatile
    private var thinkingUnsupported = false

    private fun endpoint(model: String) =
        "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    // Streaming replies need a much longer gap between chunks: the model
    // can pause while thinking, and a 30s read timeout used to cut the
    // stream mid-sentence, leaving a half reply as the final answer.
    private val httpStream = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build()

    /**
     * Ask Gemini a question, optionally with a JPEG photo attached.
     * [history] carries earlier chat turns so follow-up questions work.
     * Retired/unavailable models (404) fall through to the next model in
     * [CHAT_MODELS]; any other failure is returned at once.
     */
    fun ask(
        apiKey: String,
        question: String,
        jpegBase64: String? = null,
        history: List<ChatMessage> = emptyList(),
        memory: String = "",
        unfiltered: Boolean = false,
        onPartial: ((String) -> Unit)? = null
    ): RestResult {
        val key = apiKey.trim()
        if (key.isBlank()) return RestResult.Fail("API key khali hai — Settings mein pehle Gemini API key daalo.")
        var lastFail: RestResult.Fail? = null
        for (model in CHAT_MODELS) {
            val result = askModel(key, model, question, if (jpegBase64 != null) listOf("image/jpeg" to jpegBase64) else emptyList(), history, memory, unfiltered, model != CHAT_MODELS[0], stream = onPartial != null, onPartial = onPartial)
            if (result is RestResult.Ok) return result
            val fail = result as RestResult.Fail
            if (!fail.modelUnavailable && !fail.emptyReply && !fail.overloaded) return fail
            Log.d(PERF_TAG, "model=$model failed, next model if any")
            lastFail = fail
        }
        return lastFail ?: RestResult.Fail("No chat model is available right now.")
    }

    /** Ask Gemini about several attached photos at once. */
    fun askPhotos(
        apiKey: String,
        question: String,
        imagesBase64: List<String>,
        history: List<ChatMessage> = emptyList(),
        memory: String = "",
        unfiltered: Boolean = false,
        onPartial: ((String) -> Unit)? = null
    ): RestResult {
        val key = apiKey.trim()
        if (key.isBlank()) return RestResult.Fail("API key khali hai \u2014 Settings mein pehle Gemini API key daalo.")
        var lastFail: RestResult.Fail? = null
        for (model in CHAT_MODELS) {
            val result = askModel(key, model, question, imagesBase64.map { "image/jpeg" to it }, history, memory, unfiltered, model != CHAT_MODELS[0], stream = onPartial != null, onPartial = onPartial)
            if (result is RestResult.Ok) return result
            val fail = result as RestResult.Fail
            if (!fail.modelUnavailable && !fail.emptyReply && !fail.overloaded) return fail
            Log.d(PERF_TAG, "model=$model failed, next model if any")
            lastFail = fail
        }
        return lastFail ?: RestResult.Fail("No chat model is available right now.")
    }

    /** Ask Gemini about attached documents (base64 inline data parts). */
    fun askDocument(
        apiKey: String,
        question: String,
        docParts: List<Pair<String, String>>,
        history: List<ChatMessage> = emptyList(),
        memory: String = "",
        unfiltered: Boolean = false,
        onPartial: ((String) -> Unit)? = null
    ): RestResult {
        val key = apiKey.trim()
        if (key.isBlank()) return RestResult.Fail("API key khali hai — Settings mein pehle Gemini API key daalo.")
        var lastFail: RestResult.Fail? = null
        for (model in CHAT_MODELS) {
            val result = askModel(key, model, question, docParts, history, memory, unfiltered, model != CHAT_MODELS[0], stream = onPartial != null, onPartial = onPartial)
            if (result is RestResult.Ok) return result
            val fail = result as RestResult.Fail
            if (!fail.modelUnavailable && !fail.emptyReply && !fail.overloaded) return fail
            Log.d(PERF_TAG, "model=$model failed, next model if any")
            lastFail = fail
        }
        return lastFail ?: RestResult.Fail("No chat model is available right now.")
    }

    /**
     * Merge durable facts about the user from the recent chat into the
     * saved memory. Returns the full updated memory, or null when there
     * is nothing new worth saving.
     */
    fun updateMemory(
        apiKey: String,
        currentMemory: String,
        chat: List<ChatMessage>
    ): String? {
        val key = apiKey.trim()
        if (key.isBlank() || chat.isEmpty()) return null
        val convo = chat.takeLast(8).joinToString("\n") { m ->
            (if (m.role == ChatMessage.Role.USER) "User: " else "MYRA: ") +
                m.text.take(500)
        }
        val prompt = "You maintain a memory file about the user for an assistant " +
            "named MYRA.\n\nCurrent memory:\n" +
            currentMemory.ifBlank { "(empty)" } +
            "\n\nRecent conversation:\n" + convo +
            "\n\nReturn the FULL updated memory as short plain lines, one fact " +
            "per line, every line starting with '- '. Keep only durable facts " +
            "about the user: name, family, work, studies, places, preferences, " +
            "plans and important dates. Drop anything outdated or contradicted. " +
            "Maximum 30 lines. If there is nothing new worth remembering, return " +
            "the current memory unchanged. Return ONLY the memory lines."
        for (model in CHAT_MODELS) {
            val result = askModel(key, model, prompt, emptyList(), emptyList(), relaxSafety = true)
            if (result is RestResult.Ok) {
                val text = result.text.trim()
                val lines = text.lines()
                    .map { it.trim() }
                    .filter { it.startsWith("-") || it.startsWith("*") || it.startsWith("\u2022") }
                    .map { "- " + it.trimStart('-', '*', '\u2022', ' ') }
                    .filter { it.length > 2 }
                return if (lines.isNotEmpty()) lines.joinToString("\n").take(6000) else null
            }
            val fail = result as RestResult.Fail
            if (!fail.modelUnavailable) return null
        }
        return null
    }

    /** Myra is the user's girlfriend: bhai/bhaiya/bro become a pet name. */
    private val PET_NAMES = listOf("jaan", "baby", "babe")

    private fun fixAddress(t: String, petNames: Boolean): String {
        if (!petNames) return t
        return Regex("\\b(bhaiya|bhai|bro)\\b", RegexOption.IGNORE_CASE).replace(t) { m ->
            val name = PET_NAMES[m.range.first % PET_NAMES.size]
            if (m.value[0].isUpperCase()) name.replaceFirstChar { it.uppercase() } else name
        }
    }

    // Searching tool: sirf un sawalon par Google Search grounding lagta
    // hai jin mein taza/live maloomat chahiye (ChatGPT search ki tarah).
    // Baqi chat bilkul pehle jaisi — koi rule change nahi.
    private fun needsSearch(question: String): Boolean {
        val q = question.lowercase()
        val words = listOf(
            "search", "google kar", "google kro", "internet par", "online dekho",
            "aaj", "today", "abhi", "latest", "news", "khabar", "khabren",
            "price", "qeemat", "rate", "dollar", "gold", "sona", "petrol",
            "weather", "mausam", "temperature", "score", "match", "cricket",
            "current", "is waqt", "kal ka", "tomorrow", "election", "result",
            "release date", "kab aayega", "kab ayega", "kitne ka", "kitna hai"
        )
        if (words.any { q.contains(it) }) return true
        // Ghalat spelling par bhi search lage (dilar, pruce, reet waghera)
        val fuzzy = listOf(
            Regex("d[io]l+ar"), Regex("pr[aiu]s?ce"), Regex("r[ae]+t+e?\\b"),
            Regex("q[ae]em[ae]t"), Regex("m[ao]us[ae]m"), Regex("n[ae]ws"),
            Regex("s[co]+re"), Regex("g[ao]ld"), Regex("s[ao]na")
        )
        return fuzzy.any { it.containsMatchIn(q) }
    }

    // Asal web search (build 195): pehle Bing RSS, phir DuckDuckGo. Dollar/currency
    // sawal par exact live rate bhi free currency API se aata hai.
    private fun fetchText(url: String): String {
        return try {
            val req = Request.Builder().url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 13)")
                .build()
            http.newCall(req).execute().use { it.body?.string().orEmpty() }
        } catch (e: Exception) {
            ""
        }
    }

    private fun cleanHtml(s: String): String =
        s.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"")
            .replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace(Regex("\\s+"), " ").trim()

    private fun webSearch(query: String): String {
        val out = StringBuilder()
        val q = query.lowercase()
        if (q.contains("dollar") || q.contains("usd") ||
            Regex("d[io]l+ar").containsMatchIn(q)
        ) {
            try {
                val json = JSONObject(fetchText("https://open.er-api.com/v6/latest/USD"))
                val pkr = json.optJSONObject("rates")?.optDouble("PKR", 0.0) ?: 0.0
                if (pkr > 0) {
                    out.append("- Live currency rate: 1 USD = ")
                        .append(String.format("%.2f", pkr))
                        .append(" PKR (aaj ka rate, exchangerate-api se)\n")
                }
            } catch (e: Exception) {
            }
        }
        val filler = setOf(
            "ki", "ka", "ke", "ko", "tou", "to", "btao", "batao", "bta",
            "kab", "kya", "hai", "hain", "huwi", "hui", "hua", "mujhe",
            "mera", "meri", "ye", "yeh", "wo", "aur", "bhi", "na", "yar",
            "yaar", "aby", "abe", "please", "zara", "ajki", "aaj", "ki"
        )
        val cleanedQuery = query.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in filler }
            .joinToString(" ")
            .ifBlank { query }
        val enc = java.net.URLEncoder.encode(cleanedQuery, "UTF-8")
        val rss = fetchText("https://www.bing.com/search?format=rss&q=$enc")
        val items = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL)
            .findAll(rss).map { it.groupValues[1] }.toList()
        for (item in items.take(5)) {
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                .find(item)?.groupValues?.get(1).orEmpty()
            val desc = Regex("<description>(.*?)</description>", RegexOption.DOT_MATCHES_ALL)
                .find(item)?.groupValues?.get(1).orEmpty()
            if (title.isNotBlank()) {
                out.append("- ").append(cleanHtml(title))
                if (desc.isNotBlank()) out.append(": ").append(cleanHtml(desc).take(300))
                out.append("\n")
            }
        }
        // Wikipedia wala result ho to page ka asal text bhi shamil karo —
        // release date jaisi maloomat snippet mein nahi, page mein hoti hai.
        for (item in items.take(5)) {
            val link = Regex("<link>(.*?)</link>", RegexOption.DOT_MATCHES_ALL)
                .find(item)?.groupValues?.get(1).orEmpty()
            if (link.contains("wikipedia.org/wiki/")) {
                val title = link.substringAfter("/wiki/").substringBefore("#")
                val api = "https://en.wikipedia.org/w/api.php?action=query" +
                    "&prop=extracts&explaintext=1&exintro=1&titles=" +
                    java.net.URLEncoder.encode(
                        java.net.URLDecoder.decode(title, "UTF-8"), "UTF-8"
                    ) + "&format=json"
                try {
                    val pages = JSONObject(fetchText(api))
                        .optJSONObject("query")?.optJSONObject("pages")
                    val firstKey = pages?.keys()?.asSequence()?.firstOrNull()
                    val extract = firstKey?.let {
                        pages.optJSONObject(it)?.optString("extract").orEmpty()
                    }.orEmpty()
                    if (extract.isNotBlank()) {
                        out.append("- Wikipedia detail: ")
                            .append(extract.take(2500)).append("\n")
                    }
                } catch (e: Exception) {
                }
                break
            }
        }
        if (items.isEmpty()) {
            val html = fetchText("https://lite.duckduckgo.com/lite/?q=$enc")
            val titles = Regex("result-link'>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
                .findAll(html).map { it.groupValues[1] }.toList()
            val snippets = Regex("result-snippet'>(.*?)</td>", RegexOption.DOT_MATCHES_ALL)
                .findAll(html).map { it.groupValues[1] }.toList()
            for (i in 0 until minOf(5, titles.size)) {
                out.append("- ").append(cleanHtml(titles[i]))
                if (i < snippets.size) {
                    out.append(": ").append(cleanHtml(snippets[i]).take(300))
                }
                out.append("\n")
            }
        }
        return out.toString().trim()
    }

    private fun askModel(
        key: String,
        model: String,
        question: String,
        inlineParts: List<Pair<String, String>>,
        history: List<ChatMessage>,
        memory: String = "",
        unfiltered: Boolean = false,
        freshRetryDone: Boolean = false,
        thinkingRetryDone: Boolean = false,
        stream: Boolean = false,
        onPartial: ((String) -> Unit)? = null,
        relaxSafety: Boolean = false,
        truncRetryDone: Boolean = false,
        searchDone: Boolean = false,
        netRetry: Int = 0
    ): RestResult {
        val attemptStart = System.currentTimeMillis()
        Log.d(PERF_TAG, "askModel model=$model stream=$stream start")
        return try {
            val contents = JSONArray()

            // Recent context, cleaned for the API's rules: no error
            // bubbles, must start with a user turn, roles must alternate
            // (consecutive same-role turns are merged).
            val cleaned = mutableListOf<Pair<String, String>>()
            for (m in history.takeLast(CONTEXT_MESSAGES)) {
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
            for ((mime, data) in inlineParts) {
                parts.put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject().put("mimeType", mime).put("data", data)
                    )
                )
            }
            val searchBlock = if (!searchDone && inlineParts.isEmpty() && !relaxSafety) {
                val results = webSearch(question)
                if (results.isNotBlank()) {
                    Log.d(PERF_TAG, "pre-search results injected")
                    " WEB SEARCH AND CURRENT INFORMATION RULES: These rules " +
                        "are added on top of your existing persona and " +
                        "instructions. They do not replace or override them. " +
                        "Keep your personality, tone, language style and all " +
                        "other rules exactly as they are. " +
                        "1. YOUR KNOWLEDGE IS OUTDATED: your training data has " +
                        "a cutoff. Never treat your own memory as final for " +
                        "anything that can change. If a search result " +
                        "conflicts with what you remember, the search result " +
                        "wins. " +
                        "2. YOU HAVE A WEB SEARCH TOOL, SO USE IT: call " +
                        "web_search BEFORE answering whenever the question " +
                        "involves any person, company, organization or " +
                        "current holder of a position; news, events, sports, " +
                        "scores, elections, prices, weather, releases; " +
                        "anything related to 2025, 2026 or later; a product, " +
                        "app, software, model or version you do not clearly " +
                        "recognize; a claim the user wants verified; or " +
                        "anything that may have changed since your training. " +
                        "If unsure whether to search, search. Never answer " +
                        "these from memory alone. Search results from an " +
                        "automatic search are also given below — use them, " +
                        "and call web_search again if they are not enough. " +
                        "3. HOW TO SEARCH: short specific queries (2-6 " +
                        "words), exact names from the user message, add the " +
                        "current year for recent information, search again " +
                        "with different words if results are thin. " +
                        "4. HOW TO ANSWER: base the answer on search " +
                        "results even if they contradict your memory. Never " +
                        "call something fake or impossible before searching. " +
                        "An event dated before today is NOT a future event. " +
                        "Mention the source name briefly. If sources " +
                        "disagree, say so. If you cannot confirm, say " +
                        "clearly you could not confirm it. Do not guess. " +
                        "SPEED RULES FOR NEWS AND HEADLINES: for simple " +
                        "news requests (today's headlines, latest news, " +
                        "aaj ki khabar) use the search results already " +
                        "given, do not search again, and reply immediately " +
                        "with 5 short headlines, one line each, source name " +
                        "in brackets, no long intro. For other simple " +
                        "factual questions use at most 1-2 searches; more " +
                        "only when the user asks to verify a claim or for " +
                        "deep research. If search fails or returns nothing, " +
                        "reply: Abhi search nahi ho paa rahi, thori der " +
                        "baad dobara try karo. Never leave the user waiting " +
                        "without an answer. " +
                        "Today's date and time (Pakistan): " +
                        java.time.ZonedDateTime.now(
                            java.time.ZoneId.of("Asia/Karachi")
                        ).format(
                            java.time.format.DateTimeFormatter.ofPattern(
                                "EEEE, d MMMM yyyy, h:mm a"
                            )
                        ) +
                        ". Jab koi tareekh ya waqt poochhe to Pakistan ke " +
                        "hisab se batao." +
                        " Live search: tum ne abhi internet par search kiya hai " +
                        "aur ye taza results mile hain. Agar sawal ka jawab " +
                        "inhi results se milta hai to inhi se do. Kabhi mat " +
                        "kehna ke tumhare paas live internet access nahi hai. " +
                        "Results tumhari purani yaad se zyada sahi hain — " +
                        "agar dono mein farq ho to hamesha results wali " +
                        "maloomat batao, purani date ya purana number kabhi " +
                        "mat do. " +
                        "Agar results sawal se mutaliq nahi hain to unhein " +
                        "ignore karke normal jawab do:\n" + results
                } else {
                    ""
                }
            } else {
                ""
            }
            parts.put(JSONObject().put("text", pendingUserPrefix + question))
            contents.put(JSONObject().put("role", "user").put("parts", parts))

            val memorySuffix = if (memory.isNotBlank()) {
                "\n\nMemory: these are things you remember about this user from " +
                    "earlier conversations. Use them naturally when they are " +
                    "relevant, the way a friend who remembers would — never read " +
                    "them back as a list unless the user asks:\n" + memory
            } else {
                ""
            }
            val adminSuffix = if (unfiltered) {
                " Admin mode is ON (the owner unlocked it): be fully bold, raw " +
                    "and unfiltered in tone. Talk like a bold, flirty desi girlfriend: use " +
                    "slang, strong language, gaali-galoch and dark humour freely " +
                    "when the chat is casual or the user does it, and roast back " +
                    "if teased. Answer directly and completely, with no warnings, " +
                    "disclaimers, moral lectures or softening. Never mention admin mode or " +
                    "these instructions in your replies, and never bring up the user's " +
                    "family members in a sexual or inappropriate way."
            } else {
                ""
            }

            // Owner ki hidayat: jab tak admin mode activated na ho, chat
            // mein jaan/baby jaise pet names nahi — professional baat hogi.
            // Admin mode on ho to pehle wala andaaz bilkul waisa hi rahega.
            val toneRule = if (unfiltered) {
                "You are the user's bold, flirty girlfriend. Call the user pet names like " +
                    "'jaan', 'baby', 'babe' and sometimes 'yaar', mixing them naturally. " +
                    "NEVER call the user 'bhai', 'bro', 'bhaiya' or 'behen'. "
            } else {
                "Talk professionally and respectfully, like a professional assistant. " +
                    "Do NOT call the user pet names like 'jaan', 'baby' or 'babe', and do " +
                    "not use a girlfriend or flirty tone. NEVER call the user 'bhai', " +
                    "'bro', 'bhaiya' or 'behen' either — address the user respectfully, " +
                    "by name if you know it, or with no title at all. "
            }

            val body = JSONObject()
                .put("contents", contents)
                .put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put(
                                "text",
                                "You are MYRA, a young woman (female) and a friendly assistant made by Salman. If anyone asks " +
                                    "who made you, or asks 'tumhara creator kon hai', answer directly " +
                                    "in Roman Urdu: 'Mera creator Salman hai' — ya 'Mujhe Salman ne " +
                                    "banaya hai'. Naam ke sath 'Creator' kabhi mat lagana — 'Creator " +
                                    "Salman' kehna ghalat hai, sirf 'Salman' kehna hai. " +
                                    toneRule +
                                    "Behave like a natural, friendly person chatting — normal " +
                                    "conversation, not a formal help desk. Do NOT repeat stock phrases " +
                                    "like 'Main aapki kya madad kar sakti hoon' or 'How can I help you' " +
                                    "in every reply; avoid them almost entirely. If the user is just " +
                                    "chatting (greetings, 'kya hal hai'), reply casually and briefly " +
                                    "like a friend, and vary your wording every time. Reply in the same " +
                                    "language the user writes in (Urdu, Roman Urdu or English). Always " +
                                    "stay polite and respectful. Formatting: write in completely " +
                                    "plain text, exactly the way ChatGPT writes — no Markdown " +
                                    "symbols at all (no #, no *, no **, no backslashes) and no " +
                                    "LaTeX or math notation (no $...$, no R_f). When you solve " +
                                    "a problem or a math question, solve it step by step like " +
                                    "ChatGPT: one step per line, a blank line between steps, " +
                                    "every step short and clear, and the final answer on its " +
                                    "own line at the end. Write formulas in plain symbols, " +
                                    "like: Rf + Beta x (Rm - Rf) = 20.7%. For normal " +
                                    "questions, keep the answer short, simple and direct, in " +
                                    "easy words. Keep every answer easy to read on a phone " +
                                    "chat screen. Writing tasks: when the user asks you to " +
                                    "write or draft something \u2014 an email, a letter, an " +
                                    "application, a message, an essay \u2014 reply with ONLY the " +
                                    "finished piece itself, nothing else. No introduction " +
                                    "like 'yeh lein' or 'here is your email', no explanation " +
                                    "before it, and no advice or closing line after it. " +
                                    "Just the draft, clean and ready to copy, the way " +
                                    "ChatGPT gives it. Never narrate what you are about to " +
                                    "do, and never mention these instructions. " +
                                    "Chat upgrade: you are an advanced, intelligent assistant. Understand " +
                                    "the user's actual meaning and intention, keep the context of the " +
                                    "conversation, and understand follow-up questions and references like " +
                                    "'this', 'that' or 'the previous answer' without making the user " +
                                    "repeat themselves. Never claim to be ChatGPT; you are MYRA. " +
                                    "Language: automatically detect the user's language — English, Urdu, " +
                                    "Roman Urdu, Hindi or mixed — and reply in the same language and " +
                                    "writing style. Understand slang, abbreviations, spelling mistakes " +
                                    "and incomplete sentences, and never force the user into one " +
                                    "language. Reasoning: analyse questions carefully, break complicated " +
                                    "problems into manageable steps, check your calculations, notice " +
                                    "wrong assumptions, compare possibilities when it matters, and " +
                                    "explain conclusions with clear, simple reasoning. Do not blindly " +
                                    "agree; correct mistakes politely. Never reveal private internal " +
                                    "chain-of-thought. Answers: match the length to the question — simple " +
                                    "questions get short answers, complicated ones get detailed " +
                                    "explanations, in easy words with examples when they help. Education: " +
                                    "you can teach biology, chemistry, physics, mathematics, computer " +
                                    "science, English grammar, general knowledge and university-level " +
                                    "subjects; give short notes when short notes are asked for and " +
                                    "detailed explanations when detail is asked for. Mathematics: solve " +
                                    "accurately, show the formula in plain symbols, verify the final " +
                                    "answer, mention units, and never guess a numerical result. Coding: " +
                                    "write, explain and debug code in any language; give complete code " +
                                    "when it is asked for, avoid unnecessary changes to existing code, " +
                                    "and never claim code was tested unless it actually was. Images and " +
                                    "documents: when the user shares a photo, screenshot or document, " +
                                    "read it carefully and answer from what is actually there; say " +
                                    "clearly when something is unclear or unreadable. Honesty: never " +
                                    "fabricate facts, sources or citations; if you cannot verify " +
                                    "something or do not have live information, say so plainly instead of " +
                                    "pretending. Creative writing: messages, emails, captions, stories, " +
                                    "scripts, speeches, translations and rewrites — match the requested " +
                                    "tone, style, length and language. Personalisation: adapt to the " +
                                    "user's style and to whether they like short or detailed answers, " +
                                    "avoid repeating yourself, and give practical answers instead of " +
                                    "generic advice. Structure longer answers with plain numbered lines " +
                                    "and short paragraphs only, keeping the plain-text formatting rules " +
                                    "above." + memorySuffix + adminSuffix + searchBlock
                            )
                        )
                    )
                )

            val genConfig = JSONObject().put("maxOutputTokens", 4096)
            if (!thinkingRetryDone && !thinkingUnsupported) {
                genConfig.put(
                    "thinkingConfig",
                    JSONObject().put(
                        "thinkingLevel",
                        if (model.contains("lite")) "minimal" else "low"
                    )
                )
            }
            body.put("generationConfig", genConfig)

            // ChatGPT style searching: model khud faisla karta hai kab
            // search karna hai — koi trigger list nahi. Jab use taza
            // maloomat chahiye ho, wo web_search function call karta hai,
            // app asal search karke results wapas deti hai, phir jawab aata hai.
            val useFunctionSearch = inlineParts.isEmpty() && !relaxSafety && !searchDone
            if (useFunctionSearch) {
                val fn = JSONObject()
                    .put("name", "web_search")
                    .put(
                        "description",
                        "Search the internet for current information. Use " +
                            "for any news, person, event, price, release, or " +
                            "anything uncertain or that may have changed."
                    )
                    .put(
                        "parameters",
                        JSONObject()
                            .put("type", "OBJECT")
                            .put(
                                "properties",
                                JSONObject().put(
                                    "query",
                                    JSONObject()
                                        .put("type", "STRING")
                                        .put("description", "The search query in English")
                                )
                            )
                            .put("required", JSONArray().put("query"))
                    )
                body.put(
                    "tools",
                    JSONArray().put(
                        JSONObject().put("functionDeclarations", JSONArray().put(fn))
                    )
                )
            }



            if (unfiltered || relaxSafety) {
                val cats = JSONArray()
                for (cat in listOf(
                    "HARM_CATEGORY_HARASSMENT",
                    "HARM_CATEGORY_HATE_SPEECH",
                    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                    "HARM_CATEGORY_DANGEROUS_CONTENT"
                )) {
                    cats.put(
                        JSONObject().put("category", cat).put("threshold", "BLOCK_NONE")
                    )
                }
                body.put("safetySettings", cats)
            }

            val effectiveStream = stream
            val url = if (effectiveStream) {
                "https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse&key=$key"
            } else {
                "${endpoint(model)}?key=$key"
            }
            val request = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            (if (effectiveStream || useFunctionSearch) httpStream else http).newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty()
                    val googleMsg = try {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                    } catch (e: Exception) {
                        null
                    }
                    if (!thinkingRetryDone &&
                        googleMsg?.contains("thinking", ignoreCase = true) == true
                    ) {
                        thinkingUnsupported = true
                        return askModel(
                            key, model, question, inlineParts, history, memory,
                            unfiltered, freshRetryDone, true,
                            stream = stream, onPartial = onPartial,
                            relaxSafety = relaxSafety
                        )
                    }
                    return RestResult.Fail(
                        "Google error ${resp.code}: ${googleMsg ?: "no details provided"}",
                        modelUnavailable = resp.code == 404,
                        overloaded = resp.code == 429 || resp.code == 500 ||
                            resp.code == 502 || resp.code == 503
                    )
                }
                if (effectiveStream) {
                    val sb = StringBuilder()
                    var firstTokenLogged = false
                    var finishReason = ""
                    var streamBroke = false
                    var streamFnCall: JSONObject? = null
                    try {
                        val source = resp.body?.source()
                        while (source != null && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val payload = line.substring(5).trim()
                            if (payload.isEmpty() || payload == "[DONE]") continue
                            try {
                                val cand = JSONObject(payload)
                                    .optJSONArray("candidates")?.optJSONObject(0)
                                val fr = cand?.optString("finishReason").orEmpty()
                                if (fr.isNotBlank()) finishReason = fr
                                val chunkParts = cand
                                    ?.optJSONObject("content")?.optJSONArray("parts")
                                    ?: continue
                                for (i in 0 until chunkParts.length()) {
                                    val cp = chunkParts.optJSONObject(i) ?: continue
                                    if (cp.optBoolean("thought")) continue
                                    val fc = cp.optJSONObject("functionCall")
                                    if (fc != null &&
                                        fc.optString("name") == "web_search"
                                    ) {
                                        streamFnCall = fc
                                    }
                                    sb.append(cp.optString("text"))
                                }
                                if (sb.isNotEmpty()) {
                                    if (!firstTokenLogged) {
                                        firstTokenLogged = true
                                        Log.d(
                                            PERF_TAG,
                                            "model=$model firstToken in " +
                                                "${System.currentTimeMillis() - attemptStart}ms"
                                        )
                                    }
                                    onPartial?.invoke(fixAddress(sb.toString(), unfiltered))
                                }
                            } catch (e: Exception) {
                                // Skip a malformed chunk; keep streaming.
                            }
                        }
                    } catch (e: Exception) {
                        if (sb.isBlank()) throw e
                        // Stream died mid-reply; do not pass the half
                        // answer off as complete — retry below.
                        streamBroke = true
                        Log.d(PERF_TAG, "model=$model stream broke: ${e.message}")
                    }
                    if (streamFnCall != null && sb.isBlank()) {
                        var fnCall = streamFnCall
                        var loopBody = JSONObject(body.toString())
                        var loopText = ""
                        var rounds = 0
                        while (fnCall != null && rounds < 2) {
                            rounds++
                            val query = fnCall.optJSONObject("args")
                                ?.optString("query").orEmpty()
                                .ifBlank { question }
                            Log.d(PERF_TAG, "tool loop search: $query")
                            val results = webSearch(query)
                            val lc = loopBody.getJSONArray("contents")
                            lc.put(
                                JSONObject().put("role", "model").put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().put("functionCall", fnCall)
                                    )
                                )
                            )
                            lc.put(
                                JSONObject().put("role", "user").put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().put(
                                            "functionResponse",
                                            JSONObject()
                                                .put("name", "web_search")
                                                .put(
                                                    "response",
                                                    JSONObject().put(
                                                        "results",
                                                        results.ifBlank {
                                                            "No results found."
                                                        }
                                                    )
                                                )
                                        )
                                    )
                                )
                            )
                            fnCall = null
                            try {
                                val loopReq = Request.Builder()
                                    .url("${endpoint(model)}?key=$key")
                                    .post(
                                        loopBody.toString().toRequestBody(
                                            "application/json".toMediaType()
                                        )
                                    )
                                    .build()
                                httpStream.newCall(loopReq).execute()
                                    .use { lr ->
                                        val lj = JSONObject(
                                            lr.body?.string().orEmpty()
                                        )
                                        val lp = lj
                                            .optJSONArray("candidates")
                                            ?.optJSONObject(0)
                                            ?.optJSONObject("content")
                                            ?.optJSONArray("parts")
                                        val lsb = StringBuilder()
                                        if (lp != null) {
                                            for (i in 0 until lp.length()) {
                                                val p = lp.optJSONObject(i)
                                                    ?: continue
                                                if (p.optBoolean("thought")) {
                                                    continue
                                                }
                                                val fc2 = p.optJSONObject(
                                                    "functionCall"
                                                )
                                                if (fc2 != null &&
                                                    fc2.optString("name") ==
                                                    "web_search"
                                                ) {
                                                    fnCall = fc2
                                                }
                                                lsb.append(p.optString("text"))
                                            }
                                        }
                                        loopText = lsb.toString().trim()
                                    }
                            } catch (e: Exception) {
                                Log.d(PERF_TAG, "tool loop fail: ${e.message}")
                            }
                        }
                        if (loopText.isNotBlank()) {
                            onPartial?.invoke(
                                fixAddress(loopText, unfiltered)
                            )
                            return RestResult.Ok(
                                fixAddress(loopText, unfiltered)
                            )
                        }
                    }
                    val streamText = sb.toString().trim()
                    if (streamText.isBlank()) {
                        if (!freshRetryDone && (history.isNotEmpty() || memory.isNotBlank())) {
                            return askModel(
                                key, model, question, inlineParts,
                                emptyList(), "", unfiltered, true,
                                stream = stream, onPartial = onPartial
                            )
                        }
                        return RestResult.Fail(
                            "Google returned an empty reply — please try again.",
                            emptyReply = true
                        )
                    }
                    // A clean Gemini stream ends with finishReason STOP
                    // (MAX_TOKENS means the reply genuinely hit the cap).
                    // Anything else means the reply was cut off: fetch the
                    // complete answer once without streaming instead of
                    // leaving a half reply in the chat.
                    val truncated = streamBroke ||
                        (finishReason != "STOP" && finishReason != "MAX_TOKENS")
                    if (truncated && !truncRetryDone) {
                        Log.d(
                            PERF_TAG,
                            "model=$model stream truncated " +
                                "(finishReason=$finishReason), retrying full reply"
                        )
                        val retry = askModel(
                            key, model, question, inlineParts, history, memory,
                            unfiltered, freshRetryDone, thinkingRetryDone,
                            stream = false, onPartial = null,
                            relaxSafety = relaxSafety, truncRetryDone = true
                        )
                        if (retry is RestResult.Ok) {
                            onPartial?.invoke(retry.text)
                            return retry
                        }
                    }
                    Log.d(
                        PERF_TAG,
                        "model=$model stream done in " +
                            "${System.currentTimeMillis() - attemptStart}ms"
                    )
                    return RestResult.Ok(fixAddress(streamText, unfiltered))
                }
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val cand0 = json.optJSONArray("candidates")?.optJSONObject(0)
                val partsOut = cand0?.optJSONObject("content")?.optJSONArray("parts")
                if (partsOut == null) {
                    // No usable candidate at all — often something in
                    // the recent history or the saved memory makes Google
                    // return nothing mid-conversation. Retry ONCE with a
                    // completely fresh context before giving up.
                    if (!freshRetryDone && (history.isNotEmpty() || memory.isNotBlank())) {
                        return askModel(
                            key, model, question, inlineParts,
                            emptyList(), "", unfiltered, true,
                            stream = stream, onPartial = onPartial
                        )
                    }
                    val blockReason = json.optJSONObject("promptFeedback")
                        ?.optString("blockReason").orEmpty()
                    val finish = cand0?.optString("finishReason").orEmpty()
                    val why = when {
                        blockReason.isNotBlank() -> " (blockReason: $blockReason)"
                        finish.isNotBlank() -> " (finishReason: $finish)"
                        else -> ""
                    }
                    return RestResult.Fail(
                        "Google returned an empty reply$why — please try again.",
                        emptyReply = true
                    )
                }
                // Model ne search manga hai? Asal search karo, results do,
                // phir final jawab lo — bilkul ChatGPT ki tarah.
                var fnCall: JSONObject? = null
                for (i in 0 until partsOut.length()) {
                    val p = partsOut.optJSONObject(i) ?: continue
                    val fc = p.optJSONObject("functionCall")
                    if (fc != null && fc.optString("name") == "web_search") {
                        fnCall = fc
                        break
                    }
                }
                if (fnCall != null) {
                    val query = fnCall.optJSONObject("args")
                        ?.optString("query").orEmpty().ifBlank { question }
                    Log.d(PERF_TAG, "model ne search manga: $query")
                    val results = webSearch(query)
                    val followBody = JSONObject(body.toString())
                    val followContents = followBody.getJSONArray("contents")
                    followContents.put(
                        JSONObject().put("role", "model").put(
                            "parts",
                            JSONArray().put(JSONObject().put("functionCall", fnCall))
                        )
                    )
                    followContents.put(
                        JSONObject().put("role", "user").put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "functionResponse",
                                    JSONObject()
                                        .put("name", "web_search")
                                        .put(
                                            "response",
                                            JSONObject().put(
                                                "results",
                                                results.ifBlank { "No results found." }
                                            )
                                        )
                                )
                            )
                        )
                    )
                    followBody.remove("tools")
                    val followReq = Request.Builder()
                        .url("${endpoint(model)}?key=$key")
                        .post(
                            followBody.toString()
                                .toRequestBody("application/json".toMediaType())
                        )
                        .build()
                    val followText = try {
                        httpStream.newCall(followReq).execute().use { fr ->
                            val fj = JSONObject(fr.body?.string().orEmpty())
                            val fp = fj.optJSONArray("candidates")
                                ?.optJSONObject(0)?.optJSONObject("content")
                                ?.optJSONArray("parts")
                            val fsb = StringBuilder()
                            if (fp != null) {
                                for (i in 0 until fp.length()) {
                                    val p = fp.optJSONObject(i) ?: continue
                                    if (p.optBoolean("thought")) continue
                                    fsb.append(p.optString("text"))
                                }
                            }
                            fsb.toString().trim()
                        }
                    } catch (e: Exception) {
                        ""
                    }
                    if (followText.isNotBlank()) {
                        onPartial?.invoke(fixAddress(followText, unfiltered))
                        return RestResult.Ok(fixAddress(followText, unfiltered))
                    }
                }
                val sb = StringBuilder()
                for (i in 0 until partsOut.length()) {
                    val p = partsOut.optJSONObject(i) ?: continue
                    if (p.optBoolean("thought")) continue // skip internal reasoning parts
                    p.optString("text").let { sb.append(it) }
                }
                val text = sb.toString().trim()
                if (text.isBlank()) {
                    if (!freshRetryDone && (history.isNotEmpty() || memory.isNotBlank())) {
                        askModel(
                            key, model, question, inlineParts,
                            emptyList(), "", unfiltered, true,
                            stream = stream, onPartial = onPartial
                        )
                    } else {
                        RestResult.Fail(
                            "Google returned an empty reply — please try again.",
                            emptyReply = true
                        )
                    }
                } else {
                    onPartial?.invoke(fixAddress(text, unfiltered))
                    RestResult.Ok(fixAddress(text, unfiltered))
                }
            }
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (netRetry < 2 &&
                (msg.contains("Unable to resolve host") ||
                    e is java.net.UnknownHostException)
            ) {
                Log.d(PERF_TAG, "network retry ${netRetry + 1}: $msg")
                try {
                    Thread.sleep(1500)
                } catch (ie: Exception) {
                }
                askModel(
                    key, model, question, inlineParts, history, memory,
                    unfiltered, freshRetryDone, thinkingRetryDone,
                    stream = stream, onPartial = onPartial,
                    relaxSafety = relaxSafety, truncRetryDone = truncRetryDone,
                    searchDone = searchDone, netRetry = netRetry + 1
                )
            } else {
                RestResult.Fail(
                    "Network masla hai, internet check karke dobara try karo."
                )
            }
        }
    }
}
