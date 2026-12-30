package com.swerai.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiTtsTest {

    @Test
    fun picksTtsModelsFromListModelsResponse() {
        val body = """
            {"models":[
              {"name":"models/gemini-3.8-flash","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-3.8-flash-tts","supportedGenerationMethods":["generateContent","countTokens"]},
              {"name":"models/gemini-3.8-flash-lite-tts","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-3.1-flash-tts-preview","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-2.5-pro-preview-tts","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-3.8-live","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-embedding-001","supportedGenerationMethods":["embedContent"]},
              {"name":"models/gemini-3.1-flash-image","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-3.8-native-audio","supportedGenerationMethods":["generateContent"]},
              {"name":"models/gemini-flash-tts-no-generate","supportedGenerationMethods":["countTokens"]}
            ]}
        """.trimIndent()
        val models = GeminiTts.parseModels(body)
        val picked = GeminiTts.pickTtsModels(models)
        assertEquals(
            listOf(
                "gemini-3.8-flash-tts",
                "gemini-3.8-flash-lite-tts",
                "gemini-3.1-flash-tts-preview",
                "gemini-2.5-pro-preview-tts"
            ),
            picked
        )
    }

    @Test
    fun picksTtsModelsFromOpenAiModelList() {
        val body = """
            {"data":[
              {"id":"gemini-3.8-flash"},
              {"id":"gemini-3.8-flash-tts"},
              {"id":"gemini-3.1-flash-tts-preview"},
              {"id":"gemini-2.5-flash"},
              {"id":"gemini-3.8-live"}
            ]}
        """.trimIndent()
        val picked = GeminiTts.pickTtsModels(GeminiTts.parseModels(body))
        assertEquals(
            listOf("gemini-3.8-flash-tts", "gemini-3.1-flash-tts-preview"),
            picked
        )
    }

    @Test
    fun payloadUsesSelectedVoice() {
        val standard = GeminiTts.buildPayload("Salom", "Puck")
        val voiceConfig = standard.getJSONObject("generationConfig")
            .getJSONObject("speechConfig")
            .getJSONObject("voiceConfig")
        assertEquals(
            "Puck",
            voiceConfig.getJSONObject("prebuiltVoiceConfig").getString("voiceName")
        )
        assertEquals("Charon", GeminiTts.normalizeVoice(""))
        assertEquals("Aoede", GeminiTts.normalizeVoice("aoede"))

        val alternate = GeminiTts.buildPayloadForPrompt("Salom", "Charon", alternate = true)
        assertEquals(
            "Charon",
            alternate.getJSONObject("generationConfig")
                .getJSONObject("speechConfig")
                .getJSONObject("voiceConfig")
                .getString("voice")
        )
    }

    @Test
    fun decodesWavResponseToMonoPcm() {
        // 48 kHz WAV, 16-bit mono, 2 samples: 1000 and -1000.
        val samples = byteArrayOf(
            0xE8.toByte(), 0x03, 0x18.toByte(), 0xFC.toByte()
        )
        val wav = wavFile(sampleRate = 48_000, channels = 1, bits = 16, data = samples)
        val audio = GeminiTts.decodeAudioBytes(wav, "audio/wav")
        assertEquals(48_000, audio.sampleRate)
        assertEquals(1, audio.channels)
        assertArrayEquals(samples, audio.pcm)
    }

    @Test
    fun decodesStereoWavToMono() {
        // 24 kHz stereo: frame 1 = (100, 300) -> 200, frame 2 = (-100, -300) -> -200.
        val data = byteArrayOf(
            0x64, 0x00, 0x2C, 0x01,
            0x9C.toByte(), 0xFF.toByte(), 0xD4.toByte(), 0xFE.toByte()
        )
        val wav = wavFile(sampleRate = 24_000, channels = 2, bits = 16, data = data)
        val audio = GeminiTts.decodeAudioBytes(wav, "audio/wav")
        assertEquals(24_000, audio.sampleRate)
        assertArrayEquals(
            byteArrayOf(0xC8.toByte(), 0x00, 0x38, 0xFF.toByte()),
            audio.pcm
        )
    }

    @Test
    fun decodesRawPcmWithMimeRate() {
        val raw = byteArrayOf(0x01, 0x00, 0x02, 0x00, 0x03)
        val audio = GeminiTts.decodeAudioBytes(raw, "audio/L16;codec=pcm;rate=24000")
        assertEquals(24_000, audio.sampleRate)
        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x02, 0x00), audio.pcm)

        val hiRate = GeminiTts.decodeAudioBytes(raw, "audio/L16;rate=48000")
        assertEquals(48_000, hiRate.sampleRate)
    }

    @Test
    fun parsesWavBase64Response() {
        val data = byteArrayOf(0xE8.toByte(), 0x03)
        val wav = wavFile(24_000, 1, 16, data)
        val base64 = java.util.Base64.getEncoder().encodeToString(wav)
        val body = """
            {"candidates":[{"content":{"parts":[{"inlineData":{
            "mimeType":"audio/wav","data":"$base64"}}]}}]}
        """.trimIndent()
        val parsed = GeminiTts.parseAudioResponse(body)
        assertEquals("audio/wav", parsed?.second)
        assertEquals(base64, parsed?.first)
        assertTrue(parsed?.first?.isNotBlank() == true)
        val audio = GeminiTts.decodeAudioBytes(wav, parsed!!.second)
        assertEquals(24_000, audio.sampleRate)
        assertArrayEquals(data, audio.pcm)
    }

    @Test
    fun picksNewestTtsModelsInOrder() {
        val ids = listOf(
            "gemini-3.8-flash-tts",
            "gemini-3.7-flash-tts",
            "gemini-3.6-flash-tts",
            "gemini-3.5-flash-tts",
            "gemini-3.8-flash-lite-tts",
            "gemini-3.7-flash-lite-tts"
        )
        val models = ids.map { GeminiTts.ModelInfo(id = it, methods = listOf("generateContent")) }
        assertEquals(
            listOf(
                "gemini-3.8-flash-tts",
                "gemini-3.7-flash-tts",
                "gemini-3.6-flash-tts",
                "gemini-3.5-flash-tts",
                "gemini-3.8-flash-lite-tts",
                "gemini-3.7-flash-lite-tts"
            ),
            GeminiTts.pickTtsModels(models)
        )
    }

    @Test
    fun quotaModelsAreSkippedForCooldown() {
        val key = "test-key-quota"
        val model = "gemini-3.8-flash-tts"
        GeminiTts.clearQuota(model, key)
        assertTrue(!GeminiTts.isCoolingDown(model, key))
        GeminiTts.markQuota(model, key)
        assertTrue(GeminiTts.isCoolingDown(model, key))
        assertTrue(!GeminiTts.isCoolingDown("gemini-3.7-flash-tts", key))
        assertTrue(GeminiTts.isCoolingDown(model.uppercase(), key))
        GeminiTts.clearQuota(model, key)
        assertTrue(!GeminiTts.isCoolingDown(model, key))
        assertEquals(
            "Gemini TTS kvotasi tugadi, telefon ovozi ishlatilmoqda",
            GeminiTts.TTS_QUOTA_MESSAGE
        )
    }

    private fun wavFile(sampleRate: Int, channels: Int, bits: Int, data: ByteArray): ByteArray {
        val byteRate = sampleRate * channels * bits / 8
        val blockAlign = channels * bits / 8
        val out = java.io.ByteArrayOutputStream()
        fun ascii(text: String) = out.write(text.toByteArray(Charsets.US_ASCII))
        fun intLe(value: Int) {
            out.write(value and 0xFF)
            out.write((value shr 8) and 0xFF)
            out.write((value shr 16) and 0xFF)
            out.write((value shr 24) and 0xFF)
        }
        fun shortLe(value: Int) {
            out.write(value and 0xFF)
            out.write((value shr 8) and 0xFF)
        }
        ascii("RIFF")
        intLe(36 + data.size)
        ascii("WAVE")
        ascii("fmt ")
        intLe(16)
        shortLe(1)
        shortLe(channels)
        intLe(sampleRate)
        intLe(byteRate)
        shortLe(blockAlign)
        shortLe(bits)
        ascii("data")
        intLe(data.size)
        out.write(data)
        return out.toByteArray()
    }
}
