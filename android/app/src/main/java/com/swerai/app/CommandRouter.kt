package com.swerai.app

import java.text.Normalizer
import java.util.Locale

sealed class CommandAction {
    data class OpenApp(val query: String) : CommandAction()
    data class Weather(val city: String) : CommandAction()
    data class Call(val contact: String) : CommandAction()
    data class Sms(val contact: String, val message: String) : CommandAction()
    data class WhatsApp(val contact: String, val message: String) : CommandAction()
    data class Alarm(val text: String) : CommandAction()
    data class Timer(val text: String) : CommandAction()
    object Music : CommandAction()
    object Time : CommandAction()
    object Battery : CommandAction()
    object VolumeUp : CommandAction()
    object VolumeDown : CommandAction()
    object FlashlightOn : CommandAction()
    object FlashlightOff : CommandAction()
    object BrightnessUp : CommandAction()
    object BrightnessDown : CommandAction()
    object WifiSettings : CommandAction()
    object BluetoothSettings : CommandAction()
    object ReadScreen : CommandAction()
    object StopListening : CommandAction()
}

data class AppEntry(val label: String, val packageName: String)

/**
 * Detects simple voice commands before a message goes to the Gemini chat:
 * "Instagram och" (open an app) and "Toshkentda havo qanday" (weather).
 *
 * App matching understands Uzbek, Russian and English names, accents and
 * apostrophes, common synonyms and known package names (for example gallery
 * apps from Google, Xiaomi, Samsung, Oppo/OnePlus and stock Android).
 */
object CommandRouter {
    private val wordRegex = Regex("[\\p{L}\\p{N}']+")

    private val openVerbs = setOf(
        "och", "oching", "ochi", "ochib", "ochsin", "ochish", "ochamiz",
        "yoq", "yoqing", "boshla", "boshlang", "tushir", "tushiring",
        "open", "launch", "start", "run",
        "открой", "откройте", "запусти", "запустите", "включи"
    )

    private val politeTail = setOf("iltimos", "bering", "ber", "qani", "menga", "tez", "hozir", "marhamat", "yana")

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

    private data class SynonymGroup(
        val words: List<String>,
        val keywords: List<String>,
        val packages: List<String>
    )

