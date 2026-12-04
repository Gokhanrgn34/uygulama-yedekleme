package com.gokhanrgn.yedekleme.backup

import android.content.ContentValues
import android.content.Context
import android.provider.CallLog.Calls
import android.provider.Telephony
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.toValues(columns: Array<String>): ContentValues {
    val v = ContentValues()
    columns.forEach { c ->
        when (val x = opt(c)) {
            null -> Unit
            is Int -> v.put(c, x)
            is Long -> v.put(c, x)
            else -> v.put(c, x.toString())
        }
    }
    return v
}

object SmsBackup {
    private val COLUMNS = arrayOf("address", "body", "date", "date_sent", "type", "read", "seen")

    fun export(context: Context): JSONArray =
        JSONArray(context.queryJson(Telephony.Sms.CONTENT_URI, COLUMNS, sort = "date ASC"))

    private fun key(o: JSONObject) =
        "${o.optString("address")}|${o.optLong("date")}|${o.optInt("type")}|${o.optString("body")}"

    /** Uygulama varsayılan SMS uygulaması olmalıdır, aksi halde Android yazmayı yok sayar. */
    fun restore(context: Context, data: JSONArray): Int {
        check(Telephony.Sms.getDefaultSmsPackage(context) == context.packageName) {
            "Mesajları geri yüklemek için uygulama geçici olarak varsayılan SMS uygulaması olmalı."
        }
        val existing = export(context).objects().map(::key).toHashSet()
        var added = 0
        data.objects().filter { existing.add(key(it)) }.chunked(200).forEach { chunk ->
            added += context.contentResolver.bulkInsert(
                Telephony.Sms.CONTENT_URI,
                chunk.map { it.toValues(COLUMNS) }.toTypedArray()
            )
        }
        return added
    }
}

object CallLogBackup {
    private val COLUMNS = arrayOf(Calls.NUMBER, Calls.DATE, Calls.DURATION, Calls.TYPE, Calls.NEW)

    fun export(context: Context): JSONArray =
        JSONArray(context.queryJson(Calls.CONTENT_URI, COLUMNS, sort = "${Calls.DATE} ASC"))

    private fun key(o: JSONObject) =
        "${o.optString(Calls.NUMBER)}|${o.optLong(Calls.DATE)}|${o.optInt(Calls.TYPE)}"

    fun restore(context: Context, data: JSONArray): Int {
        val existing = export(context).objects().map(::key).toHashSet()
        var added = 0
        data.objects().filter { existing.add(key(it)) }.chunked(200).forEach { chunk ->
            added += context.contentResolver.bulkInsert(
                Calls.CONTENT_URI,
                chunk.map { it.toValues(COLUMNS) }.toTypedArray()
            )
        }
        return added
    }
}
