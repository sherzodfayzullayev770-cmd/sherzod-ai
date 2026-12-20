package com.swerai.app

import android.util.Base64

internal fun decodeBase64(data: String): ByteArray {
    val clean = data.trim()
    val bytes: ByteArray? = try {
        Base64.decode(clean, Base64.DEFAULT)
    } catch (_: Exception) {
        null
    }
    if (bytes != null && bytes.isNotEmpty()) return bytes
    val urlSafe: ByteArray? = try {
        Base64.decode(clean, Base64.URL_SAFE)
    } catch (_: Exception) {
        null
    }
    if (urlSafe != null && urlSafe.isNotEmpty()) return urlSafe
    throw GeminiException("Gemini ovozi noto'g'ri formatda (base64)")
}
