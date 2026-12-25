package com.swerai.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import java.net.URLEncoder

data class ContactMatch(val name: String, val number: String)

/**
 * Finds phone contacts by the name the user said, then starts a call,
 * an SMS or a WhatsApp chat.
 */
object ContactHelper {

    fun find(context: Context, query: String): List<ContactMatch> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val found = LinkedHashMap<String, ContactMatch>()
        try {
            val uri = Uri.withAppendedPath(
                ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
                Uri.encode(q)
            )
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )
            cursor?.use { c ->
                while (c.moveToNext() && found.size < 6) {
                    val name = c.getString(0) ?: continue
                    val number = c.getString(1) ?: continue
                    val key = number.replace(Regex("[^0-9+]"), "")
                    if (key.isNotEmpty() && !found.containsKey(key)) {
                        found[key] = ContactMatch(name, number)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return found.values.toList()
    }

    fun canCall(context: Context): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CALL_PHONE
    ) == PackageManager.PERMISSION_GRANTED

    fun canSms(context: Context): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.SEND_SMS
    ) == PackageManager.PERMISSION_GRANTED

    fun dial(context: Context, number: String): Boolean {
        return try {
            val uri = Uri.parse("tel:" + Uri.encode(number))
            val intent = if (canCall(context)) {
                Intent(Intent.ACTION_CALL, uri)
            } else {
                Intent(Intent.ACTION_DIAL, uri)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendSms(context: Context, number: String, message: String): Boolean {
        if (message.isBlank()) return false
        return try {
            if (canSms(context)) {
                val manager = if (android.os.Build.VERSION.SDK_INT >= 31) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
                manager?.sendTextMessage(number, null, message, null, null)
                true
            } else {
                val uri = Uri.parse("smsto:" + Uri.encode(number))
                val intent = Intent(Intent.ACTION_SENDTO, uri)
                intent.putExtra("sms_body", message)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openWhatsApp(context: Context, number: String, message: String): Boolean {
        val digits = number.replace(Regex("[^0-9]"), "")
        if (digits.isEmpty()) return false
        val encoded = if (message.isBlank()) "" else "?text=" + URLEncoder.encode(message, "UTF-8")
        val url = "https://wa.me/$digits$encoded"
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
