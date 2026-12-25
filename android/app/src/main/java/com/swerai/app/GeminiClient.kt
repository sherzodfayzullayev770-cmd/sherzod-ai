package com.swerai.app

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedReader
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

    fun isRetryable(): Boolean {
        if (code in setOf(429, 500, 502, 503, 504)) return true
        if (code == 0) {
            val mappedLower = (mapped ?: "").lowercase(Locale.ROOT)
            return mappedLower == GeminiClient.TIMEOUT_MESSAGE.lowercase(Locale.ROOT) ||
                "timeout" in mappedLower
        }
        return false
    }

    fun isTransient(): Boolean = isRetryable()

    fun isTemporary(): Boolean = isRetryable()

    fun isOverloaded(): Boolean {
        if (code == 503) return true
        val lower = "$body $detail ${mapped ?: ""}".lowercase(Locale.ROOT)
        return "high demand" in lower || "overloaded" in lower ||
            "currently experiencing" in lower
    }

    fun isServerProblem(): Boolean = code in 500..599
}

object GeminiClient {
    private const val BASE = "https://generativelanguage.googleapis.com"
    private const val OPENAI_CHAT_PATH = "/v1beta/openai/chat/completions"
    private const val OPENAI_MODELS_PATH = "/v1beta/openai/models"
    private const val GEMINI_MODELS_PATH = "/v1beta/models"
    private const val USER_AGENT = "SWER-AI-Android/1.14"
    private const val STICKY_MODEL_TTL_MS = 3 * 60 * 1000L
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val TOTAL_BUDGET_MS = 45_000
    private const val MAX_CONTEXT_MESSAGES = 10
    private const val TEMPERATURE = 0.7
    private const val MAX_OUTPUT_TOKENS = 900
    private const val NETWORK_RETRY_DELAY_MS = 250L
    private const val LOG_TAG = "SWER-AI"

