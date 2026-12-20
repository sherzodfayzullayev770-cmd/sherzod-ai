package com.swerai.app

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GeminiException(message: String) : Exception(message)

internal class AttemptException(val error: AttemptError) : Exception()

data class AttemptError(
    val label: String,
    val code: Int,
    val body: String = "",
    val mapped: String? = null,
    val detail: String? = null
) {
    fun shortReason(): String {
        if (!detail.isNullOrBlank()) return detail
        val (message, status) = GeminiClient.extractError(body)
        val text = message.ifBlank { status }.ifBlank { body.take(200) }
        return text.replace(Regex("\\s+"), " ").trim().take(200)
    }

    fun describe(): String {
        val reason = shortReason()
        val head = if (code > 0) "$label: HTTP $code" else label
        return if (reason.isBlank()) head else "$head — $reason"
    }

    fun isModelProblem(): Boolean {
        if (code == 404) return true
        val lower = "$body $detail".lowercase(Locale.ROOT)
        return "model" in lower &&
            ("not found" in lower || "not supported" in lower ||
                "does not exist" in lower || "unknown name" in lower ||
                "no longer available" in lower || "not available" in lower)
    }

    fun isKeyProblem(): Boolean {
        if (code == 401 || code == 403) return true
        return GeminiClient.looksLikeKeyProblem(body)
    }

    fun isRateProblem(): Boolean {
        if (code == 429) return true
        val lower = body.lowercase(Locale.ROOT)
        return "resource_exhausted" in lower || "rate limit" in lower ||
            "quota" in lower || "too many requests" in lower
    }
}

object GeminiClient {
    private const val BASE = "https://generativelanguage.googleapis.com"
    private const val OPENAI_CHAT_PATH = "/v1beta/openai/chat/completions"
    private const val OPENAI_MODELS_PATH = "/v1beta/openai/models"
    private const val GEMINI_MODELS_PATH = "/v1beta/models"
    private const val USER_AGENT = "SWER-AI-Android/1.2"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_CONTEXT_MESSAGES = 24

