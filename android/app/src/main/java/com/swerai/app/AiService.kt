package com.swerai.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

object AiService {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val TOTAL_BUDGET_MS = 45_000
    private const val USER_AGENT = "SWER-AI-Android/1.13"
    private const val TEMPERATURE = 0.7
    private const val MAX_OUTPUT_TOKENS = 900

    @Volatile
    var currentModel: String = ""
        private set

    fun defaultModel(provider: String): String = when (provider) {
        Prefs.PROVIDER_OPENAI -> "gpt-4o-mini"
        Prefs.PROVIDER_DEEPSEEK -> "deepseek-chat"
        Prefs.PROVIDER_CLAUDE -> "claude-3-5-sonnet-20241022"
        Prefs.PROVIDER_OPENROUTER -> "openrouter/free"
        Prefs.PROVIDER_GROQ -> "openai/gpt-oss-120b"
        else -> ""
    }

    private fun modelCandidates(provider: String, model: String): List<String> {
        val first = model.ifBlank { defaultModel(provider) }
        val backups: List<String> = when (provider) {
            Prefs.PROVIDER_GROQ -> listOf(
                "openai/gpt-oss-120b",
                "openai/gpt-oss-20b",
                "qwen/qwen3.8-27b"
            )
            Prefs.PROVIDER_OPENROUTER -> listOf(
                "openrouter/free",
                "z-ai/glm-5.3:free",
                "nvidia/nemotron-3.5-super-vl:free",
                "google/gemma-4-31b-it:free"
            )
            else -> emptyList()
        }
        return (listOf(first) + backups)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun isModelProblem(e: GeminiException): Boolean {
        val msg = e.message.orEmpty()
        if (!msg.startsWith("HTTP 404") && !msg.startsWith("HTTP 400")) return false
        val lower = msg.lowercase()
        return "model" in lower && (
            "does not exist" in lower ||
                "not found" in lower ||
                "model_not_found" in lower ||
                "invalid_model" in lower ||
                "not a valid model" in lower ||
                "no endpoints found" in lower ||
                "no allowed providers" in lower
            )
    }

    fun generate(
        provider: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String = "",
        onDelta: ((String) -> Unit)? = null
    ): String {
        if (apiKey.isBlank()) throw GeminiException(missingKeyMessage(provider))
        val startedAt = System.currentTimeMillis()
        val deadline = startedAt + TOTAL_BUDGET_MS
        val candidates = if (provider == Prefs.PROVIDER_CLAUDE) {
            listOf(model.ifBlank { defaultModel(provider) })
        } else {
            modelCandidates(provider, model)
        }
        var lastError: GeminiException? = null
        for ((index, candidate) in candidates.withIndex()) {
            currentModel = candidate
            try {
                return when (provider) {
                    Prefs.PROVIDER_CLAUDE -> claudeGenerate(
                        apiKey, candidate, systemPrompt, history, imageBase64, deadline
                    )
                    else -> openAiCompatibleGenerate(
                        provider, apiKey, candidate, systemPrompt, history,
                        if (supportsVision(provider)) imageBase64 else "", onDelta, deadline
                    )
                }
            } catch (e: GeminiException) {
                lastError = e
                if (index == candidates.lastIndex || !isModelProblem(e)) throw e
            }
        }
        throw lastError ?: GeminiException(GeminiClient.BAD_RESPONSE_MESSAGE)
    }

    private fun baseUrl(provider: String): String = when (provider) {
        Prefs.PROVIDER_OPENAI -> "https://api.openai.com"
        Prefs.PROVIDER_DEEPSEEK -> "https://api.deepseek.com"
        Prefs.PROVIDER_OPENROUTER -> "https://openrouter.ai/api"
        Prefs.PROVIDER_GROQ -> "https://api.groq.com/openai"
        else -> "https://api.openai.com"
    }

    private fun missingKeyMessage(provider: String): String = when (provider) {
        Prefs.PROVIDER_OPENAI -> "OpenAI API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
        Prefs.PROVIDER_DEEPSEEK -> "DeepSeek API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
        Prefs.PROVIDER_CLAUDE -> "Claude API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
        Prefs.PROVIDER_OPENROUTER -> "OpenRouter API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
        Prefs.PROVIDER_GROQ -> "Groq API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
        else -> GeminiClient.MISSING_KEY_MESSAGE
    }

    private fun openAiCompatibleGenerate(
        provider: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String,
        onDelta: ((String) -> Unit)?,
        deadline: Long
    ): String {
        val stream = onDelta != null
        val payload = buildOpenAiPayload(model, systemPrompt, history, imageBase64, stream).toString()
        val url = baseUrl(provider) + "/v1/chat/completions"
        val connection = openPost(url, apiKey, true, payload, provider)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw GeminiException("HTTP $code: ${body.take(200)}")
            }
            val reader = connection.inputStream.bufferedReader(Charsets.UTF_8)
            return if (onDelta == null) {
                val body = reader.use { it.readText() }
                parseOpenAiSuccess(body)
            } else {
                readStream(reader, onDelta, model, deadline)
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
        } catch (e: UnknownHostException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } catch (e: IOException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } finally {
            connection.disconnect()
        }
    }

