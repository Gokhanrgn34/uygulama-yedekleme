package com.gokhanrgn.yedekleme.backup

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

object ContactsBackup {
    private val TYPES = setOf(
        "name", "phone_v2", "email_v2", "postal-address_v2", "organization", "im",
        "nickname", "note", "website", "photo", "contact_event", "relation"
    ).map { "vnd.android.cursor.item/$it" }.toSet()
    private val FIELDS = (1..14).map { "data$it" }
    private const val PHONE = "vnd.android.cursor.item/phone_v2"
    private const val EMAIL = "vnd.android.cursor.item/email_v2"
    private const val NAME = "vnd.android.cursor.item/name"

    fun export(context: Context): JSONArray {
        val contacts = LinkedHashMap<Long, LinkedHashMap<String, JSONObject>>()
        val columns = arrayOf(Data.CONTACT_ID, Data.MIMETYPE) + FIELDS + "data15"
        context.contentResolver.query(Data.CONTENT_URI, columns, null, null, Data.CONTACT_ID)
            ?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(1) ?: continue
                    if (mime !in TYPES) continue
                    val row = JSONObject().put("mimetype", mime)
                    FIELDS.forEachIndexed { i, f ->
                        val col = i + 2
                        if (!c.isNull(col)) row.put(f, c.getString(col))
                    }
                    if (mime.endsWith("/photo")) {
                        row.remove("data14") // cihaza özel fotoğraf kimliği
                        val blob = c.getBlob(columns.size - 1) ?: continue
                        row.put("data15", Base64.encodeToString(blob, Base64.NO_WRAP))
                    }
                    // Birleştirilmiş kişilerde aynı satırı iki kez yazma.
                    val key = mime + "|" + row.optString("data1") + "|" + row.optString("data2")
                    contacts.getOrPut(c.getLong(0)) { LinkedHashMap() }.putIfAbsent(key, row)
                }
            } ?: error("Rehber okunamadı.")
        return JSONArray(contacts.values.map { JSONArray(it.values) })
    }

    private fun key(rows: List<JSONObject>): String {
        val name = rows.firstOrNull { it.optString("mimetype") == NAME }?.optString("data1").orEmpty()
        val phones = rows.filter { it.optString("mimetype") == PHONE }
            .map { r -> r.optString("data1").filter { it.isDigit() || it == '+' } }.toSortedSet()
        val mails = rows.filter { it.optString("mimetype") == EMAIL }
            .map { it.optString("data1").lowercase() }.toSortedSet()
        return "$name|$phones|$mails"
    }

    /** Rehberde zaten bulunan kişileri atlar. Eklenen kişi sayısını döndürür. */
    fun restore(context: Context, data: JSONArray): Int {
        val existing = export(context).let { a ->
            (0 until a.length()).map { key(a.getJSONArray(it).objects()) }.toHashSet()
        }
        var added = 0
        for (i in 0 until data.length()) {
            val rows = data.getJSONArray(i).objects()
            if (!existing.add(key(rows))) continue
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, null)
                    .withValue(RawContacts.ACCOUNT_NAME, null)
                    .build()
            )
            rows.forEach { row ->
                val b = ContentProviderOperation.newInsert(Data.CONTENT_URI)
                    .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                    .withValue(Data.MIMETYPE, row.getString("mimetype"))
                FIELDS.forEach { f -> if (row.has(f)) b.withValue(f, row.getString(f)) }
                if (row.has("data15")) b.withValue("data15", Base64.decode(row.getString("data15"), Base64.NO_WRAP))
                ops.add(b.build())
            }
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            added++
        }
        return added
    }
}
