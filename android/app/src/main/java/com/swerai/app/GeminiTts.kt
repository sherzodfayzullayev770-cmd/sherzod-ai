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

/**
 * Natural voice through Gemini TTS. The text is sent to the TTS model, the
 * reply is raw PCM audio (24 kHz, mono, 16-bit) and is played with AudioTrack.
 */
object GeminiTts {
    private const val BASE = "https://generativelanguage.googleapis.com"
    private const val MODEL = "gemini-2.5-flash-preview-tts"
    private const val USER_AGENT = "SWER-AI-Android/1.3"
    private const val VOICE_NAME = "Kore"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_TEXT_CHARS = 3500
    private const val DEFAULT_SAMPLE_RATE = 24_000

    data class TtsAudio(val pcm: ByteArray, val sampleRate: Int)

    fun speechPrompt(text: String): String {
        val clipped = text.trim().let {
            if (it.length > MAX_TEXT_CHARS) it.take(MAX_TEXT_CHARS) + "..." else it
        }
        return "Read the following text aloud in a warm, natural, friendly human voice. " +
            "Speak in Uzbek with a calm, pleasant tone and clear pronunciation. " +
            "Do not add any extra words. Text:\n$clipped"
    }

    fun buildPayload(text: String): JSONObject {
        val contents = JSONArray().put(
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", speechPrompt(text)))
            )
        )
        val speechConfig = JSONObject().put(
            "voiceConfig",
            JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", VOICE_NAME))
        )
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

    /** Returns the Base64 PCM data and its sample rate from a TTS response. */
    fun parsePcmBase64(body: String): Pair<String, Int>? {
        try {
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates") ?: return null
            val candidate = candidates.optJSONObject(0) ?: return null
            val parts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: return null
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val inline = part.optJSONObject("inlineData")
                    ?: part.optJSONObject("inline_data")
                    ?: continue
                val data = inline.optString("data")
                if (data.isBlank()) continue
                val mime = inline.optString("mimeType").ifBlank { inline.optString("mime_type") }
                return data to parseSampleRate(mime)
            }
        } catch (_: Exception) {
            return null
        }
        return null
    }

    fun synthesize(apiKey: String, text: String): TtsAudio {
        if (text.isBlank()) throw GeminiException("O'qishga matn yo'q")
        val payload = buildPayload(text).toString()
        val url = "$BASE/v1beta/models/$MODEL:generateContent"
        val (code, body) = try {
            postJson(url, apiKey, payload)
        } catch (e: SocketTimeoutException) {
            throw GeminiException("Gemini ovozi juda uzoq javob bermadi")
        } catch (e: UnknownHostException) {
            throw GeminiException("Internet yo'q")
        } catch (e: IOException) {
            throw GeminiException("Internet yo'q")
        }
        if (code !in 200..299) {
            val (message, status) = GeminiClient.extractError(body)
            val reason = message.ifBlank { status }.replace(Regex("\\s+"), " ").trim().take(120)
            val tail = if (reason.isBlank()) "" else ": $reason"
            throw GeminiException("Gemini TTS HTTP $code$tail")
        }
        val parsed = parsePcmBase64(body)
            ?: throw GeminiException("Gemini ovozi bo'sh javob qaytardi")
        val pcm = try {
            Base64.decode(parsed.first, Base64.DEFAULT)
        } catch (e: Exception) {
            throw GeminiException("Gemini ovozi noto'g'ri formatda")
        }
        if (pcm.isEmpty()) throw GeminiException("Gemini ovozi bo'sh javob qaytardi")
        return TtsAudio(pcm, parsed.second)
    }

    private fun postJson(url: String, apiKey: String, payload: String): Pair<Int, String> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("x-goog-api-key", apiKey)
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

    /** Plays PCM audio on the calling thread. Stops early when isCancelled() is true. */
    fun play(audio: TtsAudio, isCancelled: () -> Boolean) {
        val rate = audio.sampleRate.coerceIn(8000, 48000)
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
            track.play()
            val pcm = audio.pcm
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
