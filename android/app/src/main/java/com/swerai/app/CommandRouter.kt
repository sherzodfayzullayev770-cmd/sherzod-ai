package com.swerai.app

import java.util.Locale

sealed class CommandAction {
    data class OpenApp(val query: String) : CommandAction()
    data class Weather(val city: String) : CommandAction()
}

data class AppEntry(val label: String, val packageName: String)

/**
 * Detects simple voice commands before a message goes to the Gemini chat:
 * "Instagram och" (open an app) and "Toshkentda havo qanday" (weather).
 */
object CommandRouter {
    private val wordRegex = Regex("[\\p{L}\\p{N}']+")

    private val openVerbs = setOf(
        "och", "oching", "ochi", "ochib", "ochsin", "ochish", "ochamiz",
        "yoq", "yoqing", "boshla", "boshlang", "tushir", "tushiring"
    )

    private val appFillers = setOf(
        "iltimos", "menga", "mening", "men", "uchun", "tez", "hozir", "endi", "shu", "bir",
        "ilovani", "ilova", "ilovasini", "ilovasi", "dasturni", "dastur", "dasturini", "dasturi",
        "qayta", "yana", "bizga", "qani", "marhamat", "ber", "bering", "ni"
    )

    private val citySkipWords = setOf(
        "bugun", "ertaga", "hozir", "endi", "kecha", "indin", "shu", "bizda", "menda",
        "ayt", "ayting", "aytib", "qanday", "qanaqa", "holati", "haqida", "menga", "iltimos",
        "tez", "bir", "nima", "shahrida", "shahar", "tumanida", "tuman", "viloyatida",
        "harorat", "harorati", "ob"
    )

    private val appAliases: Map<String, List<String>> = buildMap {
        put("kamera", listOf("camera", "kamera"))
        put("sozlamalar", listOf("settings", "sozlamalar", "sozlama"))
        put("sozlama", listOf("settings", "sozlamalar"))
        put("galereya", listOf("gallery", "photos", "rasmlar", "galereya"))
        put("rasmlar", listOf("photos", "gallery", "rasmlar"))
        put("brauzer", listOf("chrome", "browser", "brauzer"))
        put("telefon", listOf("phone", "dialer", "telefon"))
        put("qongiroq", listOf("phone", "dialer", "phone"))
        put("xabarlar", listOf("messages", "sms", "messaging", "xabarlar"))
        put("xabar", listOf("messages", "sms", "messaging"))
        put("sms", listOf("messages", "sms"))
        put("kalendar", listOf("calendar", "kalendar"))
        put("kalkulyator", listOf("calculator", "kalkulyator"))
        put("musiqa", listOf("music", "musiqa", "youtube music"))
        put("soat", listOf("clock", "soat"))
        put("kontaktlar", listOf("contacts", "kontaktlar"))
        put("fayllar", listOf("files", "fayllar", "file manager"))
        put("xarita", listOf("maps", "xarita", "google maps"))
        put("xaritalar", listOf("maps", "xarita", "google maps"))
        put("playmarket", listOf("play store", "play market", "market"))
        put("dokon", listOf("play store", "market"))
        put("pochta", listOf("gmail", "email", "pochta"))
        put("youtube", listOf("youtube"))
        put("instagram", listOf("instagram"))
        put("telegram", listOf("telegram"))
        put("whatsapp", listOf("whatsapp"))
        put("facebook", listOf("facebook"))
        put("tiktok", listOf("tiktok"))
        put("chrome", listOf("chrome"))
        put("google", listOf("google"))
    }.mapKeys { normalize(it.key) }

    fun parse(text: String): CommandAction? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val tokens = wordRegex.findAll(trimmed).map { it.value }.toList()
        if (tokens.isEmpty()) return null

