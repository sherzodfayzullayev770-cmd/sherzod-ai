package com.swerai.app

import android.content.Context

/**
 * Simple on-device storage. The Gemini API key is never hardcoded and is
 * stored only in this app's private SharedPreferences.
 */
object Prefs {
    private const val FILE_NAME = "swer_ai_prefs"
    private const val K_API_KEY = "gemini_api_key"
    private const val K_TTS_ENABLED = "tts_enabled"
    private const val K_USER_NAME = "user_name"
    private const val K_MODEL = "gemini_model"
    private const val K_VOICE_MODE = "voice_mode"
    private const val K_TTS_VOICE = "tts_voice"
    private const val K_TTS_MODEL = "tts_model"

    const val VOICE_GEMINI = "gemini"
    const val VOICE_PHONE = "phone"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun getApiKey(context: Context): String =
        prefs(context).getString(K_API_KEY, "").orEmpty().trim()

    fun setApiKey(context: Context, key: String) {
        prefs(context).edit().putString(K_API_KEY, key.trim()).apply()
    }

    fun clearApiKey(context: Context) {
        prefs(context).edit().remove(K_API_KEY).apply()
    }

    fun getModel(context: Context): String =
        prefs(context).getString(K_MODEL, "").orEmpty().trim()

    fun setModel(context: Context, model: String) {
        prefs(context).edit().putString(K_MODEL, model.trim()).apply()
    }

    fun getVoiceMode(context: Context): String {
        val value = prefs(context).getString(K_VOICE_MODE, VOICE_GEMINI).orEmpty()
        return if (value == VOICE_PHONE) VOICE_PHONE else VOICE_GEMINI
    }

    fun setVoiceMode(context: Context, mode: String) {
        val value = if (mode == VOICE_PHONE) VOICE_PHONE else VOICE_GEMINI
        prefs(context).edit().putString(K_VOICE_MODE, value).apply()
    }

    fun getTtsVoice(context: Context): String {
        val value = prefs(context).getString(K_TTS_VOICE, "").orEmpty().trim()
        return if (value.isEmpty()) GeminiTts.DEFAULT_VOICE else value
    }

    fun setTtsVoice(context: Context, voice: String) {
        prefs(context).edit().putString(K_TTS_VOICE, voice.trim()).apply()
    }

    /** Last Gemini TTS model that worked for this key. Empty means "find it again". */
    fun getTtsModel(context: Context): String =
        prefs(context).getString(K_TTS_MODEL, "").orEmpty().trim()

    fun setTtsModel(context: Context, model: String) {
        prefs(context).edit().putString(K_TTS_MODEL, model.trim()).apply()
    }

    fun isTtsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(K_TTS_ENABLED, true)

    fun setTtsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(K_TTS_ENABLED, enabled).apply()
    }

    fun getUserName(context: Context): String =
        prefs(context).getString(K_USER_NAME, "").orEmpty().trim()

    fun setUserName(context: Context, name: String) {
        prefs(context).edit().putString(K_USER_NAME, name.trim()).apply()
    }
}
