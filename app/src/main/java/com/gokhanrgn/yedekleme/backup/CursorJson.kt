package com.gokhanrgn.yedekleme.backup

import android.content.Context
import android.database.Cursor
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

fun Context.queryJson(
    uri: Uri,
    columns: Array<String>,
    selection: String? = null,
    args: Array<String>? = null,
    sort: String? = null
): List<JSONObject> {
    val cursor = contentResolver.query(uri, columns, selection, args, sort)
        ?: error("Veri okunamadı: $uri")
    return cursor.use { c ->
        val out = ArrayList<JSONObject>(c.count)
        while (c.moveToNext()) {
            val o = JSONObject()
            columns.forEachIndexed { i, name ->
                when (c.getType(i)) {
                    Cursor.FIELD_TYPE_NULL, Cursor.FIELD_TYPE_BLOB -> Unit
                    Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                    else -> o.put(name, c.getString(i))
                }
            }
            out.add(o)
        }
        out
    }
}

fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
