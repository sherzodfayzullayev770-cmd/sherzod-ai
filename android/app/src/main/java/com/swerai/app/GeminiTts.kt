package com.swerai.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

/**
 * Natural voice through Gemini TTS.
 *
 * The TTS model is not hardcoded: every time the model is unknown, the app asks
 * the key's model list (ListModels) for speech/audio models and tries the best
 * one first. If a model answers 404/400, the next model is tried. The working
 * model is remembered. The reply audio can be WAV (with a RIFF header) or raw
 * PCM (24 kHz, mono, 16-bit); both are decoded to 16-bit mono PCM and played
 * with AudioTrack.
 */
object GeminiTts {
    private const val BASE = "https://generativelanguage.googleapis.com"
    private const val MODELS_PATH = "/v1beta/models"
    private const val OPENAI_MODELS_PATH = "/v1beta/openai/models"
    private const val USER_AGENT = "SWER-AI-Android/1.6"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_TEXT_CHARS = 3500
    private const val DEFAULT_SAMPLE_RATE = 24_000
    private const val MAX_MODEL_ATTEMPTS = 8
    private const val QUOTA_COOLDOWN_MS = 5 * 60 * 1000L

    const val DEFAULT_VOICE = "Kore"
    const val TTS_QUOTA_MESSAGE = "Gemini TTS kvotasi tugadi, telefon ovozi ishlatilmoqda"
    val VOICES = listOf("Kore", "Puck", "Charon", "Aoede")

    data class TtsAudio(
        val pcm: ByteArray,
        val sampleRate: Int,
        val channels: Int = 1,
        val bitsPerSample: Int = 16
    )

    data class TtsResult(val audio: TtsAudio, val model: String, val voice: String)

    data class ModelInfo(
        val id: String,
        val methods: List<String> = emptyList(),
        val description: String = ""
    )

    private class TtsAttemptException(
        val describe: String,
        val fatal: Boolean,
        val code: Int = 0
    ) : Exception(describe)

    @Volatile
    private var cachedKey: String = ""

    @Volatile
    private var cachedModels: List<String> = emptyList()

    @Volatile
    private var preferBearer: Boolean = false

    // TTS models that answered HTTP 429 (quota) are skipped for a few minutes
    // so every reply does not wait on the same quota error again.
    @Volatile
    private var quotaKey: String = ""
    private val quotaUntil = mutableMapOf<String, Long>()

    @Synchronized
    internal fun isCoolingDown(model: String, apiKey: String): Boolean {
        if (apiKey != quotaKey) {
            quotaKey = apiKey
            quotaUntil.clear()
            return false
        }
        val until = quotaUntil[model.lowercase(Locale.ROOT)] ?: return false
        return System.currentTimeMillis() < until
    }

    @Synchronized
    internal fun markQuota(model: String, apiKey: String) {
        if (apiKey != quotaKey) {
            quotaKey = apiKey
            quotaUntil.clear()
        }
        quotaUntil[model.lowercase(Locale.ROOT)] = System.currentTimeMillis() + QUOTA_COOLDOWN_MS
    }

    @Synchronized
    internal fun clearQuota(model: String, apiKey: String) {
        if (apiKey == quotaKey) quotaUntil.remove(model.lowercase(Locale.ROOT))
    }