        if (isWeatherCommand(tokens)) {
            return CommandAction.Weather(extractCity(tokens))
        }
        if (isOpenAppCommand(tokens)) {
            extractAppQuery(tokens)?.let { return CommandAction.OpenApp(it) }
        }
        return null
    }

    private fun isWeatherCommand(tokens: List<String>): Boolean {
        for (token in tokens) {
            val lower = token.lowercase(Locale.ROOT)
            if (lower == "obhavo" || lower == "ob") {
                if (lower == "obhavo") return true
                continue
            }
            if (lower.startsWith("havo")) return true
        }
        return false
    }

    private fun isOpenAppCommand(tokens: List<String>): Boolean =
        tokens.any { it.lowercase(Locale.ROOT) in openVerbs }

    private fun extractAppQuery(tokens: List<String>): String? {
        val verbIndex = tokens.indexOfFirst { it.lowercase(Locale.ROOT) in openVerbs }
        if (verbIndex <= 0) return null
        val words = tokens.subList(0, verbIndex).mapNotNull { raw ->
            var word = raw.trim('\'')
            if (word.length > 3 && word.lowercase(Locale.ROOT).endsWith("ni")) {
                word = word.dropLast(2)
            }
            word = word.trim('\'')
            val lower = word.lowercase(Locale.ROOT)
            if (word.length < 2 || lower in appFillers) null else word
        }
        if (words.isEmpty()) return null
        return words.joinToString(" ")
    }

    private fun extractCity(tokens: List<String>): String {
        for (token in tokens) {
            val lower = token.lowercase(Locale.ROOT)
            if (lower in citySkipWords) continue
            if (lower.startsWith("havo") || lower == "obhavo" || lower == "ob") continue
            if (lower.endsWith("da") && lower.length >= 5) {
                val stem = token.dropLast(2)
                val stemLower = stem.lowercase(Locale.ROOT)
                if (stem.length >= 3 && stemLower !in citySkipWords) {
                    return capitalize(stem)
                }
            }
        }
        for (index in tokens.indices) {
            val lower = tokens[index].lowercase(Locale.ROOT)
            if (!(lower.startsWith("havo") || lower == "obhavo")) continue
            val prev = tokens.getOrNull(index - 1)?.lowercase(Locale.ROOT) ?: continue
            if (prev in citySkipWords) continue
            if (prev.endsWith("da") && prev.length >= 5) {
                val stem = tokens[index - 1].dropLast(2)
                if (stem.length >= 3) return capitalize(stem)
            }
            if (prev.length >= 3) return capitalize(tokens[index - 1])
        }
        return "Toshkent"
    }

    fun capitalize(word: String): String {
        val trimmed = word.trim()
        if (trimmed.isEmpty()) return trimmed
        val first = trimmed.first()
        val head = if (first.isLowerCase()) first.titlecase(Locale.ROOT) else first.toString()
        return head + trimmed.drop(1).lowercase(Locale.ROOT)
    }

    fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace('’', '\'')
        .replace('ʻ', '\'')
        .replace('`', '\'')
        .replace(Regex("[^a-z0-9']"), "")
        .replace("'", "")

    /**
     * Finds the best installed app for a spoken query. Returns null when no app
     * matches closely enough.
     */
    fun matchApp(query: String, apps: List<AppEntry>): AppEntry? {
        val base = normalize(query)
        if (base.isEmpty()) return null
        val queries = mutableListOf(base)
        if (base.length > 3 && base.endsWith("ni")) queries.add(base.dropLast(2))
        for (q in queries.toList()) {
            appAliases[q]?.forEach { alias -> normalize(alias).takeIf { it.isNotEmpty() }?.let { queries.add(it) } }
        }
        val keywords = queries.distinct()
        var best: AppEntry? = null
        var bestScore = 0
        for (app in apps) {
            val label = normalize(app.label)
            val pkg = normalize(app.packageName)
            var score = 0
            for (kw in keywords) {
                if (kw.isEmpty()) continue
                val s = when {
                    label == kw -> 100
                    label.startsWith(kw) -> 80
                    label.contains(kw) -> 60
                    pkg == kw -> 90
                    pkg.contains(kw) -> 40
                    else -> 0
                }
                if (s > score) score = s
            }
            if (score > bestScore ||
                (score == bestScore && score > 0 && best != null && app.label.length < best.label.length)
            ) {
                best = app
                bestScore = score
            }
        }
        return if (bestScore > 0) best else null
    }
}