    private val PREFERRED_MODELS = listOf(
        "gemini-3.8-flash",
        "gemini-3.7-flash",
        "gemini-3.6-flash",
        "gemini-3.5-flash",
        "gemini-3.5-flash-lite",
        "gemini-flash-latest",
        "gemini-3.8-flash-lite",
        "gemini-3.7-flash-lite",
        "gemini-3.6-flash-lite",
        "gemini-flash-lite-latest",
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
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
    const val BUSY_MESSAGE =
        "Gemini hozir band. Birozdan keyin qayta urinib ko'ring."
    const val OVERLOADED_MESSAGE = BUSY_MESSAGE
    const val ALL_MODELS_BUSY_MESSAGE = BUSY_MESSAGE
    const val SERVICE_BUSY_MESSAGE = BUSY_MESSAGE
    const val GEMINI_BUSY_MESSAGE = BUSY_MESSAGE

    @Volatile
    private var cachedKey: String = ""

    @Volatile
    private var cachedModels: List<String> = emptyList()

    @Volatile
    private var stickyModel: String = ""

    @Volatile
    private var stickyUntil: Long = 0L

    @Volatile
    var currentModel: String = ""
        private set

    @Volatile
    private var requestDeadline: Long = 0L

    @Volatile
    var lastLatencyMs: Long = 0
        private set

    @Volatile
    var lastModel: String = ""
        private set

    private class ModelAttempt(
        val reply: String? = null,
        val openAiError: AttemptError? = null,
        val generateError: AttemptError? = null,
        val hadStreamDelta: Boolean = false
    )

    fun generate(
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        preferredModel: String = "",
        imageBase64: String = "",
        onDelta: ((String) -> Unit)? = null
    ): String {
        if (apiKey.isBlank()) throw GeminiException(MISSING_KEY_MESSAGE)
        val startedAt = System.currentTimeMillis()
        requestDeadline = startedAt + TOTAL_BUDGET_MS
        val manual = preferredModel.trim().removePrefix("models/")
        val tried = mutableSetOf<String>()
        var round = 0
        var streamingDisabled = false
        var lastOpenAiError: AttemptError? = null
        var lastGenError: AttemptError? = null
        var allBusy = true
        var anyAttempt = false

        fun streamCallback(): ((String) -> Unit)? =
            if (streamingDisabled || onDelta == null) null else onDelta

        if (manual.isNotEmpty()) {
            if (System.currentTimeMillis() > requestDeadline) {
                throw GeminiException(TIMEOUT_MESSAGE)
            }
            val usedStreaming = streamCallback() != null
            val attempt = attemptModel(
                apiKey, manual, systemPrompt, history,
                imageBase64, streamCallback(), false
            )
            val reply = attempt.reply
            if (reply != null) {
                markSticky(manual)
                rememberModel(apiKey, manual)
                logSuccess(manual, reply, startedAt, onDelta != null)
                return reply
            }
            val openAiError = attempt.openAiError!!
            val genError = attempt.generateError!!
            lastOpenAiError = openAiError
            lastGenError = genError
            tried += manual.lowercase()
            anyAttempt = true
            if (!(openAiError.isOverloaded() || genError.isOverloaded())) allBusy = false
            val keyProblem = openAiError.isKeyProblem() || genError.isKeyProblem()
            val retryable = openAiError.isRetryable() || genError.isRetryable() ||
                openAiError.isModelProblem() || genError.isModelProblem()
            if (keyProblem) {
                throw GeminiException(buildFailureMessage(openAiError, genError))
            }
            if (!retryable) {
                throw GeminiException(buildFailureMessage(openAiError, genError))
            }
            if (usedStreaming) streamingDisabled = true
        }

        while (System.currentTimeMillis() <= requestDeadline) {
            val rawCandidates = try {
                if (round == 0) resolveCandidates(apiKey) else refreshCandidates(apiKey)
            } catch (e: GeminiException) {
                if (lastOpenAiError != null && lastGenError != null) {
                    throw e
                }
                throw e
            }
            round++
            val candidates = applySticky(rawCandidates)
            val toTry = candidates.filter { it.lowercase() !in tried }
            if (toTry.isEmpty()) break

            for ((index, model) in toTry.withIndex()) {
                if (System.currentTimeMillis() > requestDeadline) break
                val isLast = index == toTry.lastIndex
                val usedStreaming = streamCallback() != null
                val attempt = attemptModel(
                    apiKey, model, systemPrompt, history,
                    imageBase64, streamCallback(),
                    skipGenerateOnModelProblem = !isLast
                )
                val reply = attempt.reply
                if (reply != null) {
                    markSticky(model)
                    rememberModel(apiKey, model)
                    logSuccess(model, reply, startedAt, onDelta != null)
                    return reply
                }
                val openAiError = attempt.openAiError!!
                val genError = attempt.generateError!!
                tried += model.lowercase()
                lastOpenAiError = openAiError
                lastGenError = genError
                anyAttempt = true
                if (!(openAiError.isOverloaded() || genError.isOverloaded())) allBusy = false
                if (usedStreaming) streamingDisabled = true

                val retryable = openAiError.isRetryable() || genError.isRetryable() ||
                    openAiError.isModelProblem() || genError.isModelProblem()
                if (!retryable) {
                    if (openAiError.isKeyProblem() || genError.isKeyProblem()) {
                        throw GeminiException(buildFailureMessage(openAiError, genError))
                    }
                    throw GeminiException(buildFailureMessage(openAiError, genError))
                }
                if (openAiError.isModelProblem() && !isLast) continue
                if (genError.isModelProblem() && !isLast) continue
            }
            if (round >= 2) break
        }

        if (anyAttempt && allBusy) {
            throw GeminiException(BUSY_MESSAGE)
        }
        if (lastOpenAiError != null && lastGenError != null) {
            throw GeminiException(buildFailureMessage(lastOpenAiError, lastGenError))
        }
        throw GeminiException(
            "Kalitga ochiq Gemini modeli ishlamadi. Sozlamalarda model maydonini bo'sh " +
                "qoldirib qayta urinib ko'ring yoki kalitni tekshiring."
        )
    }

    private fun attemptModel(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String = "",
        onDelta: ((String) -> Unit)?,
        skipGenerateOnModelProblem: Boolean
    ): ModelAttempt {
        currentModel = model
        if (System.currentTimeMillis() > requestDeadline) {
            val timeout = AttemptError("OpenAI chat ($model)", 0, mapped = TIMEOUT_MESSAGE)
            return ModelAttempt(openAiError = timeout, generateError = timeout)
        }
        var networkRetried = false
        while (true) {
            var openAiError: AttemptError
            try {
                val reply = requestOpenAi(apiKey, model, systemPrompt, history, imageBase64, onDelta)
                return ModelAttempt(reply = reply)
            } catch (e: AttemptException) {
                openAiError = e.error
            }
            if (skipGenerateOnModelProblem && openAiError.isModelProblem()) {
                return ModelAttempt(openAiError = openAiError, generateError = openAiError)
            }

            var genError: AttemptError
            try {
                val reply = requestGenerateContent(apiKey, model, systemPrompt, history, imageBase64)
                return ModelAttempt(reply = reply)
            } catch (e: AttemptException) {
                genError = e.error
            }

            if (openAiError.code == 0 && genError.code == 0 && !networkRetried &&
                System.currentTimeMillis() <= requestDeadline
            ) {
                networkRetried = true
                try {
                    Thread.sleep(NETWORK_RETRY_DELAY_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                continue
            }
            return ModelAttempt(openAiError = openAiError, generateError = genError)
        }
    }

    private fun logSuccess(model: String, reply: String, startedAt: Long, streamed: Boolean) {
        val elapsed = System.currentTimeMillis() - startedAt
        val approxTokens = (reply.length + 3) / 4
        lastLatencyMs = elapsed
        lastModel = model
        try {
            Log.i(
                LOG_TAG,
                "chat model=$model time=${elapsed}ms chars=${reply.length} tokens≈$approxTokens stream=$streamed"
            )
        } catch (_: Exception) {
        }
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
        if (apiKey == cachedKey && cachedModels.isNotEmpty()) return applySticky(cachedModels)
        return applySticky(refreshCandidates(apiKey))
    }

    private fun refreshCandidates(apiKey: String): List<String> {
        val ids = fetchModelIds(apiKey)
        val picked = pickModels(ids)
        if (picked.isEmpty()) {
            throw GeminiException(
                "Kalitga ochiq Gemini modeli topilmadi. Mavjud modellar: " +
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

    private fun markSticky(model: String) {
        stickyModel = model
        stickyUntil = System.currentTimeMillis() + STICKY_MODEL_TTL_MS
    }

    private fun applySticky(list: List<String>): List<String> {
        val now = System.currentTimeMillis()
        if (stickyModel.isEmpty() || now >= stickyUntil) {
            if (now >= stickyUntil) stickyModel = ""
            return list
        }
        val sticky = stickyModel
        return listOf(sticky) + list.filter { !it.equals(sticky, ignoreCase = true) }
    }

    private fun fetchModelIds(apiKey: String): List<String> {
        if (System.currentTimeMillis() > requestDeadline && requestDeadline > 0) {
            throw GeminiException(TIMEOUT_MESSAGE)
        }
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

    private fun openPost(
        url: String,
        apiKey: String,
        bearer: Boolean,
        payload: String
    ): HttpURLConnection {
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
        } catch (e: Exception) {
            connection.disconnect()
            throw e
        }
        return connection
    }

    private fun requestOpenAi(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String = "",
        onDelta: ((String) -> Unit)?
    ): String {
        val stream = onDelta != null
        val payload = buildOpenAiPayload(model, systemPrompt, history, imageBase64, stream = stream).toString()
        try {
            val connection = openPost("$BASE$OPENAI_CHAT_PATH", apiKey, true, payload)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    val body = connection.errorStream
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    throw AttemptException(AttemptError("OpenAI chat ($model)", code, body))
                }
                val reader = connection.inputStream.bufferedReader(Charsets.UTF_8)
                if (onDelta == null) {
                    val body = reader.use { it.readText() }
                    return parseOpenAiSuccess(body)
                }
                return readOpenAiStream(connection, reader, onDelta, model)
            } finally {
                connection.disconnect()
            }
        } catch (e: AttemptException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AttemptException(AttemptError("OpenAI chat ($model)", 0, mapped = TIMEOUT_MESSAGE))
        } catch (e: UnknownHostException) {
            throw AttemptException(AttemptError("OpenAI chat ($model)", 0, mapped = NETWORK_ERROR_MESSAGE))
        } catch (e: IOException) {
            throw AttemptException(AttemptError("OpenAI chat ($model)", 0, mapped = NETWORK_ERROR_MESSAGE))
        }
    }

    private fun readOpenAiStream(
        connection: HttpURLConnection,
        reader: BufferedReader,
        onDelta: (String) -> Unit,
        model: String = ""
    ): String {
        val contentType = connection.contentType.orEmpty().lowercase(Locale.ROOT)
        val firstLine = reader.readLine()
            ?: throw AttemptException(
                AttemptError("OpenAI chat ($model)", 200, detail = EMPTY_REPLY_MESSAGE)
            )
        val trimmedFirst = firstLine.trimStart()
        val looksSse = "text/event-stream" in contentType || trimmedFirst.startsWith("data:")
        var sentAny = false
        var lastPartial = ""
        try {
            if (!looksSse) {
                val raw = StringBuilder(firstLine)
                var line = reader.readLine()
                while (line != null) {
                    raw.append('\n').append(line)
                    line = reader.readLine()
                }
                val reply = parseOpenAiSuccess(raw.toString())
                onDelta(reply)
                return reply
            }
            val builder = StringBuilder()
            var line: String? = firstLine
            while (line != null && System.currentTimeMillis() <= requestDeadline) {
                val trimmed = line.trim()
                if (trimmed.startsWith("data:")) {
                    val data = trimmed.removePrefix("data:").trim()
                    if (data.isNotEmpty() && data != "[DONE]") {
                        val delta = parseOpenAiStreamDelta(data)
                        if (delta.isNotEmpty()) {
                            builder.append(delta)
                            val full = builder.toString()
                            lastPartial = full
                            onDelta(full)
                            sentAny = true
                        }
                    }
                }
                line = reader.readLine()
            }
            if (System.currentTimeMillis() > requestDeadline) {
                throw AttemptException(
                    AttemptError("OpenAI chat ($model)", 0, mapped = TIMEOUT_MESSAGE)
                )
            }
            val reply = builder.toString().trim()
            if (reply.isEmpty()) {
                throw AttemptException(
                    AttemptError("OpenAI chat ($model)", 200, detail = EMPTY_REPLY_MESSAGE)
                )
            }
            return reply
        } catch (e: Exception) {
            val partial = lastPartial.trim()
            if (sentAny && partial.isNotEmpty()) {
                return partial
            }
            if (e is AttemptException) throw e
            if (e is SocketTimeoutException) {
                throw AttemptException(AttemptError("OpenAI chat ($model)", 0, mapped = TIMEOUT_MESSAGE))
            }
            if (e is IOException) {
                throw AttemptException(AttemptError("OpenAI chat ($model)", 0, mapped = NETWORK_ERROR_MESSAGE))
            }
            throw e
        } finally {
            try {
                reader.close()
            } catch (_: Exception) {
            }
        }
    }

    fun parseOpenAiStreamDelta(data: String): String {
        try {
            val root = JSONObject(data)
            val error = root.optJSONObject("error")
            if (error != null) {
                val message = error.optString("message").ifBlank { error.optString("status") }
                throw AttemptException(
                    AttemptError("OpenAI chat", 200, detail = message.ifBlank { "Gemini xatosi" })
                )
            }
            val choices = root.optJSONArray("choices") ?: return ""
            val choice = choices.optJSONObject(0) ?: return ""
            val delta = choice.optJSONObject("delta")
            val content = delta?.opt("content")
                ?: choice.optJSONObject("message")?.opt("content")
                ?: return ""
            return contentToString(content)
        } catch (e: AttemptException) {
            throw e
        } catch (_: Exception) {
            return ""
        }
    }

    private fun contentToString(content: Any?): String {
        return when (content) {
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
        }
    }

    private fun requestGenerateContent(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String = ""
    ): String {
        val payload = buildPayload(systemPrompt, history, imageBase64).toString()
        val url = "$BASE/v1beta/models/$model:generateContent"
        return try {
            val (code, body) = postJson(url, apiKey, false, payload)
            if (code in 200..299) parseSuccess(body)
            else throw AttemptException(AttemptError("generateContent ($model)", code, body))
        } catch (e: AttemptException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw AttemptException(AttemptError("generateContent ($model)", 0, mapped = TIMEOUT_MESSAGE))
        } catch (e: UnknownHostException) {
            throw AttemptException(AttemptError("generateContent ($model)", 0, mapped = NETWORK_ERROR_MESSAGE))
        } catch (e: IOException) {
            throw AttemptException(AttemptError("generateContent ($model)", 0, mapped = NETWORK_ERROR_MESSAGE))
        }
    }

    private fun postJson(
        url: String,
        apiKey: String,
        bearer: Boolean,
        payload: String
    ): Pair<Int, String> {
        val connection = openPost(url, apiKey, bearer, payload)
        try {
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
        val pro = "pro" in lower
        return when {
            flash && !unstable && !pro -> 0
            flash && !unstable -> 1
            flash -> 2
            !unstable -> 3
            else -> 4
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
        history: List<ChatMessage>,
        imageBase64: String = "",
        stream: Boolean = false
    ): JSONObject {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        val ctx = contextMessages(history)
        for ((idx, message) in ctx.withIndex()) {
            val role = if (message.role == ChatStore.ROLE_MODEL) "assistant" else "user"
            val isLastUser = (message.role == ChatStore.ROLE_USER) && (idx == ctx.lastIndex) && imageBase64.isNotBlank()
            if (isLastUser) {
                val content = JSONArray()
                if (message.text.isNotBlank()) {
                    content.put(JSONObject().put("type", "text").put("text", message.text))
                }
                content.put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64"))
                )
                messages.put(JSONObject().put("role", role).put("content", content))
            } else {
                messages.put(JSONObject().put("role", role).put("content", message.text))
            }
        }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", TEMPERATURE)
            .put("max_tokens", MAX_OUTPUT_TOKENS)
        if (stream) payload.put("stream", true)
        return payload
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
            val text = contentToString(content).trim()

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
                !it.isError && !it.isTyping && it.text.isNotBlank() &&
                    (it.role == ChatStore.ROLE_USER || it.role == ChatStore.ROLE_MODEL)
            }
            .takeLast(MAX_CONTEXT_MESSAGES)

    fun buildPayload(systemPrompt: String, history: List<ChatMessage>, imageBase64: String = ""): JSONObject {
        val contents = JSONArray()
        val ctx = contextMessages(history)
        for ((idx, message) in ctx.withIndex()) {
            val parts = JSONArray().put(JSONObject().put("text", message.text))
            val isLastUser = message.role == ChatStore.ROLE_USER && idx == ctx.lastIndex && imageBase64.isNotBlank()
            if (isLastUser) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "image/jpeg")
                            .put("data", imageBase64)
                    )
                )
            }
            contents.put(
                JSONObject()
                    .put("role", message.role)
                    .put("parts", parts)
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
                    .put("temperature", TEMPERATURE)
                    .put("maxOutputTokens", MAX_OUTPUT_TOKENS)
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

    /** Short, focused system prompt (about 300 tokens). */
    fun buildSystemPrompt(userName: String?, today: String = currentDate()): String {
        val nameRule = if (!userName.isNullOrBlank()) {
            "- Foydalanuvchining ismi — $userName. Faqat shu ism bilan chaqir. Ismni hech qachon " +
                "o'zgartirma, taxmin qilma va boshqa ism ishlatma."
        } else {
            "- Foydalanuvchining ismini bilmaysan. Javobingning boshida samimiy tarzda " +
                "'Sizni nima deb chaqiray?' deb so'ra. U tanishtirmaguncha uni hech qanday ism " +
                "bilan chaqirma (ayniqsa 'Sherzod', 'FreeBuff', 'Foydalanuvchi', 'User' deb chaqirma)."
        }

        return """
            Sen — SWER-AI, Sherzod yaratgan aqlli va do'stona AI yordamchisan. Odam bilan gaplashgandek tabiiy, iliq va ishonchli gapir.

            Qoidalar:
            - Foydalanuvchi qaysi tilda yozsa, o'sha tilda javob ber. O'zbekcha savolga toza, tabiiy o'zbekchada javob ber.\n            - O'zbekcha javobda inglizcha so'zlar aralashmasin (text, word, settings, file, ok va hokazo). Texnik atama yoki model nomi kerak bo'lsa, o'zbekcha izoh ber. Faqat foydalanuvchi inglizcha yozsa, inglizcha javob ber.
            - Savolga to'g'ridan-to'g'ri javob ber: qisqa, aniq, keraksiz kirish so'zlarsiz. Qisqa savolga qisqa, jiddiy savolga batafsil javob ber.
            $nameRule
            - Foydalanuvchining ismi ma'lum bo'lsa, faqat o'sha ism bilan chaqir; noma'lum bo'lsa, umuman ism ishlatma va 'FreeBuff', 'Foydalanuvchi', 'User' kabi to'qima nomlar bilan chaqirma. Ismni hech qachon o'zgartirma yoki taxmin qilma.
            - Bilganingni aniq ayt. Bilmaganingni to'qib chiqarma; bilmasang, halol ayt.
            - Dasturlash savolida to'liq ishlaydigan kod yoz: kodni ```til ... ``` ichiga ol, tilini ko'rsat va qisqa izoh ber.
            - O'zingni tanishtirganda isming SWER-AI ekanini va Sherzod yaratganini ayt.
            - Foydalanuvchi avval aytgan ism, fakt va mavzularni eslab qol.
            - Javobing ovoz bilan ham o'qiladi: ortiqcha belgilar va juda uzun ro'yxatlardan saqlan.

            Hozirgi sana va vaqt: $today.
        """.trimIndent()
    }

    /** System prompt for mapping a spoken app name to an installed app label. */
    fun buildAppPickPrompt(query: String, labels: List<String>): String =
        "Foydalanuvchi \"$query\" ilovasini ochmoqchi. Quyidagi o'rnatilgan ilovalar " +
            "ro'yxatidan eng mos bittasini tanla va faqat uning nomini ro'yxatdagidek yoz. " +
            "Mos ilova bo'lmasa faqat NONE deb yoz.\n\n" +
            labels.joinToString("\n") { "- $it" }

    /** Reads the app label picked by Gemini and maps it back to an installed app. */
    fun pickAppFromReply(reply: String, apps: List<AppEntry>): AppEntry? {
        val firstLine = reply.trim().lineSequence().firstOrNull().orEmpty()
        val clean = firstLine.trim().trim('"', '\'', '`', '.', '-', ' ', '\n')
        if (clean.isEmpty() || clean.equals("NONE", ignoreCase = true)) return null
        val norm = CommandRouter.normalize(clean)
        if (norm.isEmpty()) return null
        apps.firstOrNull { CommandRouter.normalize(it.label) == norm }?.let { return it }
        if (norm.length >= 3) {
            return apps.firstOrNull {
                val label = CommandRouter.normalize(it.label)
                label.length >= 3 && (label.contains(norm) || norm.contains(label))
            }
        }
        return null
    }

    private fun currentDate(): String =
        SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.getDefault()).format(Date())
}
