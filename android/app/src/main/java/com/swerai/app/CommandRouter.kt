package com.swerai.app

import java.text.Normalizer
import java.util.Locale

sealed class CommandAction {
    data class OpenApp(val query: String) : CommandAction()
    data class Weather(val city: String) : CommandAction()
    data class CallContact(val name: String) : CommandAction()
    data class SendSms(val contact: String, val message: String) : CommandAction()
    data class SendWhatsApp(val contact: String, val message: String) : CommandAction()
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : CommandAction()
    data class SetReminder(val text: String) : CommandAction()
    data class PlayMusic(val query: String) : CommandAction()
    data class WebSearch(val query: String) : CommandAction()
    object ReadScreen : CommandAction()
    object StopConversation : CommandAction()
    object TimeNow : CommandAction()
}

data class AppEntry(val label: String, val packageName: String)

object CommandRouter {
    private val wordRegex = Regex("[\\p{L}\\p{N}']+")

    private val openVerbs = setOf(
        "och", "oching", "ochi", "ochib", "ochsin", "ochish", "ochamiz",
        "yoq", "yoqing", "boshla", "boshlang", "tushir", "tushiring"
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
            words = listOf("youtube", "ютуб", "ютьюб"),
            keywords = listOf("youtube"),
            packages = listOf("com.google.android.youtube")
        ),
        SynonymGroup(
            words = listOf("instagram", "инстаграм", "insta"),
            keywords = listOf("instagram"),
            packages = listOf("com.instagram.android")
        ),
        SynonymGroup(
            words = listOf("telegram", "телеграм", "телега"),
            keywords = listOf("telegram"),
            packages = listOf(
                "org.telegram.messenger",
                "org.telegram.messenger.web",
                "org.telegram.plus"
            )
        ),
        SynonymGroup(
            words = listOf("whatsapp", "ватсап", "вотсап", "whats app"),
            keywords = listOf("whatsapp"),
            packages = listOf("com.whatsapp", "com.whatsapp.w4b")
        ),
        SynonymGroup(
            words = listOf("facebook", "фейсбук", "fb"),
            keywords = listOf("facebook"),
            packages = listOf("com.facebook.katana", "com.facebook.lite")
        ),
        SynonymGroup(
            words = listOf("tiktok", "тикток", "tik tok"),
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
        val lower = trimmed.lowercase()
        val tokens = wordRegex.findAll(trimmed).map { it.value }.toList()
        if (tokens.isEmpty()) return null

        if (lower == "to'xta" || lower == "bas" || lower == "stop" || lower == "yetar") {
            return CommandAction.StopConversation
        }
        if (lower.contains("soat necha") || lower.contains("vaqt necha") || lower == "vaqt" || lower == "soat") {
            return CommandAction.TimeNow
        }
        if (lower.contains("ekrandagi") && (lower.contains("o'qi") || lower.contains("oqib ber") || lower.contains("tushuntir"))) {
            return CommandAction.ReadScreen
        }
        val callMatch = Regex("(.+?)ga\\s+qo['’]?ng['’]?iroq", RegexOption.IGNORE_CASE).find(trimmed)
        if (callMatch != null) {
            return CommandAction.CallContact(callMatch.groupValues[1].trim())
        }
        if (lower.startsWith("qo'ng'iroq") || lower.startsWith("qongiroq")) {
            val name = trimmed.substringAfter(" ").trim()
            if (name.isNotEmpty()) return CommandAction.CallContact(name)
        }
        val smsMatch = Regex("(.+?)ga\\s+sms", RegexOption.IGNORE_CASE).find(trimmed)
            ?: Regex("(.+?)ga\\s+xabar", RegexOption.IGNORE_CASE).find(trimmed)
        if (smsMatch != null && (lower.contains("sms") || lower.contains("xabar yubor") || lower.contains("xabar jo'nat"))) {
            val contact = smsMatch.groupValues[1].trim()
            val msg = trimmed.substringAfter(":", "").trim().ifBlank { trimmed.substringAfter(contact).trim() }
            return CommandAction.SendSms(contact, msg)
        }
        if (lower.contains("whatsapp") || lower.contains("vatsap") || lower.contains("watsapp")) {
            val contact = trimmed.replace(Regex("whatsapp|vatsap|watsapp", RegexOption.IGNORE_CASE), "").trim()
            return CommandAction.SendWhatsApp(contact, "")
        }
        if (lower.contains("eslat") || lower.contains("budilnik") || lower.contains("alarm")) {
            val timeMatch = Regex("(\\d{1,2})(?:[:.](\\d{2}))?").find(trimmed)
            if (timeMatch != null && (lower.contains("soat") || lower.contains(":"))) {
                val h = timeMatch.groupValues[1].toIntOrNull() ?: 0
                val m = timeMatch.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
                return CommandAction.SetAlarm(h, m, trimmed)
            }
            return CommandAction.SetReminder(trimmed)
        }
        if (lower.contains("musiqa") || lower.contains("qo'shiq") || lower.contains("qoshiq")) {
            val q = trimmed.replace(Regex("musiqa|qo'shiq|qoshiq|qo'y|o'ynat", RegexOption.IGNORE_CASE), "").trim()
            return CommandAction.PlayMusic(q.ifBlank { trimmed })
        }
        if (lower.contains("qidir") || lower.contains("search") || lower.contains("google")) {
            val q = trimmed.replace(Regex("qidir|search|google", RegexOption.IGNORE_CASE), "").trim()
            if (q.isNotEmpty()) return CommandAction.WebSearch(q)
        }

        if (isWeatherCommand(tokens)) {
            return CommandAction.Weather(extractCity(tokens))
        }
        parseOpenApp(tokens)?.let { return CommandAction.OpenApp(it) }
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

    fun normalize(value: String): String {
        val lowered = value.lowercase(Locale.ROOT)
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('ʻ', '\'')
            .replace('`', '\'')
        val folded = Normalizer.normalize(lowered, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        return folded.replace(Regex("[^\\p{L}\\p{N}]"), "")
    }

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
