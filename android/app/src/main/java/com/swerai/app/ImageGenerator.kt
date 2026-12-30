package com.swerai.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import android.util.Base64

object ImageGenerator {

    private const val BASE = "https://generativelanguage.googleapis.com"
    private const val MODEL = "gemini-2.5-flash-image"
    private const val USER_AGENT = "SWER-AI-Android/1.22"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 120_000

    /** Returns (base64, mimeType) of generated image. */
    fun generate(apiKey: String, prompt: String): Pair<String, String> {
        if (apiKey.isBlank()) throw GeminiException(GeminiClient.MISSING_KEY_MESSAGE)
        val payload = JSONObject().apply {
            put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            put("generationConfig", JSONObject().put(
                "responseModalities", JSONArray().put("TEXT").put("IMAGE")
            ))
        }
        val url = "$BASE/v1beta/models/$MODEL:generateContent"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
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
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw GeminiException("Rasm yaratib bo'lmadi. Sabab: HTTP $code ${body.take(200)}")
            }
            val parsed = parseImage(body)
                ?: throw GeminiException("Rasm yaratib bo'lmadi: javobda rasm yo'q.")
            return parsed
        } finally {
            conn.disconnect()
        }
    }

    private fun parseImage(body: String): Pair<String, String>? {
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
                    val mime = inline.optString("mimeType").ifBlank { inline.optString("mime_type") }.ifBlank { "image/png" }
                    return data to mime
                }
            }
        } catch (_: Exception) {
        }
        return null
    }

    fun saveToGallery(context: Context, base64: String, mimeType: String): String? {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val name = "SWER-AI-${System.currentTimeMillis()}.jpg"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SWER-AI")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            val out: OutputStream? = context.contentResolver.openOutputStream(uri)
            out?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            uri.toString()
        } catch (_: Exception) {
            null
        }
    }

    /** Attempts Veo video generation. Returns video bytes or null. */
    fun generateVideo(apiKey: String, prompt: String): ByteArray? {
        // Try a few known Veo model names.
        val models = listOf("veo-2.0-generate-001", "veo-3.0-generate-preview", "veo-2.0-generate-exp")
        for (model in models) {
            try {
                val payload = JSONObject().apply {
                    put("instances", JSONArray().put(JSONObject().put("prompt", prompt)))
                    put("parameters", JSONObject().put("aspectRatio", "16:9"))
                }
                val url = "$BASE/v1beta/models/$model:predictLongRunning"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    useCaches = false
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("x-goog-api-key", apiKey)
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()
                if (code !in 200..299) continue
                // If operation name returned, poll.
                val opName = JSONObject(body).optString("name")
                if (opName.isBlank()) continue
                // Poll for up to ~60s.
                for (i in 0 until 12) {
                    Thread.sleep(5000)
                    val pollConn = (URL("$BASE/v1beta/$opName").openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        setRequestProperty("x-goog-api-key", apiKey)
                        setRequestProperty("User-Agent", USER_AGENT)
                    }
                    val pollCode = pollConn.responseCode
                    val pollBody = (if (pollCode in 200..299) pollConn.inputStream else pollConn.errorStream)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    pollConn.disconnect()
                    if (pollCode !in 200..299) break
                    val pollJson = JSONObject(pollBody)
                    if (!pollJson.optBoolean("done", false)) continue
                    // Try to find video bytes or uri.
                    val resp = pollJson.optJSONObject("response") ?: break
                    // Look for video data
                    val candidates = resp.optJSONArray("generateVideoResponse")?.optJSONObject(0)
                        ?.optJSONArray("generatedSamples")
                    val sample = candidates?.optJSONObject(0)
                    val video = sample?.optJSONObject("video")
                    val uri = video?.optString("uri")
                    if (!uri.isNullOrBlank()) {
                        // Download
                        val dconn = (URL(uri).openConnection() as HttpURLConnection).apply {
                            setRequestProperty("x-goog-api-key", apiKey)
                        }
                        val bytes = dconn.inputStream.readBytes()
                        dconn.disconnect()
                        return bytes
                    }
                    val b64 = video?.optString("videoBytes") ?: video?.optString("bytesBase64Encoded")
                    if (!b64.isNullOrBlank()) {
                        return Base64.decode(b64, Base64.DEFAULT)
                    }
                    break
                }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
