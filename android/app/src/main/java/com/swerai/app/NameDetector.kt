package com.swerai.app

/**
 * Small optional helper that detects the user's name from Uzbek phrases like
 * "Mening ismim Sherzod" or a short answer right after SWER-AI asks for it.
 */
object NameDetector {
    private val patterns = listOf(
        Regex("(?:mening\\s+)?ismim\\s*[-—:,]?\\s*([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+)", RegexOption.IGNORE_CASE),
        Regex("\\bmen\\s+([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+?)(?:man|miz)\\b", RegexOption.IGNORE_CASE),
        Regex("meni\\s+([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+)\\s+deb\\s+chaqir", RegexOption.IGNORE_CASE),
        Regex("([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+)\\s+deb\\s+chaqir", RegexOption.IGNORE_CASE),
        Regex("chaqir\\s+(?:meni\\s+)?([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+)", RegexOption.IGNORE_CASE),
        Regex("(?:ismim|nomim)\\s*[-—:,]?\\s*([A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+)", RegexOption.IGNORE_CASE)
    )

    private val stopwords = setOf(
        "yoq", "yo'q", "bilmayman", "aytmayman", "aytaman", "keyin", "hozir", "sen",
        "siz", "men", "u", "bu", "ha", "ok", "xop", "yaxshi", "rahmat", "salom",
        "assalomu", "alaykum", "kim", "nima", "qanday", "ishlamaydi", "kerak",
        "freebuff", "foydalanuvchi", "user"
    )

    private val wordRegex = Regex("[A-Za-zÀ-ÖØ-öø-ÿʻ'’\\-]+")

    fun detect(text: String, awaitingName: Boolean): String? {
        for (pattern in patterns) {
            val match = pattern.find(text) ?: continue
            clean(match.groupValues[1])?.let { return it }
        }
        if (awaitingName) {
            val words = wordRegex.findAll(text).map { it.value }.toList()
            if (words.size in 1..3) {
                return clean(words[0])
            }
        }
        return null
    }

    private fun clean(raw: String): String? {
        val name = raw.trim(' ', '-', '—', ':', ',', '\'', '’', '"')
        if (name.isEmpty() || name.lowercase() in stopwords) return null
        return name.replaceFirstChar { char ->
            if (char.isLowerCase()) char.titlecase() else char.toString()
        }
    }
}
