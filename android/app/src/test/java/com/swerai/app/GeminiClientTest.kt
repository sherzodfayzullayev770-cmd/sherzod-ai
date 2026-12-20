package com.swerai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GeminiClientTest {

    @Test
    fun invalidKeyDetectedFromListShaped400Body() {
        val body = """[{"error":{"code":400,"message":"Please pass a valid API key","status":"INVALID_ARGUMENT"}}]"""
        assertEquals(GeminiClient.INVALID_KEY_MESSAGE, GeminiClient.mapHttpError(400, body))
    }

    @Test
    fun invalidKeyDetectedFromGeminiGenerateContentBody() {
        val body = """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}"""
        assertEquals(GeminiClient.INVALID_KEY_MESSAGE, GeminiClient.mapHttpError(400, body))
    }

    @Test
    fun invalidKeyDetectedFromExpiredKeyBody() {
        val body = """{"error":{"code":400,"message":"API key expired. Please renew the API key.","status":"INVALID_ARGUMENT"}}"""
        assertEquals(GeminiClient.INVALID_KEY_MESSAGE, GeminiClient.mapHttpError(400, body))
    }

    @Test
    fun rateLimitHasUzbekMessage() {
        val body = """{"error":{"code":429,"message":"Quota exceeded for quota metric 'Generate Content API requests per minute'","status":"RESOURCE_EXHAUSTED"}}"""
        assertEquals(GeminiClient.RATE_LIMIT_MESSAGE, GeminiClient.mapHttpError(429, body))
    }

    @Test
    fun forbiddenAndUnauthorizedMeanInvalidKey() {
        assertEquals(GeminiClient.INVALID_KEY_MESSAGE, GeminiClient.mapHttpError(403, ""))
        assertEquals(GeminiClient.INVALID_KEY_MESSAGE, GeminiClient.mapHttpError(401, ""))
    }

    @Test
    fun locationErrorExplainedInUzbek() {
        val body = """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}"""
        val message = GeminiClient.mapHttpError(400, body)
        assertTrue(message.contains("hududingizda"))
    }

    @Test
    fun parseSuccessJoinsAllParts() {
        val body = """{"candidates":[{"content":{"role":"model","parts":[{"text":"Salom"},{"text":", Sherzod!"}]},"finishReason":"STOP"}]}"""
        assertEquals("Salom, Sherzod!", GeminiClient.parseSuccess(body))
    }

    @Test
    fun parseSuccessReportsSafetyBlock() {
        val body = """{"candidates":[{"finishReason":"SAFETY"}]}"""
        try {
            GeminiClient.parseSuccess(body)
            fail("Expected GeminiException")
        } catch (e: GeminiException) {
            assertTrue(e.message.orEmpty().contains("xavfsizlik"))
        }
    }

    @Test
    fun payloadContainsRolesAndSkipsErrors() {
        val history = listOf(
            ChatMessage(ChatStore.ROLE_USER, "Salom"),
            ChatMessage(ChatStore.ROLE_MODEL, "Xatolik", isError = true),
            ChatMessage(ChatStore.ROLE_MODEL, "Assalomu alaykum!")
        )
        val payload = GeminiClient.buildPayload("System prompt", history)
        val contents = payload.getJSONArray("contents")
        assertEquals(2, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals(
            "Assalomu alaykum!",
            contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("text")
        )
        assertEquals(0.7, payload.getJSONObject("generationConfig").getDouble("temperature"), 0.0001)
        assertEquals(900, payload.getJSONObject("generationConfig").getInt("maxOutputTokens"))
        assertNotNull(payload.getJSONObject("systemInstruction"))
    }

    @Test
    fun systemPromptUsesKnownNameAndAsksOtherwise() {
        val withName = GeminiClient.buildSystemPrompt("Olim", "19.12.2026")
        assertTrue(withName.contains("Foydalanuvchining ismi — Olim"))
        assertTrue(withName.contains("19.12.2026"))

        val withoutName = GeminiClient.buildSystemPrompt(null, "19.12.2026")
        assertTrue(withoutName.contains("Sizni nima deb chaqiray?"))
        assertTrue(withoutName.contains("Sherzod"))
    }

    @Test
    fun parsesModelIdsFromBothEndpoints() {
        val openAi = """{"object":"list","data":[{"id":"models/gemini-2.5-flash"},{"id":"models/text-embedding-004"}]}"""
        assertEquals(listOf("gemini-2.5-flash", "text-embedding-004"), GeminiClient.parseModelIds(openAi))

        val gemini = """{"models":[{"name":"models/gemini-2.0-flash"},{"name":"models/gemini-2.5-pro"}]}"""
        assertEquals(listOf("gemini-2.0-flash", "gemini-2.5-pro"), GeminiClient.parseModelIds(gemini))
    }

    @Test
    fun pickModelPrefersStableFlash() {
        val ids = listOf(
            "gemini-2.5-pro",
            "gemini-2.5-flash-preview-05-20",
            "gemini-2.0-flash",
            "text-embedding-004",
            "gemini-embedding-001",
            "gemini-2.5-flash-image"
        )
        assertEquals("gemini-2.0-flash", GeminiClient.pickModel(ids))
        assertEquals("gemini-2.5-flash", GeminiClient.pickModel(ids + "gemini-2.5-flash"))
        assertEquals(null, GeminiClient.pickModel(listOf("text-embedding-004")))
    }

    @Test
    fun pickModelPrefersNewestModelsInOrder() {
        val ids = listOf(
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-3.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-flash-latest"
        )
        val picked = GeminiClient.pickModels(ids)
        assertEquals(
            listOf(
                "gemini-3.5-flash",
                "gemini-3.5-flash-lite",
                "gemini-flash-latest",
                "gemini-2.5-flash",
                "gemini-2.0-flash"
            ),
            picked
        )
        // A preferred model that the key does not list is skipped.
        val withoutLite = GeminiClient.pickModels(ids - "gemini-3.5-flash-lite")
        assertEquals("gemini-3.5-flash", withoutLite.first())
        // Older models still come after the preferred ones.
        val onlyOld = GeminiClient.pickModels(listOf("gemini-2.0-flash", "gemini-2.5-pro"))
        assertEquals(listOf("gemini-2.0-flash", "gemini-2.5-pro"), onlyOld)
    }

    @Test
    fun modelNoLongerAvailableIsModelProblem() {
        val error = AttemptError(
            "OpenAI chat", 404,
            """{"error":{"code":404,"message":"This model models/gemini-2.5-flash is no longer available to new users"}}"""
        )
        assertTrue(error.isModelProblem())
        assertEquals(
            "gemini-3.5-flash",
            GeminiClient.pickModel(
                listOf("gemini-2.5-flash", "gemini-3.5-flash-lite", "gemini-3.5-flash")
            )
        )
    }

    @Test
    fun openAiPayloadUsesBearerStyleMessages() {
        val history = listOf(
            ChatMessage(ChatStore.ROLE_USER, "Salom"),
            ChatMessage(ChatStore.ROLE_MODEL, "Xatolik", isError = true),
            ChatMessage(ChatStore.ROLE_MODEL, "Assalomu alaykum!")
        )
        val payload = GeminiClient.buildOpenAiPayload("gemini-2.5-flash", "System prompt", history)
        assertEquals("gemini-2.5-flash", payload.getString("model"))
        val messages = payload.getJSONArray("messages")
        assertEquals(3, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("assistant", messages.getJSONObject(2).getString("role"))
        assertEquals(900, payload.getInt("max_tokens"))
        assertEquals(0.7, payload.getDouble("temperature"), 0.0001)
        assertTrue(!payload.has("stream"))

        val streamPayload = GeminiClient.buildOpenAiPayload(
            "gemini-2.5-flash", "System prompt", history, stream = true
        )
        assertTrue(streamPayload.getBoolean("stream"))
    }

    @Test
    fun streamingDeltasAreParsed() {
        val chunk = """{"choices":[{"delta":{"content":"Salom"}}]}"""
        assertEquals("Salom", GeminiClient.parseOpenAiStreamDelta(chunk))
        val parts = """{"choices":[{"delta":{"content":[{"type":"text","text":"!"},{"type":"text","text":"?"}]}}]}"""
        assertEquals("!?", GeminiClient.parseOpenAiStreamDelta(parts))
        assertEquals("", GeminiClient.parseOpenAiStreamDelta("""{"choices":[{"delta":{}}]}"""))
    }

    @Test
    fun newestFlashModelIsPreferred() {
        val ids = listOf(
            "gemini-3.8-pro",
            "gemini-3.8-flash",
            "gemini-3.7-flash",
            "gemini-3.6-flash",
            "gemini-3.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-flash-latest",
            "gemini-2.5-flash",
            "gemini-3.1-pro-preview",
            "gemini-3.8-flash-tts"
        )
        val picked = GeminiClient.pickModels(ids)
        assertEquals(
            listOf(
                "gemini-3.8-flash",
                "gemini-3.7-flash",
                "gemini-3.6-flash",
                "gemini-3.5-flash",
                "gemini-3.5-flash-lite",
                "gemini-flash-latest",
                "gemini-2.5-flash"
            ),
            picked.take(7)
        )
        // Pro models come after flash models.
        assertTrue(picked.indexOf("gemini-2.5-flash") < picked.indexOf("gemini-3.8-pro"))
        // When the key does not list 3.8, the next newest flash model is used.
        assertEquals("gemini-3.7-flash", GeminiClient.pickModels(ids - "gemini-3.8-flash").first())
        // When 3.8 and 3.7 are missing, 3.6 is used.
        assertEquals(
            "gemini-3.6-flash",
            GeminiClient.pickModels(listOf("gemini-3.6-flash", "gemini-3.5-flash", "gemini-3.5-flash-lite")).first()
        )
        // A Pro model is used only when the key lists nothing else.
        assertEquals(
            listOf("gemini-3.1-pro-preview"),
            GeminiClient.pickModels(listOf("gemini-3.1-pro-preview", "gemini-embedding-001"))
        )
    }

    @Test
    fun historyIsLimitedToLastTenMessages() {
        val history = (1..15).map { i ->
            ChatMessage(if (i % 2 == 0) ChatStore.ROLE_MODEL else ChatStore.ROLE_USER, "xabar $i")
        }
        val payload = GeminiClient.buildPayload("System prompt", history)
        val contents = payload.getJSONArray("contents")
        assertEquals(10, contents.length())
        val first = contents.getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertEquals("xabar 6", first)
    }

    @Test
    fun appPickReplyMapsToInstalledApp() {
        val apps = listOf(
            AppEntry("Galereya", "com.miui.gallery"),
            AppEntry("Kamera", "com.android.camera")
        )
        assertEquals("com.miui.gallery", GeminiClient.pickAppFromReply("Galereya", apps)?.packageName)
        assertEquals("com.android.camera", GeminiClient.pickAppFromReply("\"Kamera\".", apps)?.packageName)
        assertEquals(null, GeminiClient.pickAppFromReply("NONE", apps))
        assertEquals(null, GeminiClient.pickAppFromReply("Telegram", apps))
    }

    @Test
    fun parsesOpenAiSuccess() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"Salom, Sherzod!"},"finish_reason":"stop"}]}"""
        assertEquals("Salom, Sherzod!", GeminiClient.parseOpenAiSuccess(body))
    }

    @Test
    fun bothFailedMessageShowsStatusAndApiReason() {
        val primary = AttemptError(
            "OpenAI chat", 404,
            """{"error":{"code":404,"message":"models/gemini-2.5-flash is not found","status":"NOT_FOUND"}}"""
        )
        val fallback = AttemptError(
            "generateContent", 404,
            """{"error":{"code":404,"message":"models/gemini-2.5-flash is not found","status":"NOT_FOUND"}}"""
        )
        val message = GeminiClient.buildFailureMessage(primary, fallback)
        assertTrue(message.contains("HTTP 404"))
        assertTrue(message.contains("is not found"))
    }

    @Test
    fun nameDetectorFindsUzbekPhrases() {
        assertEquals("Sherzod", NameDetector.detect("Mening ismim Sherzod", false))
        assertEquals("Dilshod", NameDetector.detect("Men Dilshodman", false))
        assertEquals("Sherzod", NameDetector.detect("Sherzod", true))
        assertEquals(null, NameDetector.detect("Salom", true))
        assertEquals(null, NameDetector.detect("Sherzod", false))
    }
}
