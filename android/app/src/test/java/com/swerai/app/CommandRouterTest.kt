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
        assertEquals(CommandAction.OpenApp("Galereya"), CommandRouter.parse("Galereyani och"))
        assertEquals(CommandAction.OpenApp("Rasmlar"), CommandRouter.parse("Rasmlarni och"))
        assertEquals(CommandAction.OpenApp("Galereya"), CommandRouter.parse("Galereyani ochib bering"))
        assertEquals(CommandAction.OpenApp("VS Code"), CommandRouter.parse("VS Code ni och"))
    }

    @Test
    fun nonAppOpenPhrasesGoToChat() {
        assertNull(CommandRouter.parse("Eshikni och"))
        assertNull(CommandRouter.parse("Kitobni och"))
        assertNull(CommandRouter.parse("Derazani ochib qo'y"))
        assertNull(CommandRouter.parse("Menga kod yozib ber"))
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
    fun matchesGalleryBySynonymRussianAndPackage() {
        val apps = listOf(
            AppEntry("Photos", "com.google.android.apps.photos"),
            AppEntry("Settings", "com.android.settings")
        )
        assertEquals("Photos", CommandRouter.matchApp("galereya", apps)?.label)
        assertEquals("Photos", CommandRouter.matchApp("suratlar", apps)?.label)
        assertEquals("Photos", CommandRouter.matchApp("photos", apps)?.label)
        assertEquals("Photos", CommandRouter.matchApp("галерея", apps)?.label)
        assertEquals("Photos", CommandRouter.matchApp("фото", apps)?.label)
        val miui = listOf(AppEntry("Galereya", "com.miui.gallery"))
        assertEquals("Galereya", CommandRouter.matchApp("galereya", miui)?.label)
        assertEquals("Galereya", CommandRouter.matchApp("rasmlar", miui)?.label)
        // When only a package with a generic label (e.g. "Gallery") exists, synonyms still find it.
        val generic = listOf(AppEntry("Gallery", "com.google.android.apps.photos"))
        assertEquals(
            "com.google.android.apps.photos",
            CommandRouter.matchApp("rasmlar", generic)?.packageName
        )
        assertEquals(
            "com.google.android.apps.photos",
            CommandRouter.matchApp("galereya", generic)?.packageName
        )
        assertTrue(CommandRouter.knownPackages("galereya").contains("com.miui.gallery"))
        assertTrue(CommandRouter.knownPackages("фото").contains("com.google.android.apps.photos"))
    }

    @Test
    fun matchesAppsByExactPrefixAndContains() {
        val apps = listOf(
            AppEntry("Camera", "com.android.camera"),
            AppEntry("Chrome", "com.android.chrome"),
            AppEntry("Facebook", "com.facebook.katana"),
            AppEntry("Calculator", "com.google.android.calculator"),
            AppEntry("Calendar", "com.google.android.calendar"),
            AppEntry("Калькулятор", "com.miui.calculator")
        )
        assertEquals("Camera", CommandRouter.matchApp("kamera", apps)?.label)
        assertEquals("Camera", CommandRouter.matchApp("камера", apps)?.label)
        assertEquals("Chrome", CommandRouter.matchApp("brauzer", apps)?.label)
        assertEquals("Chrome", CommandRouter.matchApp("хром", apps)?.label)
        assertEquals("Calculator", CommandRouter.matchApp("kalkulyator", apps)?.label)
        assertEquals("Calendar", CommandRouter.matchApp("kalendar", apps)?.label)
        assertEquals("Facebook", CommandRouter.matchApp("fb", apps)?.label)
        assertEquals("Settings", CommandRouter.matchApp("sozlamalar", listOf(
            AppEntry("Settings", "com.android.settings")
        ))?.label)
    }

    @Test
    fun normalizesAccentsAndApostrophes() {
        assertEquals("ogren", CommandRouter.normalize("O‘g‘ren"))
        assertEquals("kalkulyator", CommandRouter.normalize("Kalkulyator!"))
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
        assertTrue(prompt.contains("sof o'zbek tilida"))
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

    @Test
    fun splitsCodeBlocksFromAnswer() {
        val text = "Mana kod:\n```kotlin\nfun main() {\n    println(\"Salom\")\n}\n```\nIshlaydi."
        val segments = ChatAdapter.splitSegments(text)
        assertEquals(3, segments.size)
        assertEquals("Mana kod:", segments[0].text)
        assertTrue(!segments[0].isCode)
        assertTrue(segments[1].isCode)
        assertEquals("kotlin", segments[1].language)
        assertTrue(segments[1].text.contains("fun main()"))
        assertEquals("Ishlaydi.", segments[2].text)
    }
}
