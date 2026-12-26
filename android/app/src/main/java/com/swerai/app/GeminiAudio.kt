package com.swerai.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends a short recorded clip to Gemini and gets the spoken words back.
 * Used by the background "SWER" listener instead of the phone's speech
 * recognizer, which cannot hear an Uzbek-accented made-up word.
 */
object GeminiAudio {

    private const val BASE = "https://generativelanguage.googleapis.com"
    private val MODELS = listOf("gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-flash-latest")

    private const val PROMPT =
        "You transcribe speech for an Uzbek user. The speaker speaks Uzbek (and sometimes English " +
            "words like instagram, telegram, whatsapp or youtube). Transcribe word for word in the " +
            "Uzbek Latin alphabet, exactly as spoken. Do not translate. Do not answer the question. " +
            "Do not correct the words. The wake word \"SWER\" may sound like sver, suer or swear: " +
            "write it as swer. Example: \"swer instagram och\" stays \"swer instagram och\". " +
            "Reply with only the transcribed words, with no quotes or notes. " +
            "If there is no clear speech, reply with a single dash: -"

    /** Returns the spoken text, or an empty string when nothing was said. */
    fun transcribe(apiKey: String, wavBase64: String): String {
        var lastError: Exception? = null
        for (model in MODELS) {
            try {
                val text = request(apiKey, model, wavBase64)
                val clean = text.trim().trim('"').trim()
                if (clean.isEmpty() || clean == "-" || clean == "—") return ""
                return clean
            } catch (e: Exception) {
                lastError = e
                // A bad key will not work on another model either.
                if (e.message?.contains("HTTP 400") == true ||
                    e.message?.contains("HTTP 403") == true
                ) break
            }
        }
        throw lastError ?: Exception("transcribe failed")
    }

    private fun request(apiKey: String, model: String, wavBase64: String): String {
        val url = URL("$BASE/v1beta/models/$model:generateContent")
        val parts = JSONArray()
            .put(JSONObject().put("text", PROMPT))
            .put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "audio/wav")
                        .put("data", wavBase64)
                )
            )
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0)
                    .put("maxOutputTokens", 200)
            )
            .toString()

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            if (code !in 200..299) {
                throw Exception("HTTP $code: ${response.take(200)}")
            }
            val root = JSONObject(response)
            val candidates = root.optJSONArray("candidates") ?: return ""
            val candidate = candidates.optJSONObject(0) ?: return ""
            val responseParts = candidate.optJSONObject("content")?.optJSONArray("parts") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until responseParts.length()) {
                sb.append(responseParts.optJSONObject(i)?.optString("text", "").orEmpty())
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }
}