    private fun readStream(
        reader: BufferedReader,
        onDelta: (String) -> Unit,
        model: String,
        deadline: Long
    ): String {
        val builder = StringBuilder()
        var line: String? = reader.readLine()
        var sentAny = false
        var lastPartial = ""
        try {
            while (line != null && System.currentTimeMillis() <= deadline) {
                val trimmed = line.trim()
                if (trimmed.startsWith("data:")) {
                    val data = trimmed.removePrefix("data:").trim()
                    if (data.isNotEmpty() && data != "[DONE]") {
                        val delta = parseDelta(data)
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
            if (System.currentTimeMillis() > deadline) {
                throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
            }
            val reply = builder.toString().trim()
            if (reply.isEmpty()) throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            return reply
        } catch (e: Exception) {
            val partial = lastPartial.trim()
            if (sentAny && partial.isNotEmpty()) return partial
            if (e is GeminiException) throw e
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } finally {
            try { reader.close() } catch (_: Exception) { }
        }
    }

    private fun parseDelta(data: String): String {
        return try {
            val root = JSONObject(data)
            val choices = root.optJSONArray("choices") ?: return ""
            val choice = choices.optJSONObject(0) ?: return ""
            val delta = choice.optJSONObject("delta")
            val content = delta?.opt("content") ?: choice.optJSONObject("message")?.opt("content") ?: return ""
            contentToString(content)
        } catch (_: Exception) {
            ""
        }
    }

    private fun contentToString(content: Any?): String = when (content) {
        is String -> content
        is JSONArray -> {
            val b = StringBuilder()
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                val chunk = part.optString("text", "")
                if (chunk.isNotEmpty()) b.append(chunk)
            }
            b.toString()
        }
        else -> ""
    }

    private fun parseOpenAiSuccess(body: String): String {
        try {
            val root = JSONObject(body)
            val choices = root.optJSONArray("choices")
            if (choices == null || choices.length() == 0) throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            val choice = choices.optJSONObject(0) ?: throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            val content = choice.optJSONObject("message")?.opt("content")
            val text = contentToString(content).trim()
            if (text.isEmpty()) throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            return text
        } catch (e: GeminiException) {
            throw e
        } catch (_: Exception) {
            throw GeminiException(GeminiClient.BAD_RESPONSE_MESSAGE)
        }
    }

    private fun buildOpenAiPayload(
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String,
        stream: Boolean
    ): JSONObject {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))
        val ctx = history.filter { !it.isError && !it.isTyping && it.text.isNotBlank() }.takeLast(10)
        for ((idx, message) in ctx.withIndex()) {
            val role = if (message.role == ChatStore.ROLE_MODEL) "assistant" else "user"
            val isLastUser = message.role == ChatStore.ROLE_USER && idx == ctx.lastIndex && imageBase64.isNotBlank()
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

    private fun claudeGenerate(
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<ChatMessage>,
        imageBase64: String,
        deadline: Long
    ): String {
        val messages = JSONArray()
        val ctx = history.filter { !it.isError && !it.isTyping && it.text.isNotBlank() }.takeLast(10)
        for ((idx, message) in ctx.withIndex()) {
            val role = if (message.role == ChatStore.ROLE_MODEL) "assistant" else "user"
            val content = JSONArray()
            if (message.text.isNotBlank()) {
                content.put(JSONObject().put("type", "text").put("text", message.text))
            }
            val isLastUser = message.role == ChatStore.ROLE_USER && idx == ctx.lastIndex && imageBase64.isNotBlank()
            if (isLastUser) {
                content.put(
                    JSONObject().put("type", "image")
                        .put("source", JSONObject()
                            .put("type", "base64")
                            .put("media_type", "image/jpeg")
                            .put("data", imageBase64))
                )
            }
            if (content.length() == 0) content.put(JSONObject().put("type", "text").put("text", " "))
            messages.put(JSONObject().put("role", role).put("content", content))
        }
        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", MAX_OUTPUT_TOKENS)
            .put("system", systemPrompt)
            .put("messages", messages)
            .toString()
        val url = "https://api.anthropic.com/v1/messages"
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", "2023-06-01")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw GeminiException("HTTP $code: ${body.take(200)}")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseClaudeSuccess(body)
        } catch (e: GeminiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
        } catch (e: UnknownHostException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } catch (e: IOException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseClaudeSuccess(body: String): String {
        try {
            val root = JSONObject(body)
            val content = root.optJSONArray("content") ?: throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            val b = StringBuilder()
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") b.append(part.optString("text"))
            }
            val text = b.toString().trim()
            if (text.isEmpty()) throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            return text
        } catch (e: GeminiException) {
            throw e
        } catch (_: Exception) {
            throw GeminiException(GeminiClient.BAD_RESPONSE_MESSAGE)
        }
    }

    private fun supportsVision(provider: String): Boolean = when (provider) {
        Prefs.PROVIDER_OPENAI, Prefs.PROVIDER_OPENROUTER, Prefs.PROVIDER_CLAUDE -> true
        else -> false
    }

    private fun openPost(url: String, apiKey: String, bearer: Boolean, payload: String, provider: String = ""): HttpURLConnection {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (bearer) setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("User-Agent", USER_AGENT)
            if (provider == Prefs.PROVIDER_OPENROUTER) {
                setRequestProperty("HTTP-Referer", "https://swer-ai.app")
                setRequestProperty("X-Title", "SWER-AI")
            }
        }
        connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        return connection
    }
}