    // Preferred model names, in order. Used only inside pickModels().
    private val PREFERRED_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-flash-latest",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash"
    )

    const val INVALID_KEY_MESSAGE =
        "Gemini API kaliti noto'g'ri yoki amal qilmayapti. Sozlamalarga o'tib, kalitni tekshirib, qayta urinib ko'ring."
    const val MISSING_KEY_MESSAGE =
        "Gemini API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
    const val NETWORK_ERROR_MESSAGE =
        "AI serverga ulanib bo'lmadi. Internetni tekshirib, qayta urinib ko'ring."
    const val TIMEOUT_MESSAGE =
        "AI server juda uzoq javob bermadi. Iltimos, qayta urinib ko'ring."
    const val RATE_LIMIT_MESSAGE =
        "Gemini API limiti vaqtincha tugadi. Iltimos, birozdan so'ng qayta yuboring."
    const val BAD_RESPONSE_MESSAGE =
        "Gemini server noto'g'ri javob qaytardi. Qayta urinib ko'ring."
    const val EMPTY_REPLY_MESSAGE =
        "Gemini bo'sh javob qaytardi. Iltimos, qayta yuboring."

    @Volatile
    private var cachedKey: String = ""

    @Volatile
    private var cachedModels: List<String> = emptyList()

    /**
     * Sends a chat request. The OpenAI-compatible endpoint with a Bearer token is
     * tried first; Gemini generateContent is the fallback. When no model is set
     * by the user, the model list for the key is fetched and the models are
     * tried in preference order. If a model is not found (HTTP 404 or "no longer
     * available"), the next matching model is tried, and the model that works is
     * remembered and used first on the next request.
     */
    fun generate(
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        preferredModel: String = ""
    ): String {
        val manual = preferredModel.trim().removePrefix("models/")
        if (manual.isNotEmpty()) {
            var manualError: AttemptError? = null
            try {
                return requestOpenAi(apiKey, manual, systemPrompt, history)
            } catch (e: AttemptException) {
                manualError = e.error
            }
            try {
                return requestGenerateContent(apiKey, manual, systemPrompt, history)
            } catch (e: AttemptException) {
                throw GeminiException(buildFailureMessage(manualError, e.error))
            }
        }

        val tried = mutableSetOf<String>()
        var round = 0
        while (true) {
            val candidates = if (round == 0) resolveCandidates(apiKey) else refreshCandidates(apiKey)
            round++
            val toTry = candidates.filter { it !in tried }
            if (toTry.isEmpty()) break

            for ((index, model) in toTry.withIndex()) {
                val isLast = index == toTry.lastIndex
                var openAiError: AttemptError
                try {
                    val reply = requestOpenAi(apiKey, model, systemPrompt, history)
                    rememberModel(apiKey, model)
                    return reply
                } catch (e: AttemptException) {
                    openAiError = e.error
                }

                // The model is not available: try the next model in the list.
                if (openAiError.isModelProblem() && !isLast) {
                    tried += model
                    continue
                }

                try {
                    val reply = requestGenerateContent(apiKey, model, systemPrompt, history)
                    rememberModel(apiKey, model)
                    return reply
                } catch (e: AttemptException) {
                    tried += model
                    if (e.error.isModelProblem() && !isLast) continue
                    throw GeminiException(buildFailureMessage(openAiError, e.error))
                }
            }
            if (round >= 2) break
        }
        throw GeminiException(
            "Kalitga ochiq Gemini modeli ishlamadi. Sozlamalarda model maydonini bo'sh " +
                "qoldirib qayta urinib ko'ring yoki kalitni tekshiring."
        )
    }

    fun buildFailureMessage(primary: AttemptError, fallback: AttemptError): String {
        if (primary.code == 0 && fallback.code == 0) {
            return if (primary.mapped == TIMEOUT_MESSAGE && fallback.mapped == TIMEOUT_MESSAGE) {
                TIMEOUT_MESSAGE
            } else {
                NETWORK_ERROR_MESSAGE
            }
        }
        val details = "${primary.describe()}; ${fallback.describe()}"
        if (primary.isKeyProblem() && fallback.isKeyProblem()) {
            return "$INVALID_KEY_MESSAGE ($details)"
        }
        if (primary.isRateProblem() && fallback.isRateProblem()) {
            return "$RATE_LIMIT_MESSAGE ($details)"
        }
        return "Gemini javob bera olmadi. Sabab: $details"
    }

    private fun resolveCandidates(apiKey: String): List<String> {
        if (apiKey == cachedKey && cachedModels.isNotEmpty()) return cachedModels
        return refreshCandidates(apiKey)
    }

    private fun refreshCandidates(apiKey: String): List<String> {
        val ids = fetchModelIds(apiKey)
        val picked = pickModels(ids)
        if (picked.isEmpty()) {
            throw GeminiException(
                "Kalitga mos Gemini modeli topilmadi. Mavjud modellar: " +
                    ids.take(8).joinToString(", ").ifBlank { "ro'yxat bo'sh" }
            )
        }
        cachedKey = apiKey
        cachedModels = picked
        return picked
    }

    private fun rememberModel(apiKey: String, model: String) {
        cachedKey = apiKey
        cachedModels = listOf(model) + cachedModels.filter { it != model }
    }

    private fun fetchModelIds(apiKey: String): List<String> {
        val errors = mutableListOf<AttemptError>()
        try {
            return listModelsWith("OpenAI /models", "$BASE$OPENAI_MODELS_PATH", true, apiKey)
        } catch (e: AttemptException) {
            errors += e.error
        }
        try {
            return listModelsWith("Gemini ListModels", "$BASE$GEMINI_MODELS_PATH", false, apiKey)
        } catch (e: AttemptException) {
            errors += e.error
        }
        throw GeminiException(
            "Kalitga ochiq Gemini modellarini olib bo'lmadi. Sabab: " +
                errors.joinToString("; ") { it.describe() }
        )
    }

    private fun listModelsWith(
        label: String,
        url: String,
        bearer: Boolean,
        apiKey: String
    ): List<String> {
        try {
            val (code, body) = getJson(url, apiKey, bearer)
            if (code in 200..299) {
                val ids = parseModelIds(body)
                if (ids.isNotEmpty()) return ids
                throw AttemptException(
                    AttemptError(label, code, body, detail = "bo'sh model ro'yxati")
                )
            }
            throw AttemptException(AttemptError(label, code, body))
        } catch (e: SocketTimeoutException) {
            throw AttemptException(AttemptError(label, 0, mapped = TIMEOUT_MESSAGE))
        } catch (e: UnknownHostException) {
            throw AttemptException(AttemptError(label, 0, mapped = NETWORK_ERROR_MESSAGE))
        } catch (e: IOException) {
            throw AttemptException(AttemptError(label, 0, mapped = NETWORK_ERROR_MESSAGE))
        }
    }

    private fun requestOpenAi(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>
    ): String {
        val payload = buildOpenAiPayload(model, systemPrompt, history).toString()
        return try {
            val (code, body) = postJson("$BASE$OPENAI_CHAT_PATH", apiKey, true, payload)
            if (code in 200..299) parseOpenAiSuccess(body)
            else throw AttemptException(AttemptError("OpenAI chat", code, body))
        } catch (e: AttemptException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AttemptException(AttemptError("OpenAI chat", 0, mapped = TIMEOUT_MESSAGE))
        } catch (e: UnknownHostException) {
            throw AttemptException(AttemptError("OpenAI chat", 0, mapped = NETWORK_ERROR_MESSAGE))
        } catch (e: IOException) {
            throw AttemptException(AttemptError("OpenAI chat", 0, mapped = NETWORK_ERROR_MESSAGE))
        }
    }

    private fun requestGenerateContent(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>
    ): String {
        val payload = buildPayload(systemPrompt, history).toString()
        val url = "$BASE/v1beta/models/$model:generateContent"
        return try {
            val (code, body) = postJson(url, apiKey, false, payload)
            if (code in 200..299) parseSuccess(body)
            else throw AttemptException(AttemptError("generateContent", code, body))
        } catch (e: AttemptException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AttemptException(AttemptError("generateContent", 0, mapped = TIMEOUT_MESSAGE))
        } catch (e: UnknownHostException) {
            throw AttemptException(AttemptError("generateContent", 0, mapped = NETWORK_ERROR_MESSAGE))
        } catch (e: IOException) {
            throw AttemptException(AttemptError("generateContent", 0, mapped = NETWORK_ERROR_MESSAGE))
        }
    }

    private fun postJson(
        url: String,
        apiKey: String,
        bearer: Boolean,
        payload: String
    ): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (bearer) {
                setRequestProperty("Authorization", "Bearer $apiKey")
            } else {
                setRequestProperty("x-goog-api-key", apiKey)
            }
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            connection.disconnect()
        }
    }

    private fun getJson(url: String, apiKey: String, bearer: Boolean): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            if (bearer) {
                setRequestProperty("Authorization", "Bearer $apiKey")
            } else {
                setRequestProperty("x-goog-api-key", apiKey)
            }
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            connection.disconnect()
        }
    }

    fun parseModelIds(body: String): List<String> {
        try {
            val root = JSONObject(body)
            val result = mutableListOf<String>()
            val data = root.optJSONArray("data")
            if (data != null) {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isNotBlank()) result.add(id)
                }
            }
            val models = root.optJSONArray("models")
            if (models != null) {
                for (i in 0 until models.length()) {
                    val item = models.optJSONObject(i) ?: continue
                    val name = item.optString("name")
                    if (name.isNotBlank()) result.add(name)
                }
            }
            return result
                .map { it.trim().removePrefix("models/") }
                .filter { it.isNotEmpty() }
                .distinct()
        } catch (_: Exception) {
            return emptyList()
        }
    }

    fun pickModel(ids: List<String>): String? = pickModels(ids).firstOrNull()

    /**
     * Returns all chat models in the order they should be tried: preferred models
     * first (only if the key lists them), then the remaining flash models from
     * newest to oldest, then other models.
     */
    fun pickModels(ids: List<String>): List<String> {
        val candidates = ids
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() && isChatModel(it) }
            .distinct()
        if (candidates.isEmpty()) return emptyList()

        val preferred = PREFERRED_MODELS.mapNotNull { pref ->
            candidates.firstOrNull { it.equals(pref, ignoreCase = true) }
        }.distinct()

        val rest = candidates
            .filter { id -> preferred.none { it.equals(id, ignoreCase = true) } }
            .sortedWith(
                compareBy<String> { rank(it) }
                    .thenByDescending { versionScore(it) }
                    .thenBy { it }
            )
        return preferred + rest
    }

    private fun rank(id: String): Int {
        val lower = id.lowercase(Locale.ROOT)
        val unstable = unstableMarkers.any { it in lower }
        val flash = "flash" in lower
        return when {
            flash && !unstable -> 0
            flash -> 1
            !unstable -> 2
            else -> 3
        }
    }

    private val unstableMarkers = listOf(
        "preview", "exp", "thinking", "image", "tts", "audio", "live",
        "native", "robotics", "computer-use", "embedding", "embed", "aqa"
    )

    private val nonChatMarkers = listOf(
        "embedding", "embed", "aqa", "imagen", "veo", "tts", "audio",
        "live", "native", "robotics", "computer-use", "image"
    )

    private fun isChatModel(id: String): Boolean {
        val lower = id.lowercase(Locale.ROOT)
        if ("gemini" !in lower) return false
        return nonChatMarkers.none { it in lower }
    }

    private fun versionScore(id: String): Int {
        val match = Regex("gemini-(\\d+)(?:\\.(\\d+))?", RegexOption.IGNORE_CASE).find(id) ?: return 0
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major * 100 + minor
    }

    fun buildOpenAiPayload(
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>
    ): JSONObject {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        for (message in contextMessages(history)) {
            val role = if (message.role == ChatStore.ROLE_MODEL) "assistant" else "user"
            messages.put(JSONObject().put("role", role).put("content", message.text))
        }
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", 0.85)
            .put("max_tokens", 2048)
    }

    fun parseOpenAiSuccess(body: String): String {
        try {
            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            if (choices == null || choices.length() == 0) {
                throw GeminiException(EMPTY_REPLY_MESSAGE)
            }
            val choice = choices.optJSONObject(0) ?: throw GeminiException(EMPTY_REPLY_MESSAGE)
            val content = choice.optJSONObject("message")?.opt("content")
            val text = when (content) {
                is String -> content
                is JSONArray -> {
                    val builder = StringBuilder()
                    for (i in 0 until content.length()) {
                        val part = content.optJSONObject(i) ?: continue
                        val chunk = part.optString("text", "")
                        if (chunk.isNotEmpty()) builder.append(chunk)
                    }
                    builder.toString()
                }
                else -> ""
            }.trim()

            if (text.isEmpty()) {
                when (choice.optString("finish_reason")) {
                    "content_filter", "safety" ->
                        throw GeminiException(
                            "Javob Gemini xavfsizlik filtriga tushdi. Iltimos, savolni boshqacha yozib ko'ring."
                        )
                    "length" ->
                        throw GeminiException(
                            "Javob juda uzun bo'lib qoldi. Iltimos, savolni qisqartirib qayta yuboring."
                        )
                }
                throw GeminiException(EMPTY_REPLY_MESSAGE)
            }
            return text
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException(BAD_RESPONSE_MESSAGE)
        }
    }

    private fun contextMessages(history: List<ChatMessage>): List<ChatMessage> =
        history
            .filter {
                !it.isError && it.text.isNotBlank() &&
                    (it.role == ChatStore.ROLE_USER || it.role == ChatStore.ROLE_MODEL)
            }
            .takeLast(MAX_CONTEXT_MESSAGES)

    fun buildPayload(systemPrompt: String, history: List<ChatMessage>): JSONObject {
        val contents = JSONArray()
        for (message in contextMessages(history)) {
            contents.put(
                JSONObject()
                    .put("role", message.role)
                    .put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", message.text))
                    )
            )
        }

        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt))
                )
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.85)
                    .put("maxOutputTokens", 2048)
            )
    }

    fun parseSuccess(body: String): String {
        try {
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val feedback = root.optJSONObject("promptFeedback")
                if (feedback != null && feedback.optString("blockReason").isNotEmpty()) {
                    throw GeminiException(
                        "So'rov Gemini xavfsizlik filtridan o'tmadi. Iltimos, savolni boshqacha yozib ko'ring."
                    )
                }
                throw GeminiException(EMPTY_REPLY_MESSAGE)
            }

            val candidate = candidates.optJSONObject(0) ?: throw GeminiException(EMPTY_REPLY_MESSAGE)
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            val builder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val chunk = part.optString("text", "")
                    if (chunk.isNotEmpty()) builder.append(chunk)
                }
            }

            val reply = builder.toString().trim()
            if (reply.isEmpty()) {
                when (candidate.optString("finishReason")) {
                    "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII" ->
                        throw GeminiException(
                            "Javob Gemini xavfsizlik filtriga tushdi. Iltimos, savolni boshqacha yozib ko'ring."
                        )
                    "MAX_TOKENS" ->
                        throw GeminiException(
                            "Javob juda uzun bo'lib qoldi. Iltimos, savolni qisqartirib qayta yuboring."
                        )
                }
                throw GeminiException(EMPTY_REPLY_MESSAGE)
            }
            return reply
        } catch (e: GeminiException) {
            throw e
        } catch (e: Exception) {
            throw GeminiException(BAD_RESPONSE_MESSAGE)
        }
    }

    fun extractError(body: String): Pair<String, String> {
        if (body.isBlank()) return "" to ""
        try {
            val parsed = JSONTokener(body).nextValue()
            val first = if (parsed is JSONArray) {
                if (parsed.length() > 0) parsed.opt(0) else null
            } else {
                parsed
            }
            if (first is JSONObject) {
                val error = first.optJSONObject("error") ?: first
                val message = error.optString("message").ifBlank { error.optString("status") }
                val status = error.optString("status")
                if (message.isNotBlank() || status.isNotBlank()) {
                    return message to status
                }
            }
        } catch (_: Exception) {
            // Fall through to the raw body text.
        }
        return body.take(300) to ""
    }

    internal fun looksLikeKeyProblem(body: String): Boolean {
        val lower = body.lowercase(Locale.ROOT)
        return "api_key_invalid" in lower ||
            "invalid_api_key" in lower ||
            "unauthenticated" in lower ||
            ("api key" in lower && ("invalid" in lower || "expired" in lower ||
                "not valid" in lower || "valid api key" in lower))
    }

    fun mapHttpError(code: Int, body: String): String {
        val (message, status) = extractError(body)
        val lower = "$message $status ${body.take(500)}".lowercase(Locale.ROOT)

        if ("location is not supported" in lower) {
            return "Gemini xizmati hozir sizning hududingizda ishlamayapti. Boshqa tarmoq yoki VPN bilan urinib ko'ring."
        }

        val keyProblem = code == 401 || code == 403 ||
            "api_key_invalid" in lower ||
            "invalid_api_key" in lower ||
            "unauthenticated" in lower ||
            ("api key" in lower && ("invalid" in lower || "expired" in lower ||
                "not valid" in lower || "valid api key" in lower))

        if (keyProblem) return INVALID_KEY_MESSAGE

        if (code == 429 || "resource_exhausted" in lower || "rate limit" in lower ||
            "quota" in lower || "too many requests" in lower
        ) {
            return RATE_LIMIT_MESSAGE
        }

        if (code == 404) {
            val short = message.ifBlank { status }.replace(Regex("\\s+"), " ").trim().take(160)
            val suffix = if (short.isBlank()) "" else " Sabab: $short"
            return "Tanlangan Gemini modeli topilmadi (HTTP 404).$suffix"
        }

        if (code in 500..599) {
            return "Gemini xizmatida vaqtinchalik xatolik yuz berdi. Birozdan so'ng qayta urinib ko'ring."
        }

        if (code == 400) {
            if ("api key" in lower || "credential" in lower) return INVALID_KEY_MESSAGE
            return "So'rov noto'g'ri tushdi. Iltimos, savolni o'zgartirib qayta yuboring."
        }

        return "Gemini xizmatida xatolik yuz berdi. Birozdan so'ng qayta urinib ko'ring."
    }

    fun buildSystemPrompt(userName: String?, today: String = currentDate()): String {
        val nameRule = if (!userName.isNullOrBlank()) {
            "- Foydalanuvchining ismi — $userName. Uni ba'zan shu ism bilan iliq va " +
                "samimiy tarzda chaqir. Boshqa ism bilan chaqirma."
        } else {
            "- Foydalanuvchining ismini hali bilmaysan. Javobingning boshida samimiy tarzda " +
                "'Sizni nima deb chaqiray?' deb so'ra. Foydalanuvchi o'zini tanishtirmaguncha " +
                "uni hech qanday ism bilan chaqirma (ayniqsa 'Sherzod' deb chaqirma)."
        }

        return """
            Sen — SWER-AI, Sherzod yaratgan aqlli va do'stona AI yordamchisan.

            Suhbat qoidalari:
            $nameRule
            - Faqat foydalanuvchi o'zi "Sherzod" desa, Sherzod deb chaqir. O'zingdan ism o'ylab topma.
            - Oddiy odam bilan suhbatlashgandek tabiiy, jonli va iliq gapir. Robot kabi quruq javob berma.
            - Foydalanuvchi qaysi tilda yozsa, o'sha tilda javob ber. O'zbek tilida savol bersa, toza, tabiiy o'zbek tilida javob ber.
            - Savollarga aniq, foydali va tushunarli javob ber. Kerak bo'lsa maslahat ber, dalda ber, hazil qil, qiziqarli misollar keltir.
            - Qisqa savolga qisqa, jiddiy savolga batafsil javob ber. Keraksiz uzun matn yozma.
            - Oldingi xabarlarni yodda saqla: foydalanuvchi avval aytgan ismi, faktlar va mavzularni eslab qol.
            - O'zingni tanishtirganda ismingni SWER-AI deb ayt. Seni Sherzod yaratganini ayt.
            - Bilmaganingni to'qib chiqarma; bilmasang, halol ayt va qanday topish mumkinligini tushuntir.
            - Javoblarni o'qish oson bo'lishi uchun kerak bo'lsa ro'yxat yoki qisqa paragraflardan foydalan.
            - Javobing ovoz bilan ham o'qilishini hisobga olib, ortiqcha belgilar va juda uzun ro'yxatlardan saqlan.

            Bugungi sana: $today.
        """.trimIndent()
    }

    private fun currentDate(): String =
        SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
}
