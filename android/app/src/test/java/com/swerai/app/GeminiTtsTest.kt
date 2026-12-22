package com.swerai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiTtsTest {
    @Test
    fun normalizeVoiceEmptyReturnsCharon() {
        assertEquals("Charon", GeminiTts.normalizeVoice(""))
    }

    @Test
    fun normalizeVoiceKeepsProvided() {
        assertEquals("Puck", GeminiTts.normalizeVoice("Puck"))
    }
}