    fun normalizeVoice(voice: String): String {
        val trimmed = voice.trim()
        if (trimmed.isEmpty()) return DEFAULT_VOICE
        return VOICES.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    fun voiceLabel(voice: String): String = when (normalizeVoice(voice)) {
        "Kore" -> "Kore (standart)"
        else -> normalizeVoice(voice)
    }

    fun speechPrompt(text: String): String {
        val clipped = text.trim().let {
            if (it.length > MAX_TEXT_CHARS) it.take(MAX_TEXT_CHARS) + "..." else it
        }
        return "Read the following text aloud in a warm, natural, friendly human voice. " +
            "Speak in Uzbek with a calm, pleasant tone and clear pronunciation. " +
            "Do not add any extra words. Text:\n$clipped"
    }

    fun buildPayload(text: String, voice: String = DEFAULT_VOICE): JSONObject =
        buildPayloadForPrompt(speechPrompt(text), normalizeVoice(voice), alternate = false)

    /**
     * Builds the generateContent request. [alternate] sends the voice as
     * `speechConfig.voiceConfig.voice` (used only when the standard
     * `prebuiltVoiceConfig.voiceName` form is rejected with HTTP 400).
     */
    fun buildPayloadForPrompt(
        promptText: String,
        voice: String,
        alternate: Boolean = false
    ): JSONObject {
        val contents = JSONArray().put(
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", promptText))
            )
        )
        val voiceConfig = if (alternate) {
            JSONObject().put("voice", voice)
        } else {
            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
        }
        val speechConfig = JSONObject().put("voiceConfig", voiceConfig)
        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", speechConfig)
        return JSONObject()
            .put("contents", contents)
            .put("generationConfig", generationConfig)
    }

