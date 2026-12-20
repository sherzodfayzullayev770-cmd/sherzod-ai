package com.swerai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {

    @Test
    fun parsesOpenAppCommands() {
        assertEquals(CommandAction.OpenApp("Instagram"), CommandRouter.parse("Instagram och"))
        assertEquals(CommandAction.OpenApp("Telegram"), CommandRouter.parse("Telegramni och"))
        assertEquals(CommandAction.OpenApp("Kamera"), CommandRouter.parse("Kamerani och"))
        assertEquals(CommandAction.OpenApp("YouTube"), CommandRouter.parse("YouTube ilovasini och"))
        assertEquals(CommandAction.OpenApp("Sozlamalar"), CommandRouter.parse("Sozlamalarni oching"))
    }

    @Test
    fun parsesWeatherCommands() {
        assertEquals(CommandAction.Weather("Toshkent"), CommandRouter.parse("Toshkentda havo qanday"))
        assertEquals(CommandAction.Weather("Toshkent"), CommandRouter.parse("bugun havo qanday"))
        assertEquals(CommandAction.Weather("Toshkent"), CommandRouter.parse("Ob-havoni ayt"))
        assertEquals(CommandAction.Weather("Toshkent"), CommandRouter.parse("havo qanday?"))
        assertEquals(CommandAction.Weather("Samarqand"), CommandRouter.parse("Samarqandda havo qanday"))
        assertEquals(CommandAction.Weather("Farg'ona"), CommandRouter.parse("Farg'onada havo qanday"))
    }

    @Test
    fun normalChatIsNotACommand() {
        assertNull(CommandRouter.parse("Salom, qandaysan?"))
        assertNull(CommandRouter.parse("Menga she'r yoz"))
        assertNull(CommandRouter.parse("Och"))
        assertNull(CommandRouter.parse(""))
    }

    @Test
    fun matchesInstalledAppsByLabelAndAlias() {
        val apps = listOf(
            AppEntry("Camera", "com.android.camera"),
            AppEntry("Settings", "com.android.settings"),
            AppEntry("Telegram", "org.telegram.messenger"),
            AppEntry("Instagram", "com.instagram.android"),
            AppEntry("YouTube", "com.google.android.youtube"),
            AppEntry("Chrome", "com.android.chrome")
        )
        assertEquals("Camera", CommandRouter.matchApp("kamera", apps)?.label)
        assertEquals("Settings", CommandRouter.matchApp("sozlamalar", apps)?.label)
        assertEquals("Telegram", CommandRouter.matchApp("telegram", apps)?.label)
        assertEquals("Instagram", CommandRouter.matchApp("Instagram", apps)?.label)
        assertEquals("YouTube", CommandRouter.matchApp("youtube", apps)?.label)
        assertEquals("Chrome", CommandRouter.matchApp("brauzer", apps)?.label)
        assertNull(CommandRouter.matchApp("tiktok", apps))
    }

    @Test
    fun weatherConditionIsTranslatedToUzbek() {
        assertEquals("quyoshli", WeatherClient.describeCondition("Sunny"))
        assertEquals("qisman bulutli", WeatherClient.describeCondition("Partly cloudy"))
        assertEquals("bulutli", WeatherClient.describeCondition("Overcast"))
        assertEquals("yomg'irli", WeatherClient.describeCondition("Light rain"))
        assertEquals("qorli", WeatherClient.describeCondition("Light snow"))
        assertEquals("tumanli", WeatherClient.describeCondition("Mist"))
    }

    @Test
    fun weatherJsonIsFormattedInUzbek() {
        val body = """
            {"current_condition":[{"temp_C":"12","weatherDesc":[{"value":"Overcast"}],
            "windspeedKmph":"8","humidity":"70"}]}
        """.trimIndent()
        val reply = WeatherClient.parse("Toshkent", body)
        assertTrue(reply.contains("Toshkent"))
        assertTrue(reply.contains("12°C"))
        assertTrue(reply.contains("bulutli"))
        assertTrue(reply.contains("Shamol 8 km/soat"))
    }

    @Test
    fun geminiTtsPayloadAndSampleRate() {
        val payload = GeminiTts.buildPayload("Salom, Sherzod!")
        val config = payload.getJSONObject("generationConfig")
        assertEquals("AUDIO", config.getJSONArray("responseModalities").getString(0))
        val voice = config.getJSONObject("speechConfig")
            .getJSONObject("voiceConfig")
            .getJSONObject("prebuiltVoiceConfig")
            .getString("voiceName")
        assertTrue(voice.isNotBlank())
        val prompt = payload.getJSONArray("contents")
            .getJSONObject(0)
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        assertTrue(prompt.contains("warm, natural"))
        assertTrue(prompt.contains("Salom, Sherzod!"))

        assertEquals(24000, GeminiTts.parseSampleRate("audio/L16;codec=pcm;rate=24000"))
        assertEquals(24000, GeminiTts.parseSampleRate(""))

        val response = """
            {"candidates":[{"content":{"parts":[{"inlineData":{
            "mimeType":"audio/L16;codec=pcm;rate=24000","data":"AAAA"}}]}}]}
        """.trimIndent()
        val parsed = GeminiTts.parsePcmBase64(response)
        assertEquals("AAAA", parsed?.first)
        assertEquals(24000, parsed?.second)
        assertNull(GeminiTts.parsePcmBase64("{\"candidates\":[]}"))
    }
}
