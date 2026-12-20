package com.swerai.app

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale

/** Keyless weather from wttr.in, answered in short Uzbek text. */
object WeatherClient {
    private const val USER_AGENT = "SWER-AI-Android/1.3"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000

    const val NETWORK_ERROR =
        "Ob-havoni olib bo'lmadi. Internetni tekshirib, qayta urinib ko'ring."
    const val SERVICE_ERROR =
        "Ob-havoni olib bo'lmadi. Iltimos, birozdan so'ng qayta urinib ko'ring."

    fun fetch(city: String): String {
        val encoded = try {
            URLEncoder.encode(city, "UTF-8")
        } catch (_: Exception) {
            city
        }
        val url = "https://wttr.in/$encoded?format=j1"
        val body = try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) throw GeminiException(SERVICE_ERROR)
                val stream = connection.inputStream
                stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        } catch (e: GeminiException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(NETWORK_ERROR)
        } catch (e: UnknownHostException) {
            throw GeminiException(NETWORK_ERROR)
        } catch (e: IOException) {
            throw GeminiException(NETWORK_ERROR)
        }
        return parse(city, body)
    }

    fun parse(city: String, body: String): String {
        try {
            val root = JSONObject(body)
            val current = root.optJSONArray("current_condition")?.optJSONObject(0)
                ?: throw GeminiException(SERVICE_ERROR)
            val temp = current.optString("temp_C").trim()
            val desc = current
                .optJSONArray("weatherDesc")
                ?.optJSONObject(0)
                ?.optString("value")
                .orEmpty()
            val wind = current.optString("windspeedKmph").trim()
            if (temp.isEmpty()) throw GeminiException(SERVICE_ERROR)
            val condition = describeCondition(desc)
            val windPart = if (wind.isNotEmpty()) ". Shamol $wind km/soat" else ""
            return "$city shahrida hozir $temp°C, $condition$windPart."
        } catch (e: GeminiException) {
            throw e
        } catch (_: Exception) {
            throw GeminiException(SERVICE_ERROR)
        }
    }

    fun describeCondition(desc: String): String {
        val lower = desc.lowercase(Locale.ROOT)
        return when {
            "thunder" in lower || "storm" in lower -> "momaqaldiroqli"
            "snow" in lower || "blizzard" in lower || "sleet" in lower || "ice" in lower -> "qorli"
            "rain" in lower || "drizzle" in lower || "shower" in lower -> "yomg'irli"
            "fog" in lower || "mist" in lower -> "tumanli"
            "smog" in lower || "dust" in lower || "sand" in lower || "haze" in lower -> "changli"
            "partly" in lower -> "qisman bulutli"
            "overcast" in lower -> "bulutli"
            "cloud" in lower -> "bulutli"
            "sunny" in lower || "clear" in lower -> "quyoshli"
            else -> "o'zgaruvchan"
        }
    }
}
