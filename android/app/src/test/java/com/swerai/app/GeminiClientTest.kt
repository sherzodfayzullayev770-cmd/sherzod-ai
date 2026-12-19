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
        assertEquals(0.85, payload.getJSONObject("generationConfig").getDouble("temperature"), 0.0001)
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
    fun nameDetectorFindsUzbekPhrases() {
        assertEquals("Sherzod", NameDetector.detect("Mening ismim Sherzod", false))
        assertEquals("Dilshod", NameDetector.detect("Men Dilshodman", false))
        assertEquals("Sherzod", NameDetector.detect("Sherzod", true))
        assertEquals(null, NameDetector.detect("Salom", true))
        assertEquals(null, NameDetector.detect("Sherzod", false))
    }
}
