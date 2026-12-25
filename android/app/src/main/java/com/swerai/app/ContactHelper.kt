package com.swerai.app

import android.content.Context
import android.provider.ContactsContract

object ContactHelper {
    data class Contact(val name: String, val phone: String)

    fun findByName(context: Context, query: String): Contact? {
        if (query.isBlank()) return null
        val normalized = query.trim().lowercase()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val cursor = context.contentResolver.query(uri, projection, null, null, null) ?: return null
        cursor.use {
            var best: Contact? = null
            while (it.moveToNext()) {
                val name = it.getString(0).orEmpty()
                val phone = it.getString(1).orEmpty()
                if (name.lowercase().contains(normalized) || normalized.contains(name.lowercase())) {
                    best = Contact(name, phone)
                    break
                }
            }
            return best
        }
    }
}