    private val synonymGroups: List<SynonymGroup> = listOf(
        SynonymGroup(
            words = listOf(
                "galereya", "gallereya", "galereyani", "rasmlar", "rasm", "suratlar", "surat",
                "photos", "photo", "gallery", "rasmlar galereyasi",
                "галерея", "фото", "изображения", "картинки", "снимки", "галерею"
            ),
            keywords = listOf("gallery", "photos", "galereya", "rasmlar", "suratlar"),
            packages = listOf(
                "com.google.android.apps.photos",
                "com.miui.gallery",
                "com.samsung.android.gallery",
                "com.coloros.gallery3d",
                "com.oneplus.gallery",
                "com.android.gallery3d",
                "com.sec.android.gallery3d",
                "com.oplus.gallery",
                "com.transsion.gallery",
                "com.huawei.photos"
            )
        ),
        SynonymGroup(
            words = listOf("kamera", "camera", "камера", "фотоаппарат"),
            keywords = listOf("camera", "kamera"),
            packages = listOf(
                "com.android.camera",
                "com.android.camera2",
                "com.google.android.GoogleCamera",
                "com.google.android.apps.camera",
                "com.miui.camera",
                "com.sec.android.app.camera",
                "com.coloros.camera",
                "com.oneplus.camera",
                "com.oplus.camera"
            )
        ),
        SynonymGroup(
            words = listOf(
                "brauzer", "browser", "chrome", "xrom", "google chrome",
                "браузер", "хром", "internet", "internet brauzeri"
            ),
            keywords = listOf("chrome", "browser", "brauzer", "firefox"),
            packages = listOf(
                "com.android.chrome",
                "org.mozilla.firefox",
                "com.sec.android.app.sbrowser",
                "com.opera.browser",
                "com.brave.browser"
            )
        ),
        SynonymGroup(
            words = listOf(
                "kalkulyator", "calculator", "калькулятор", "hisoblagich", "счеты"
            ),
            keywords = listOf("calculator", "kalkulyator"),
            packages = listOf(
                "com.google.android.calculator",
                "com.android.calculator2",
                "com.miui.calculator",
                "com.sec.android.app.popupcalculator",
                "com.coloros.calculator",
                "com.oneplus.calculator"
            )
        ),
        SynonymGroup(
            words = listOf("kalendar", "calendar", "календарь", "календар"),
            keywords = listOf("calendar", "kalendar"),
            packages = listOf(
                "com.google.android.calendar",
                "com.android.calendar",
                "com.samsung.android.calendar",
                "com.miui.calendar",
                "com.coloros.calendar"
            )
        ),
        SynonymGroup(
            words = listOf(
                "kontaktlar", "kontakt", "contacts", "contact",
                "контакты", "телефонная книга", "telefon kitobi"
            ),
            keywords = listOf("contacts", "kontaktlar", "kontakt"),
            packages = listOf(
                "com.google.android.contacts",
                "com.android.contacts",
                "com.samsung.android.app.contacts",
                "com.miui.contacts",
                "com.coloros.contacts"
            )
        ),
        SynonymGroup(
            words = listOf(
                "telefon", "qongiroq", "call", "phone", "dialer",
                "телефон", "звонок", "вызов", "набор номера"
            ),
            keywords = listOf("phone", "dialer", "telefon"),
            packages = listOf(
                "com.google.android.dialer",
                "com.android.dialer",
                "com.samsung.android.dialer",
                "com.android.contacts"
            )
        ),
        SynonymGroup(
            words = listOf(
                "xabarlar", "xabar", "sms", "messages", "messaging",
                "сообщения", "смс", "тексты"
            ),
            keywords = listOf("messages", "sms", "messaging", "xabarlar"),
            packages = listOf(
                "com.google.android.apps.messaging",
                "com.android.mms",
                "com.samsung.android.messaging",
                "com.coloros.mms"
            )
        ),
        SynonymGroup(
            words = listOf("musiqa", "music", "музыка", "музыкальный плеер", "mp3"),
            keywords = listOf("music", "musiqa", "spotify"),
            packages = listOf(
                "com.google.android.apps.youtube.music",
                "com.spotify.music",
                "com.miui.player",
                "com.sec.android.app.music",
                "com.coloros.music"
            )
        ),
        SynonymGroup(
            words = listOf("video", "pleyer", "player", "видео", "видеоплеер", "плеер"),
            keywords = listOf("video", "player", "pleyer", "vlc"),
            packages = listOf(
                "com.google.android.videos",
                "com.mxtech.videoplayer.ad",
                "org.videolan.vlc",
                "com.miui.video"
            )
        ),
        SynonymGroup(
            words = listOf("sozlamalar", "sozlama", "settings", "настройки", "параметры"),
            keywords = listOf("settings", "sozlamalar", "sozlama"),
            packages = listOf("com.android.settings")
        ),
        SynonymGroup(
            words = listOf(
                "vs code", "vscode", "vs code ni", "code", "dastur", "dasturlash",
                "kod", "kod yozish", "редактор кода", "код редактор", "visual studio code"
            ),
            keywords = listOf("vs code", "vscode", "code", "dastur"),
            packages = listOf(
                "com.vscode.android",
                "com.codeeditor",
                "com.aide.ui"
            )
        ),
        SynonymGroup(
            words = listOf(
                "fayllar", "fayl", "files", "file manager",
                "файлы", "проводник", "файловый менеджер"
            ),
            keywords = listOf("files", "file manager", "fayllar"),
            packages = listOf(
                "com.google.android.documentsui",
                "com.android.documentsui",
                "com.miui.fileexplorer",
                "com.sec.android.app.myfiles",
                "com.coloros.filemanager",
                "com.oneplus.filemanager"
            )
        ),
        SynonymGroup(
            words = listOf(
                "xarita", "xaritalar", "maps", "карты", "карта", "навигатор", "google maps"
            ),
            keywords = listOf("maps", "xarita", "xaritalar"),
            packages = listOf(
                "com.google.android.apps.maps",
                "com.yandex.yandexnavi",
                "com.yandex.maps"
            )
        ),
        SynonymGroup(
            words = listOf(
                "play market", "playmarket", "play store", "market", "dokon",
                "плей маркет", "магазин приложений", "google play"
            ),
            keywords = listOf("play store", "market", "playmarket"),
            packages = listOf("com.android.vending")
        ),
        SynonymGroup(
            words = listOf("pochta", "gmail", "email", "mail", "почта", "почтовый клиент"),
            keywords = listOf("gmail", "pochta", "mail", "email"),
            packages = listOf(
                "com.google.android.gm",
                "com.android.email",
                "com.samsung.android.email.provider",
                "com.miui.email"
            )
        ),
        SynonymGroup(
            words = listOf("soat", "clock", "часы", "будильник"),
            keywords = listOf("clock", "soat"),
            packages = listOf(
                "com.google.android.deskclock",
                "com.android.deskclock",
                "com.miui.clock",
                "com.sec.android.app.clockpackage"
            )
        ),
        SynonymGroup(
            words = listOf("obhavo", "ob havo", "weather", "погода"),
            keywords = listOf("weather", "obhavo"),
            packages = listOf(
                "com.google.android.apps.weather",
                "com.sec.android.daemonapp",
                "com.miui.weather2"
            )
        ),
        SynonymGroup(
            words = listOf("youtube", "you tube", "yutub", "yu tub", "yutube", "ютуб", "ютьюб"),
            keywords = listOf("youtube"),
            packages = listOf("com.google.android.youtube")
        ),
        SynonymGroup(
            words = listOf("instagram", "insta", "instogram", "инстаграм"),
            keywords = listOf("instagram"),
            packages = listOf("com.instagram.android")
        ),
        SynonymGroup(
            words = listOf("telegram", "telegramm", "telega", "телеграм", "телега"),
            keywords = listOf("telegram"),
            packages = listOf(
                "org.telegram.messenger",
                "org.telegram.messenger.web",
                "org.telegram.plus"
            )
        ),
        SynonymGroup(
            words = listOf("whatsapp", "whats app", "vatsap", "vatsapp", "votsap", "ватсап", "вотсап"),
            keywords = listOf("whatsapp"),
            packages = listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        SynonymGroup(
            words = listOf("facebook", "feysbuk", "fesbuk", "фейсбук", "fb"),
            keywords = listOf("facebook"),
            packages = listOf("com.facebook.katana", "com.facebook.lite")
        ),
        SynonymGroup(
            words = listOf("tiktok", "tik tok", "tiktok", "тикток"),
            keywords = listOf("tiktok"),
            packages = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
        ),
        SynonymGroup(
            words = listOf("google", "гугл", "google app"),
            keywords = listOf("google"),
            packages = listOf("com.google.android.googlequicksearchbox")
        ),
        SynonymGroup(
            words = listOf("zoom", "зум"),
            keywords = listOf("zoom"),
            packages = listOf("us.zoom.videomeetings")
        ),
        SynonymGroup(
            words = listOf("spotify", "спотифай"),
            keywords = listOf("spotify"),
            packages = listOf("com.spotify.music")
        ),
        SynonymGroup(
            words = listOf("capcut", "кэпкат", "капкат"),
            keywords = listOf("capcut"),
            packages = listOf("com.lemon.lvoverseas", "com.lemon.lv")
        )
    )

    private val groupByWord: Map<String, SynonymGroup> by lazy {
        val map = mutableMapOf<String, SynonymGroup>()
        for (group in synonymGroups) {
            for (word in group.words) {
                val n = normalize(word)
                if (n.isNotEmpty()) map.putIfAbsent(n, group)
            }
            for (kw in group.keywords) {
                val n = normalize(kw)
                if (n.isNotEmpty()) map.putIfAbsent(n, group)
            }
        }
        map
    }

    private val appAliases: Map<String, List<String>> by lazy {
        val map = mutableMapOf<String, MutableList<String>>()
        for (group in synonymGroups) {
            val kws = group.keywords.map { normalize(it) }.filter { it.isNotEmpty() }
            for (word in group.words) {
                val n = normalize(word)
                if (n.isEmpty()) continue
                val list = map.getOrPut(n) { mutableListOf() }
                for (kw in kws) if (kw !in list) list.add(kw)
            }
        }
        map
    }

    private val knownWords: Set<String> by lazy { groupByWord.keys.toSet() }

    fun parse(text: String): CommandAction? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val tokens = wordRegex.findAll(trimmed).map { it.value }.toList()
        if (tokens.isEmpty()) return null

        parseVoiceCommand(trimmed, tokens)?.let { return it }

        if (isWeatherCommand(tokens)) {
            return CommandAction.Weather(extractCity(tokens))
        }
        parseOpenApp(tokens)?.let { return CommandAction.OpenApp(it) }
        return null
    }

