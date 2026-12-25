package com.swerai.app

import android.content.Context

/**
 * Simple on-device storage. The Gemini API key is never hardcoded and is
 * stored only in this app's private SharedPreferences.
 */
object Prefs {
    private const val FILE_NAME = "swer_ai_prefs"
    private const val K_API_KEY = "gemini_api_key"
    private const val K_API_KEY_OPENAI = "openai_api_key"
    private const val K_API_KEY_DEEPSEEK = "deepseek_api_key"
    private const val K_API_KEY_CLAUDE = "claude_api_key"
    private const val K_API_KEY_OPENROUTER = "openrouter_api_key"
    private const val K_API_KEY_GROQ = "groq_api_key"
    private const val K_PROVIDER = "ai_provider"
    private const val K_MODEL_OPENAI = "openai_model"
    private const val K_MODEL_DEEPSEEK = "deepseek_model"
    private const val K_MODEL_CLAUDE = "claude_model"
    private const val K_MODEL_OPENROUTER = "openrouter_model"
    private const val K_MODEL_GROQ = "groq_model"
    private const val K_TTS_ENABLED = "tts_enabled"
    private const val K_USER_NAME = "user_name"
    private const val K_MODEL = "gemini_model"
    private const val K_VOICE_MODE = "voice_mode"
    private const val K_TTS_VOICE = "tts_voice"
    private const val K_TTS_MODEL = "tts_model"
    private const val K_CONTINUOUS_VOICE = "continuous_voice"
    private const val K_WAKE_WORD = "wake_word_enabled"

    const val VOICE_GEMINI = "gemini"
    const val VOICE_PHONE = "phone"

    const val PROVIDER_GEMINI = "gemini"
    const val PROVIDER_OPENAI = "openai"
    const val PROVIDER_DEEPSEEK = "deepseek"
    const val PROVIDER_CLAUDE = "claude"
    const val PROVIDER_OPENROUTER = "openrouter"
    const val PROVIDER_GROQ = "groq"

    fun getProvider(context: Context): String {
        val value = prefs(context).getString(K_PROVIDER, PROVIDER_GEMINI).orEmpty()
        return when (value) {
            PROVIDER_OPENAI, PROVIDER_DEEPSEEK, PROVIDER_CLAUDE, PROVIDER_OPENROUTER, PROVIDER_GROQ -> value
            else -> PROVIDER_GEMINI
        }
    }

    fun setProvider(context: Context, provider: String) {
        val value = when (provider) {
            PROVIDER_OPENAI, PROVIDER_DEEPSEEK, PROVIDER_CLAUDE, PROVIDER_OPENROUTER, PROVIDER_GROQ -> provider
            else -> PROVIDER_GEMINI
        }
        prefs(context).edit().putString(K_PROVIDER, value).apply()
    }

    fun getApiKeyFor(context: Context, provider: String): String = when (provider) {
        PROVIDER_OPENAI -> prefs(context).getString(K_API_KEY_OPENAI, "").orEmpty().trim()
        PROVIDER_DEEPSEEK -> prefs(context).getString(K_API_KEY_DEEPSEEK, "").orEmpty().trim()
        PROVIDER_CLAUDE -> prefs(context).getString(K_API_KEY_CLAUDE, "").orEmpty().trim()
        PROVIDER_OPENROUTER -> prefs(context).getString(K_API_KEY_OPENROUTER, "").orEmpty().trim()
        PROVIDER_GROQ -> prefs(context).getString(K_API_KEY_GROQ, "").orEmpty().trim()
        else -> getApiKey(context)
    }

    fun setApiKeyFor(context: Context, provider: String, key: String) {
        val editor = prefs(context).edit()
        when (provider) {
            PROVIDER_OPENAI -> editor.putString(K_API_KEY_OPENAI, key.trim())
            PROVIDER_DEEPSEEK -> editor.putString(K_API_KEY_DEEPSEEK, key.trim())
            PROVIDER_CLAUDE -> editor.putString(K_API_KEY_CLAUDE, key.trim())
            PROVIDER_OPENROUTER -> editor.putString(K_API_KEY_OPENROUTER, key.trim())
            PROVIDER_GROQ -> editor.putString(K_API_KEY_GROQ, key.trim())
            else -> editor.putString(K_API_KEY, key.trim())
        }
        editor.apply()
    }

    fun clearApiKeyFor(context: Context, provider: String) {
        setApiKeyFor(context, provider, "")
    }

    fun getModelFor(context: Context, provider: String): String = when (provider) {
        PROVIDER_OPENAI -> prefs(context).getString(K_MODEL_OPENAI, "").orEmpty().trim()
        PROVIDER_DEEPSEEK -> prefs(context).getString(K_MODEL_DEEPSEEK, "").orEmpty().trim()
        PROVIDER_CLAUDE -> prefs(context).getString(K_MODEL_CLAUDE, "").orEmpty().trim()
        PROVIDER_OPENROUTER -> prefs(context).getString(K_MODEL_OPENROUTER, "").orEmpty().trim()
        PROVIDER_GROQ -> prefs(context).getString(K_MODEL_GROQ, "").orEmpty().trim()
        else -> getModel(context)
    }

    fun setModelFor(context: Context, provider: String, model: String) {
        val editor = prefs(context).edit()
        when (provider) {
            PROVIDER_OPENAI -> editor.putString(K_MODEL_OPENAI, model.trim())
            PROVIDER_DEEPSEEK -> editor.putString(K_MODEL_DEEPSEEK, model.trim())
            PROVIDER_CLAUDE -> editor.putString(K_MODEL_CLAUDE, model.trim())
            PROVIDER_OPENROUTER -> editor.putString(K_MODEL_OPENROUTER, model.trim())
            PROVIDER_GROQ -> editor.putString(K_MODEL_GROQ, model.trim())
            else -> editor.putString(K_MODEL, model.trim())
        }
        editor.apply()
    }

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

    /** After a spoken answer SWER-AI listens again, like a phone call. */
    fun isContinuousVoice(context: Context): Boolean =
        prefs(context).getBoolean(K_CONTINUOUS_VOICE, true)

    fun setContinuousVoice(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(K_CONTINUOUS_VOICE, enabled).apply()
    }

    /** "SWER" wake word listening in the background. */
    fun isWakeWordEnabled(context: Context): Boolean =
        prefs(context).getBoolean(K_WAKE_WORD, false)

    fun setWakeWordEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(K_WAKE_WORD, enabled).apply()
    }
}
