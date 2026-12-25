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

        return null
    }
}
