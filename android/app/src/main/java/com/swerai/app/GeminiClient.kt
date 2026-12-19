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

object GeminiClient {
    private const val ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_CONTEXT_MESSAGES = 24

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

    fun generate(apiKey: String, systemPrompt: String, history: List<ChatMessage>): String {
        val payload = buildPayload(systemPrompt, history).toString()
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", apiKey)
                setRequestProperty("User-Agent", "SWER-AI-Android/1.0")
            }
            connection.outputStream.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code in 200..299) {
                return parseSuccess(body)
            }
            throw GeminiException(mapHttpError(code, body))
        } catch (e: GeminiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(TIMEOUT_MESSAGE)
        } catch (e: UnknownHostException) {
            throw GeminiException(NETWORK_ERROR_MESSAGE)
        } catch (e: IOException) {
            throw GeminiException(NETWORK_ERROR_MESSAGE)
        } finally {
            connection?.disconnect()
        }
    }

    fun buildPayload(systemPrompt: String, history: List<ChatMessage>): JSONObject {
        val contents = JSONArray()
        val contextMessages = history
            .filter {
                !it.isError && it.text.isNotBlank() &&
                    (it.role == ChatStore.ROLE_USER || it.role == ChatStore.ROLE_MODEL)
            }
            .takeLast(MAX_CONTEXT_MESSAGES)

        for (message in contextMessages) {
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
            return "Tanlangan Gemini modeli topilmadi. Iltimos, keyinroq qayta urinib ko'ring."
        }

        if (code in 500..599) {
            return "Gemini xizmatida vaqtincha xatolik yuz berdi. Birozdan so'ng qayta urinib ko'ring."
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