    // ----- Jarvis-style voice commands -------------------------------------

    private val stopWords = setOf("toxta", "toxda", "bas", "stop", "tuxta")
    private val callWords = setOf("qongiroq", "call")
    private val smsWords = setOf("sms", "smsp")
    private val waWords = setOf("whatsapp", "vatsap", "vatsapp")
    private val alarmWords = setOf("eslat", "eslatma", "eslatib", "budilnik", "alarm")
    private val musicWords = setOf("musiqa", "music")
    private val nameParticles = listOf("ga", "ka", "qa", "ni", "dan", "ning")
    private val messageFillers = setOf("xabar", "habar", "yoz", "yubor", "yuboring", "deb")

    /** Removes the Uzbek case suffix from a spoken name: "Sherzodga" -> "Sherzod". */
    private fun cleanName(raw: String): String {
        var word = raw.trim('\'', ' ', ',', '.')
        val lower = word.lowercase(Locale.ROOT)
        for (suffix in nameParticles) {
            if (word.length > suffix.length + 2 && lower.endsWith(suffix)) {
                word = word.dropLast(suffix.length)
                break
            }
        }
        return word.trim('\'', ' ', ',', '.')
    }

    private fun nameBefore(tokens: List<String>, index: Int): String {
        val parts = tokens.subList(0, index).filter {
            val n = normalize(it)
            n.isNotEmpty() && n !in politeTail && n !in smsWords && n !in waWords
        }
        if (parts.isEmpty()) return ""
        return cleanName(parts.joinToString(" "))
    }