    fun parseSampleRate(mimeType: String): Int {
        val match = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE).find(mimeType)
            ?: return DEFAULT_SAMPLE_RATE
        return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE
    }

    /** Returns the Base64 audio data and its MIME type from a TTS response. */
    fun parseAudioResponse(body: String): Pair<String, String>? {
        try {
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates") ?: return null
            for (c in 0 until candidates.length()) {
                val candidate = candidates.optJSONObject(c) ?: continue
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val inline = part.optJSONObject("inlineData")
                        ?: part.optJSONObject("inline_data")
                        ?: continue
                    val data = inline.optString("data")
                    if (data.isBlank()) continue
                    val mime = inline.optString("mimeType").ifBlank { inline.optString("mime_type") }
                    return data to mime
                }
            }
        } catch (_: Exception) {
            return null
        }
        return null
    }

    /** Returns the Base64 PCM data and its sample rate from a TTS response. */
    fun parsePcmBase64(body: String): Pair<String, Int>? {
        val parsed = parseAudioResponse(body) ?: return null
        return parsed.first to parseSampleRate(parsed.second)
    }

    // ----- Model discovery -------------------------------------------------

    /** Lists models from Gemini ListModels (with metadata), falling back to the OpenAI model list. */
    fun listModels(apiKey: String): List<ModelInfo> {
        val errors = mutableListOf<String>()
        var networkFailed = false
        val geminiAttempts = if (preferBearer) listOf(true, false) else listOf(false, true)
        for (bearer in geminiAttempts) {
            try {
                val (code, body) = getJson("$BASE$MODELS_PATH?pageSize=1000", apiKey, bearer)
                if (code in 200..299) {
                    val models = parseModels(body)
                    if (models.isNotEmpty()) {
                        preferBearer = bearer
                        return models
                    }
                    errors += "ListModels: bo'sh ro'yxat"
                } else {
                    errors += "ListModels: HTTP $code — ${shortError(body)}"
                    if (code != 401 && code != 403) {
                        networkFailed = code >= 500
                        break
                    }
                }
            } catch (e: SocketTimeoutException) {
                errors += "ListModels: javob juda uzoq keldi"
                networkFailed = true
                break
            } catch (e: UnknownHostException) {
                errors += "ListModels: Internet yo'q"
                networkFailed = true
                break
            } catch (e: IOException) {
                errors += "ListModels: Internet yo'q"
                networkFailed = true
                break
            }
        }
        if (!networkFailed) {
            try {
                val (code, body) = getJson("$BASE$OPENAI_MODELS_PATH", apiKey, true)
                if (code in 200..299) {
                    val models = parseModels(body)
                    if (models.isNotEmpty()) return models
                    errors += "OpenAI /models: bo'sh ro'yxat"
                } else {
                    errors += "OpenAI /models: HTTP $code — ${shortError(body)}"
                }
            } catch (e: SocketTimeoutException) {
                errors += "OpenAI /models: javob juda uzoq keldi"
            } catch (e: IOException) {
                errors += "OpenAI /models: Internet yo'q"
            }
        }
        val reason = errors.distinct().take(2).joinToString("; ").ifBlank { "noma'lum xato" }
        throw GeminiException("TTS modellari ro'yxatini olib bo'lmadi. Sabab: $reason")
    }

    /** Parses both Gemini ListModels (`models`) and OpenAI (`data`) responses. */
    fun parseModels(body: String): List<ModelInfo> {
        try {
            val root = JSONObject(body)
            val result = mutableListOf<ModelInfo>()
            val models = root.optJSONArray("models")
            if (models != null) {
                for (i in 0 until models.length()) {
                    val item = models.optJSONObject(i) ?: continue
                    val id = item.optString("name").trim().removePrefix("models/")
                    if (id.isBlank()) continue
                    val methods = mutableListOf<String>()
                    val methodsArray = item.optJSONArray("supportedGenerationMethods")
                    if (methodsArray != null) {
                        for (m in 0 until methodsArray.length()) {
                            val method = methodsArray.optString(m)
                            if (method.isNotBlank()) methods.add(method)
                        }
                    }
                    val outModalities = mutableListOf<String>()
                    val outputArray = item.optJSONArray("outputModalities")
                    if (outputArray != null) {
                        for (m in 0 until outputArray.length()) {
                            val modality = outputArray.optString(m)
                            if (modality.isNotBlank()) outModalities.add(modality)
                        }
                    }
                    val description = item.optString("description")
                    result.add(
                        ModelInfo(
                            id = id,
                            methods = methods,
                            description = (description + " " + outModalities.joinToString(" ")).trim()
                        )
                    )
                }
            }
            val data = root.optJSONArray("data")
            if (data != null) {
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val id = item.optString("id").trim().removePrefix("models/")
                    if (id.isNotBlank()) result.add(ModelInfo(id = id))
                }
            }
            return result.distinctBy { it.id }
        } catch (_: Exception) {
            return emptyList()
        }
    }

    /**
     * Picks speech (TTS) models in the order they should be tried.
     * Speech models with "tts" in the name come first (stable before preview,
     * non-lite before lite, newer version first), then other audio-only models.
     * Chat, image, embedding and Live models are ignored.
     */
    fun pickTtsModels(models: List<ModelInfo>): List<String> {
        val candidates = mutableListOf<ModelInfo>()
        for (model in models) {
            val id = model.id.trim().removePrefix("models/")
            if (id.isBlank()) continue
            val lower = id.lowercase(Locale.ROOT)
            if ("gemini" !in lower) continue
            if (model.methods.isNotEmpty() &&
                model.methods.none { it.equals("generateContent", ignoreCase = true) }
            ) {
                continue
            }
            val combined = "$lower ${model.description.lowercase(Locale.ROOT)}"
            val isTts = "tts" in lower || "text-to-speech" in combined
            val isAudio = ("audio" in lower || "speech" in lower) &&
                notAudioModel(lower)
            if (!isTts && !isAudio) continue
            candidates.add(ModelInfo(id = id, methods = model.methods, description = model.description))
        }
        return candidates
            .distinctBy { it.id.lowercase(Locale.ROOT) }
            .sortedWith(
                compareBy<ModelInfo> { ttsRank(it) }
                    .thenByDescending { versionScore(it.id) }
                    .thenBy { it.id }
            )
            .map { it.id }
    }

    private fun notAudioModel(lower: String): Boolean {
        val excluded = listOf(
            "live", "dialog", "realtime", "real-time", "native-audio",
            "image", "embedding", "embed", "veo", "imagen", "lyria", "robotics"
        )
        return excluded.none { it in lower }
    }

    private fun ttsRank(model: ModelInfo): Int {
        val lower = model.id.lowercase(Locale.ROOT)
        val isTts = "tts" in lower
        if (!isTts) return 4
        val preview = isPreview(lower)
        val lite = "-lite" in lower
        return when {
            !preview && !lite -> 0
            !preview && lite -> 1
            preview && !lite -> 2
            else -> 3
        }
    }

    private fun isPreview(lower: String): Boolean =
        "preview" in lower || "experimental" in lower ||
            Regex("-exp(?:[-\\d]|$)").containsMatchIn(lower)

    private fun versionScore(id: String): Int {
        val match = Regex("gemini-(\\d+)(?:\\.(\\d+))?", RegexOption.IGNORE_CASE).find(id)
            ?: return 0
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        return major * 100 + minor
    }

    private fun discoverModels(apiKey: String): List<String> {
        val models = listModels(apiKey)
        val picked = pickTtsModels(models)
        if (picked.isEmpty()) {
            val names = models.map { it.id }.take(10).joinToString(", ").ifBlank { "ro'yxat bo'sh" }
            throw GeminiException("Kalitga mos Gemini TTS modeli topilmadi. Mavjud modellar: $names")
        }
        return picked
    }

    private fun rememberModel(apiKey: String, model: String) {
        if (apiKey == cachedKey) {
            cachedModels = listOf(model) + cachedModels.filter { !it.equals(model, ignoreCase = true) }
        } else {
            cachedKey = apiKey
            cachedModels = listOf(model)
        }
    }

    // ----- Synthesis -------------------------------------------------------

    /**
     * Synthesizes speech and returns the decoded audio with the model and voice
     * that worked. The saved/remembered model is tried first; if it fails with
     * 404/400/429, the other TTS models from ListModels are tried. Models that
     * answered 429 are skipped for a few minutes. The failure message contains
     * the model, HTTP status code and API message.
     */
    fun synthesize(
        apiKey: String,
        text: String,
        voice: String = DEFAULT_VOICE,
        preferredModel: String = ""
    ): TtsResult {
        if (text.isBlank()) throw GeminiException("O'qishga matn yo'q")
        if (apiKey.isBlank()) throw GeminiException("Gemini API kaliti kiritilmagan")
        val useVoice = normalizeVoice(voice)
        val promptText = speechPrompt(text)

        val preferred = preferredModel.trim().removePrefix("models/")
        val candidates = mutableListOf<String>()
        if (preferred.isNotEmpty()) candidates.add(preferred)
        if (apiKey == cachedKey) {
            for (m in cachedModels) if (candidates.none { it.equals(m, ignoreCase = true) }) candidates.add(m)
        }

        var listed = false
        var freshList = false
        var discoveryError: String? = null
        val tried = mutableSetOf<String>()
        val errors = mutableListOf<String>()

        fun ensureListed() {
            if (listed) return
            listed = true
            try {
                val found = discoverModels(apiKey)
                cachedKey = apiKey
                cachedModels = found
                freshList = true
                for (m in found) {
                    if (candidates.none { it.equals(m, ignoreCase = true) }) candidates.add(m)
                }
            } catch (e: GeminiException) {
                discoveryError = e.message
            }
        }

        if (candidates.isEmpty()) ensureListed()
        if (candidates.isEmpty()) {
            throw GeminiException(discoveryError ?: "Gemini TTS modeli topilmadi")
        }

        var index = 0
        var attempts = 0
        var refreshed = false
        var cooledSkips = 0
        var quotaHit = false
        while (index < candidates.size && attempts < MAX_MODEL_ATTEMPTS) {
            val model = candidates[index++]
            val key = model.lowercase(Locale.ROOT)
            if (!tried.add(key)) continue
            if (isCoolingDown(model, apiKey)) {
                cooledSkips++
                continue
            }
            attempts++
            try {
                val audio = synthesizeWithModel(apiKey, model, promptText, useVoice)
                rememberModel(apiKey, model)
                clearQuota(model, apiKey)
                return TtsResult(audio, model, useVoice)
            } catch (e: TtsAttemptException) {
                errors += e.describe
                if (e.code == 429) {
                    // Quota is per model: try the next TTS model right away.
                    markQuota(model, apiKey)
                    quotaHit = true
                }
                if (e.fatal) break
                if (!listed) ensureListed()
                if (index >= candidates.size && listed && !freshList && !refreshed) {
                    refreshed = true
                    try {
                        val found = discoverModels(apiKey)
                        cachedKey = apiKey
                        cachedModels = found
                        for (m in found) {
                            if (candidates.none { it.equals(m, ignoreCase = true) }) candidates.add(m)
                        }
                    } catch (_: GeminiException) {
                        // Keep the error from the attempted models.
                    }
                }
            }
        }

        if (quotaHit || (attempts == 0 && cooledSkips > 0)) {
            throw GeminiException(TTS_QUOTA_MESSAGE)
        }
        if (errors.isNotEmpty()) {
            val suffix = if (errors.size > 1) " (${errors.size} model sinandi)" else ""
            throw GeminiException("Gemini TTS ishlamadi$suffix. ${errors.last()}")
        }
        throw GeminiException(discoveryError ?: "Gemini TTS modeli topilmadi")
    }

    private fun synthesizeWithModel(
        apiKey: String,
        model: String,
        promptText: String,
        voice: String
    ): TtsAudio {
        val url = "$BASE$MODELS_PATH/$model:generateContent"
        val standardPayload = buildPayloadForPrompt(promptText, voice, alternate = false).toString()
        val alternatePayload = buildPayloadForPrompt(promptText, voice, alternate = true).toString()

        var payload = standardPayload
        var formatRetried = false
        var authRetried = false
        var lastCode = 0
        var lastReason = "javob yo'q"

        while (true) {
            val bearer = if (authRetried) !preferBearer else preferBearer
            val code: Int
            val body: String
            try {
                val result = postJson(url, apiKey, bearer, payload)
                code = result.first
                body = result.second
            } catch (e: SocketTimeoutException) {
                throw TtsAttemptException("$model: javob juda uzoq keldi (timeout)", fatal = true)
            } catch (e: UnknownHostException) {
                throw TtsAttemptException("$model: Internet yo'q", fatal = true)
            } catch (e: IOException) {
                throw TtsAttemptException("$model: Internet yo'q", fatal = true)
            }

            if (code in 200..299) {
                preferBearer = bearer
                val parsed = parseAudioResponse(body)
                    ?: throw TtsAttemptException(
                        "$model: HTTP $code — javobda audio yo'q (bo'sh javob)",
                        fatal = false
                    )
                val audio = try {
                    decodeAudio(parsed.first, parsed.second)
                } catch (e: GeminiException) {
                    throw TtsAttemptException(
                        "$model: HTTP $code — ${e.message ?: "audio formati noto'g'ri"}",
                        fatal = false
                    )
                }
                return audio
            }

            lastCode = code
            lastReason = "HTTP $code — ${shortError(body)}"

            // Some keys only accept Authorization: Bearer. Retry once on 401/403.
            if ((code == 401 || code == 403) && !authRetried) {
                authRetried = true
                continue
            }
            // Unknown name/format of speechConfig: try the alternate voice field once.
            if (code == 400 && !formatRetried) {
                formatRetried = true
                payload = if (payload == standardPayload) alternatePayload else standardPayload
                continue
            }
            break
        }

        // Only 401/403 (key) stop the loop here. 400/404 (model or payload),
        // 429 (quota) and server errors move on to the next TTS model.
        val fatal = lastCode == 401 || lastCode == 403
        throw TtsAttemptException("$model: $lastReason", fatal = fatal, code = lastCode)
    }

    private fun shortError(body: String): String {
        if (body.isBlank()) return "javob bo'sh"
        val (message, status) = GeminiClient.extractError(body)
        val text = message.ifBlank { status }.ifBlank { body.take(200) }
        val clean = text.replace(Regex("\\s+"), " ").trim()
        return if (clean.length > 200) clean.take(200) + "..." else clean.ifBlank { "xato" }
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

    // ----- Audio decoding --------------------------------------------------

    private fun decodeBase64(data: String): ByteArray {
        val clean = data.trim()
        val bytes: ByteArray? = try {
            Base64.decode(clean, Base64.DEFAULT)
        } catch (_: Exception) {
            null
        }
        if (bytes != null && bytes.isNotEmpty()) return bytes
        val urlSafe: ByteArray? = try {
            Base64.decode(clean, Base64.URL_SAFE)
        } catch (_: Exception) {
            null
        }
        if (urlSafe != null && urlSafe.isNotEmpty()) return urlSafe
        throw GeminiException("Gemini ovozi noto'g'ri formatda (base64)")
    }

    fun decodeAudio(base64: String, mimeType: String): TtsAudio {
        val bytes = decodeBase64(base64)
        if (bytes.isEmpty()) throw GeminiException("Gemini ovozi bo'sh javob qaytardi")
        return decodeAudioBytes(bytes, mimeType)
    }

    /** Decodes WAV (RIFF) or raw PCM/μ-law/A-law bytes to 16-bit mono PCM. */
    fun decodeAudioBytes(bytes: ByteArray, mimeType: String): TtsAudio {
        if (bytes.isEmpty()) throw GeminiException("Gemini ovozi bo'sh javob qaytardi")
        if (bytes.size >= 12 && matchAscii(bytes, 0, "RIFF") && matchAscii(bytes, 8, "WAVE")) {
            return decodeWav(bytes)
        }
        val lowerMime = mimeType.lowercase(Locale.ROOT)
        return when {
            "mulaw" in lowerMime || "mu-law" in lowerMime || "ulaw" in lowerMime ->
                TtsAudio(mulawToPcm16(bytes), 8000)
            "alaw" in lowerMime || "a-law" in lowerMime ->
                TtsAudio(alawToPcm16(bytes), 8000)
            else -> TtsAudio(pcm16(bytes), parseSampleRate(mimeType).coerceIn(8000, 48000))
        }
    }

    fun decodeWav(bytes: ByteArray): TtsAudio {
        var pos = 12
        var audioFormat = 1
        var channels = 1
        var rate = DEFAULT_SAMPLE_RATE
        var bits = 16
        var dataOffset = -1
        var dataSize = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = leInt(bytes, pos + 4)
            val body = pos + 8
            if (size < 0) break
            if (id == "fmt " && body + 16 <= bytes.size) {
                audioFormat = leShort(bytes, body)
                channels = leShort(bytes, body + 2).coerceAtLeast(1)
                rate = leInt(bytes, body + 4).let { if (it in 8000..48000) it else DEFAULT_SAMPLE_RATE }
                bits = leShort(bytes, body + 14)
            } else if (id == "data") {
                dataOffset = body
                dataSize = if (size > 0 && body + size <= bytes.size) size else bytes.size - body
                break
            }
            pos = body + size + (size and 1)
        }
        if (dataOffset < 0 || dataSize <= 0) {
            throw GeminiException("Gemini audio fayli buzilgan (WAV ma'lumoti yo'q)")
        }
        val data = bytes.copyOfRange(dataOffset, dataOffset + dataSize)
        val pcm = when {
            audioFormat == 7 -> mulawToPcm16(data)
            audioFormat == 6 -> alawToPcm16(data)
            audioFormat == 3 && bits == 32 -> float32ToPcm16(data)
            bits == 8 -> unsigned8ToPcm16(data)
            bits == 16 -> pcm16(data)
            else -> throw GeminiException("Gemini audiosi qo'llab-quvvatlanmaydi (WAV format $audioFormat, $bits-bit)")
        }
        return TtsAudio(downmixToMono(pcm, channels), rate)
    }

    private fun matchAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > bytes.size) return false
        for (i in text.indices) {
            if (bytes[offset + i].toInt().toChar() != text[i]) return false
        }
        return true
    }

    private fun leShort(bytes: ByteArray, offset: Int): Int {
        val lo = bytes[offset].toInt() and 0xFF
        val hi = bytes[offset + 1].toInt() and 0xFF
        return lo or (hi shl 8)
    }

    private fun leInt(bytes: ByteArray, offset: Int): Int {
        val b0 = bytes[offset].toInt() and 0xFF
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun putShortLe(out: ByteArray, offset: Int, value: Int) {
        out[offset] = (value and 0xFF).toByte()
        out[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun pcm16(bytes: ByteArray): ByteArray {
        val size = bytes.size and 1.inv()
        return if (size == bytes.size) bytes else bytes.copyOf(size)
    }

    private fun unsigned8ToPcm16(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = ((bytes[i].toInt() and 0xFF) - 128) shl 8
            putShortLe(out, i * 2, v)
        }
        return out
    }

    private fun float32ToPcm16(bytes: ByteArray): ByteArray {
        val frames = bytes.size / 4
        val out = ByteArray(frames * 2)
        for (i in 0 until frames) {
            val raw = leInt(bytes, i * 4)
            val f = Float.fromBits(raw)
            val clamped = f.coerceIn(-1f, 1f)
            val s = (clamped * 32767f).toInt()
            putShortLe(out, i * 2, s)
        }
        return out
    }

    private fun mulawToPcm16(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size * 2)
        for (i in bytes.indices) {
            val u = bytes[i].toInt() and 0xFF
            val sign = u and 0x80
            val exponent = (u shr 4) and 0x07
            val mantissa = u and 0x0F
            var sample = ((mantissa shl 3) + 0x84) shl exponent
            sample -= 0x84
            if (sign != 0) sample = -sample
            putShortLe(out, i * 2, sample.coerceIn(-32768, 32767))
        }
        return out
    }

    private fun alawToPcm16(bytes: ByteArray): ByteArray {
        val out = ByteArray(bytes.size * 2)
        for (i in bytes.indices) {
            var a = (bytes[i].toInt() and 0xFF) xor 0x55
            val sign = a and 0x80
            a = a and 0x7F
            val exponent = (a shr 4) and 0x07
            val mantissa = a and 0x0F
            var sample = if (exponent == 0) (mantissa shl 4) + 8 else ((mantissa shl 4) + 0x108) shl (exponent - 1)
            if (sign == 0) sample = -sample
            putShortLe(out, i * 2, sample.coerceIn(-32768, 32767))
        }
        return out
    }

    private fun downmixToMono(samples: ByteArray, channels: Int): ByteArray {
        if (channels <= 1) return samples
        val frameBytes = 2 * channels
        val frames = samples.size / frameBytes
        if (frames <= 0) return ByteArray(0)
        val out = ByteArray(frames * 2)
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) {
                val i = f * frameBytes + c * 2
                val lo = samples[i].toInt() and 0xFF
                val hi = samples[i + 1].toInt() shl 8
                sum += (lo or hi).toShort().toInt()
            }
            putShortLe(out, f * 2, (sum / channels).coerceIn(-32768, 32767))
        }
        return out
    }

    // ----- Playback --------------------------------------------------------

    /** Plays 16-bit mono PCM audio on the calling thread. Stops early when isCancelled() is true. */
    fun play(audio: TtsAudio, isCancelled: () -> Boolean) {
        val rate = audio.sampleRate.coerceIn(8000, 48000)
        val pcm = pcm16(audio.pcm)
        if (pcm.isEmpty()) return
        val minBuffer = AudioTrack.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBuffer, 8192)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.setVolume(1f)
            track.play()
            var offset = 0
            val chunk = 4096
            while (offset < pcm.size && !isCancelled()) {
                val count = minOf(chunk, pcm.size - offset)
                val written = track.write(pcm, offset, count)
                if (written <= 0) break
                offset += written
            }
            if (!isCancelled()) {
                val totalFrames = pcm.size / 2
                val deadline = System.currentTimeMillis() + totalFrames * 1000L / rate + 3000
                while (!isCancelled() &&
                    track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                    track.playbackHeadPosition < totalFrames &&
                    System.currentTimeMillis() < deadline
                ) {
                    try {
                        Thread.sleep(50)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        } finally {
            try {
                track.stop()
            } catch (_: Exception) {
                // Ignore stop errors.
            }
            try {
                track.release()
            } catch (_: Exception) {
                // Ignore release errors.
            }
        }
    }
}
