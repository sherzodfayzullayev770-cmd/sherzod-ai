package com.swerai.app

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale

object GeminiTts {
    private const val TTS_BASE = "https://generativelanguage.googleapis.com"
    private const val TTS_USER_AGENT = "SWER-AI-Android/1.13"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val TTS_TOTAL_BUDGET_MS = 45_000
    private const val LOG_TAG = "SWER-AI"

    const val TTS_QUOTA_MESSAGE =
        "Gemini TTS limiti tugadi. Sozlamalardan telefon ovozini tanlasangiz ishlaydi."

    val DEFAULT_VOICE = "Charon"
    private val DEFAULT_MODEL = "gemini-2.5-flash-preview-tts"
    private val FALLBACK_MODELS = listOf(
        "gemini-2.5-flash-preview-tts",
        "gemini-2.5-flash-tts",
        "gemini-2.5-pro-preview-tts",
        "gemini-2.5-pro-tts"
    )
    private val FALLBACK_VOICES = listOf(
        DEFAULT_VOICE,
        "Puck",
        "Kore",
        "Fenrir",
        "Aoede"
    )

    data class TtsResult(val audio: ByteArray, val model: String)

    @Volatile
    private var cachedTtsModels: List<String>? = null

    fun normalizeVoice(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) DEFAULT_VOICE else trimmed
    }

    fun voiceLabel(voice: String): String = when (normalizeVoice(voice)) {
        "Charon" -> "Charon (standart)"
        else -> voice
    }

    fun synthesize(apiKey: String, text: String, voice: String, model: String): TtsResult {
        if (apiKey.isBlank()) throw GeminiException(GeminiClient.MISSING_KEY_MESSAGE)
        val cleanText = text.trim()
        if (cleanText.isEmpty()) throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
        val startedAt = System.currentTimeMillis()
        val deadline = startedAt + TTS_TOTAL_BUDGET_MS

        val resolvedVoice = normalizeVoice(voice)
        val candidateModels = buildModelCandidates(apiKey, model, deadline)
        val candidateVoices = buildVoiceCandidates(resolvedVoice)
        var lastError: GeminiException? = null

        for (m in candidateModels) {
            if (System.currentTimeMillis() > deadline) break
            for (v in candidateVoices) {
                if (System.currentTimeMillis() > deadline) break
                try {
                    val audio = requestTts(apiKey, m, cleanText, v, deadline)
                    Log.i(LOG_TAG, "tts model=$m voice=$v time=${System.currentTimeMillis() - startedAt}ms")
                    return TtsResult(audio, m)
                } catch (e: GeminiException) {
                    lastError = e
                    if (e.message == TTS_QUOTA_MESSAGE) throw e
                    val lower = e.message.orEmpty().lowercase(Locale.ROOT)
                    if ("voice" in lower && ("not found" in lower || "invalid" in lower || "unsupported" in lower)) {
                        break
                    }
                    if ("model" in lower && ("not found" in lower || "not supported" in lower || "does not exist" in lower)) {
                        break
                    }
                }
            }
        }
        throw lastError ?: GeminiException(GeminiClient.BAD_RESPONSE_MESSAGE)
    }

    private fun buildModelCandidates(apiKey: String, model: String, deadline: Long): List<String> {
        val manual = model.trim().removePrefix("models/")
        if (manual.isNotEmpty()) {
            return listOf(manual) + FALLBACK_MODELS.filter { it != manual }
        }
        val cached = cachedTtsModels
        if (cached != null) return cached
        val fetched = fetchTtsModelIds(apiKey, deadline)
        val picked = fetched.filter { it in FALLBACK_MODELS || it.contains("tts", ignoreCase = true) }
        val result = if (picked.isNotEmpty()) picked.distinct() else FALLBACK_MODELS
        cachedTtsModels = result
        return result
    }

    private fun fetchTtsModelIds(apiKey: String, deadline: Long): List<String> {
        if (System.currentTimeMillis() > deadline) throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
        val url = "$TTS_BASE/v1beta/models"
        try {
            val (code, body) = getJson(url, apiKey)
            if (code in 200..299) {
                return GeminiClient.parseModelIds(body)
                    .filter { it.contains("tts", ignoreCase = true) }
            }
            throw GeminiException("HTTP $code: ${body.take(200)}")
        } catch (e: GeminiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
        } catch (e: UnknownHostException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        } catch (e: IOException) {
            throw GeminiException(GeminiClient.NETWORK_ERROR_MESSAGE)
        }
    }

    private fun buildVoiceCandidates(voice: String): List<String> {
        return listOf(voice) + FALLBACK_VOICES.filter { it != voice }
    }

    private fun requestTts(
        apiKey: String,
        model: String,
        text: String,
        voice: String,
        deadline: Long
    ): ByteArray {
        if (System.currentTimeMillis() > deadline) throw GeminiException(GeminiClient.TIMEOUT_MESSAGE)
        val payload = buildTtsPayload(text, voice).toString()
        val url = "$TTS_BASE/v1beta/models/$model:generateContent"
        val connection = openPost(url, apiKey, payload)
        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val body = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val lower = body.lowercase(Locale.ROOT)
                if (code == 429 || "resource_exhausted" in lower || "quota" in lower) {
                    throw GeminiException(TTS_QUOTA_MESSAGE)
                }
                throw GeminiException("HTTP $code: ${body.take(200)}")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseTtsAudio(body)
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

    private fun buildTtsPayload(text: String, voice: String): JSONObject {
        val voiceName = normalizeVoice(voice)
        return JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(
                    JSONObject().put("text", text)
                ))
            ))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                .put("speechConfig", JSONObject()
                    .put("voiceConfig", JSONObject()
                        .put("prebuiltVoiceConfig", JSONObject()
                            .put("voiceName", voiceName)))))
    }

    private fun parseTtsAudio(body: String): ByteArray {
        try {
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            }
            val candidate = candidates.optJSONObject(0) ?: throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                    val data = inline?.optString("data")
                    if (!data.isNullOrBlank()) {
                        return Base64.decode(data, Base64.DEFAULT)
                    }
                }
            }
            throw GeminiException(GeminiClient.EMPTY_REPLY_MESSAGE)
        } catch (e: GeminiException) {
            throw e
        } catch (_: Exception) {
            throw GeminiException(GeminiClient.BAD_RESPONSE_MESSAGE)
        }
    }

    fun play(audio: ByteArray, cancelCheck: () -> Boolean = { false }): Boolean {
        if (audio.isEmpty()) return false
        val sampleRate = 24000
        val channelConfig = AudioFormat.CHANNEL_OUT_MONO
        val audioFormat = AudioFormat.ENCODING_PCM_16BIT
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, channelConfig, audioFormat)
        val bufSize = (minBuf * 2).coerceAtLeast(audio.size)
        val track = AudioTrack(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(audioFormat)
                .setChannelMask(channelConfig)
                .build(),
            bufSize,
            AudioTrack.MODE_STREAM,
            AudioManager.AUDIO_SESSION_ID_GENERATE
        )
        try {
            track.play()
            var offset = 0
            val chunk = 4096
            while (offset < audio.size) {
                if (cancelCheck()) {
                    try { track.stop() } catch (_: Exception) { }
                    return false
                }
                val len = (audio.size - offset).coerceAtMost(chunk)
                track.write(audio, offset, len)
                offset += len
            }
            // Wait for playback to finish.
            var waited = 0L
            while (track.playbackHeadPosition < audio.size / 2 && waited < 30_000) {
                if (cancelCheck()) {
                    try { track.stop() } catch (_: Exception) { }
                    return false
                }
                Thread.sleep(50)
                waited += 50
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            try { track.stop() } catch (_: Exception) { }
            try { track.release() } catch (_: Exception) { }
        }
    }

    private fun openPost(url: String, apiKey: String, payload: String): HttpURLConnection {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("User-Agent", TTS_USER_AGENT)
        }
        connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        return connection
    }

    private fun getJson(url: String, apiKey: String): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("User-Agent", TTS_USER_AGENT)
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
}