    private fun messageAfter(tokens: List<String>, index: Int, text: String): String {
        val colon = text.indexOf(':')
        if (colon >= 0) {
            val rest = text.substring(colon + 1).trim()
            if (rest.isNotEmpty()) return rest
        }
        val parts = tokens.drop(index + 1).filter { normalize(it) !in messageFillers }
        return parts.joinToString(" ").trim()
    }

    private fun parseVoiceCommand(text: String, tokens: List<String>): CommandAction? {
        val lower = tokens.map { normalize(it) }
        if (lower.size <= 3 && lower.any { it in stopWords }) return CommandAction.StopListening

        if (lower.any { it == "ekran" || it == "ekranda" || it == "ekrandagi" || it == "screen" } &&
            lower.any { it == "oqi" || it == "oqib" || it == "oq" || it == "read" }
        ) {
            return CommandAction.ReadScreen
        }

        if (lower.any { it in musicWords } && lower.size <= 6) return CommandAction.Music

        val alarmIndex = lower.indexOfFirst { it in alarmWords }
        if (alarmIndex >= 0) return CommandAction.Alarm(text)

        val callIndex = lower.indexOfFirst { it in callWords }
        if (callIndex >= 1) {
            val name = nameBefore(tokens, callIndex)
            if (name.isNotBlank()) return CommandAction.Call(name)
        }

        val waIndex = lower.indexOfFirst { it in waWords }
        if (waIndex >= 0) {
            val name = nameBefore(tokens, waIndex)
            if (name.isNotBlank()) {
                return CommandAction.WhatsApp(name, messageAfter(tokens, waIndex, text))
            }
        }

        val smsIndex = lower.indexOfFirst { it in smsWords }
        if (smsIndex >= 0) {
            val name = nameBefore(tokens, smsIndex)
            if (name.isNotBlank()) {
                return CommandAction.Sms(name, messageAfter(tokens, smsIndex, text))
            }
        }

        if (lower.size <= 5 &&
            lower.any { it == "vaqt" || it == "soat" || it == "time" } &&
            lower.any { it == "necha" || it == "nechchi" || it == "qancha" }
        ) {
            return CommandAction.Time
        }

        // Battery
        if (lower.any { it == "batareya" || it == "battery" || it == "zaryad" }) {
            return CommandAction.Battery
        }

        // Volume
        if (lower.any { it == "ovoz" || it == "volume" || it == "tovush" }) {
            if (lower.any { it == "oshir" || it == "ko'tar" || it == "baland" || it == "up" }) {
                return CommandAction.VolumeUp
            }
            if (lower.any { it == "pasaytir" || it == "pasay" || it == "past" || it == "down" }) {
                return CommandAction.VolumeDown
            }
        }

        // Flashlight
        if (lower.any { it == "chiroq" || it == "fonar" || it == "flashlight" || it == "torch" }) {
            if (lower.any { it == "yoq" || it == "yoqing" || it == "on" }) return CommandAction.FlashlightOn
            if (lower.any { it == "o'chir" || it == "ochir" || it == "off" }) return CommandAction.FlashlightOff
        }

        // Brightness
        if (lower.any { it == "yorug'lik" || it == "yoruglik" || it == "brightness" || it == "ekran" }) {
            if (lower.any { it == "oshir" || it == "ko'tar" || it == "baland" }) return CommandAction.BrightnessUp
            if (lower.any { it == "pasaytir" || it == "pasay" || it == "past" }) return CommandAction.BrightnessDown
        }

        // Wi-Fi settings
        if (lower.any { it == "wifi" || it == "wi" || it == "wi-fi" }) {
            return CommandAction.WifiSettings
        }

        // Bluetooth settings
        if (lower.any { it == "bluetooth" }) {
            return CommandAction.BluetoothSettings
        }

        // Timer
        if (lower.any { it == "taymer" || it == "timer" }) {
            return CommandAction.Timer(text)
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

    /**
     * An open command must be short, with the verb near the end and an app
     * name or synonym before it. "Eshikni och" is not an app command.
     */
    private fun parseOpenApp(tokens: List<String>): String? {
        if (tokens.size > 6) return null
        val lowers = tokens.map { it.lowercase(Locale.ROOT) }
        val verbIndex = lowers.indexOfFirst { it in openVerbs }
        if (verbIndex <= 0) return null
        val tail = lowers.subList(verbIndex + 1, lowers.size)
        if (tail.any { it !in politeTail }) return null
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
        val query = words.joinToString(" ")
        return if (isKnownAppQuery(query)) query else null
    }

    /**
     * Like parseOpenApp, but accepts any app name, even one missing from the
     * built-in dictionary. Used for spoken commands after the wake word.
     */
    fun openQueryLoose(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val tokens = wordRegex.findAll(trimmed).map { it.value }.toList()
        if (tokens.isEmpty() || tokens.size > 7) return null
        val lowers = tokens.map { normalize(it) }
        val verbIndex = lowers.indexOfFirst { it in openVerbs }
        if (verbIndex <= 0) return null
        val tail = lowers.subList(verbIndex + 1, lowers.size)
        if (tail.any { it !in politeTail }) return null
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

    fun isKnownAppQuery(query: String): Boolean {
        val words = queryWords(query)
        if (words.isEmpty()) return false
        if (words.any { it in knownWords }) return true
        return words.joinToString("") in knownWords
    }

    private fun queryWords(query: String): List<String> {
        val result = mutableListOf<String>()
        val base = normalize(query)
        if (base.isNotEmpty()) {
            result.add(base)
            if (base.length > 3 && base.endsWith("ni")) result.add(base.dropLast(2))
        }
        val raw = wordRegex.findAll(query).map { normalize(it.value) }.filter { it.isNotEmpty() }.toList()
        for (w in raw) {
            if (w !in result) result.add(w)
            if (w.length > 3 && w.endsWith("ni")) {
                val stem = w.dropLast(2)
                if (stem !in result) result.add(stem)
            }
        }
        return result
    }

    private fun groupForWord(word: String): SynonymGroup? = groupByWord[word]

    /** Known package names for a spoken app name (used as a fallback and for visibility). */
    fun knownPackages(query: String): List<String> {
        val result = linkedSetOf<String>()
        for (w in queryWords(query)) {
            groupForWord(w)?.let { result.addAll(it.packages) }
        }
        return result.toList()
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

    /** Rough sound key: drops vowels, folds w/v, so "yutub" and "youtube" match. */
    private fun soundSkeleton(value: String): String {
        val sb = StringBuilder()
        for (ch in value.lowercase(Locale.ROOT)) {
            if (ch !in 'a'..'z' && ch !in '0'..'9') continue
            if (ch in "aeiou") continue
            val c = if (ch == 'w') 'v' else ch
            if (sb.isEmpty() || sb.last() != c) sb.append(c)
        }
        return sb.toString()
    }

    /** Lowercase, removes accents and apostrophes, keeps letters and digits (Latin and Cyrillic). */
    fun normalize(value: String): String {
        val lowered = transliterateCyrillic(value).lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('ʻ', '\'')
            .replace('`', '\'')
        val folded = Normalizer.normalize(lowered, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return folded.replace(Regex("[^\\p{L}\\p{N}]"), "")
    }

    private val CYRILLIC_MAP = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
        'ё' to "yo", 'ж' to "j", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k",
        'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "x", 'ц' to "ts",
        'ч' to "ch", 'ш' to "sh", 'щ' to "sh", 'ъ' to "", 'ы' to "i", 'ь' to "",
        'э' to "e", 'ю' to "yu", 'я' to "ya", 'ў' to "o", 'ғ' to "g", 'қ' to "q",
        'ҳ' to "h"
    )

    /** Turns Russian/Cyrillic speech results into Latin so Uzbek commands still match. */
    fun transliterateCyrillic(value: String): String {
        if (value.none { it in '\u0400'..'\u04FF' }) return value
        val sb = StringBuilder()
        for (ch in value) {
            val lower = ch.lowercaseChar()
            val mapped = CYRILLIC_MAP[lower]
            if (mapped == null) {
                sb.append(ch)
            } else if (ch.isUpperCase()) {
                sb.append(mapped.replaceFirstChar { it.uppercaseChar() })
            } else {
                sb.append(mapped)
            }
        }
        return sb.toString()
    }

    /**
     * Finds the best installed app for a spoken query. Order of preference:
     * exact label, label prefix, label substring, package match, known
     * packages from the synonym dictionary. Returns null when nothing fits.
     */
    fun matchApp(query: String, apps: List<AppEntry>): AppEntry? {
        val words = queryWords(query)
        if (words.isEmpty()) return null
        val queries = mutableListOf<String>()
        for (w in words) if (w !in queries) queries.add(w)
        for (q in queries.toList()) {
            appAliases[q]?.forEach { alias ->
                val n = normalize(alias)
                if (n.isNotEmpty() && n !in queries) queries.add(n)
            }
        }
        val keywords = queries.distinct()
        val knownPackages = knownPackages(query).toSet()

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
                    label.startsWith(kw) -> 90
                    kw.length >= 3 && label.contains(kw) -> 80
                    pkg == kw -> 85
                    kw.length >= 4 && pkg.contains(kw) -> 40
                    kw.length >= 4 && label.length >= 4 && soundSkeleton(kw) == soundSkeleton(label) -> 85
                    kw.length >= 4 && label.length >= 4 && soundSkeleton(label).startsWith(soundSkeleton(kw)) -> 82
                    else -> 0
                }
                if (s > score) score = s
            }
            if (app.packageName in knownPackages && score < 75) score = 75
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
