package com.gokhanrgn.yedekleme.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var categories: Set<Category>
        get() = (sp.getStringSet("categories", null)
            ?.mapNotNull { name -> Category.entries.find { it.name == name } }?.toSet()
            ?: setOf(Category.CONTACTS, Category.SMS, Category.CALLS, Category.CALENDAR))
            .filter { it in Category.available }.toSet()
        set(v) = sp.edit().putStringSet("categories", v.map { it.name }.toSet()).apply()

    /** Günlük otomatik yedekleme saatleri, "HH:mm". */
    var times: Set<String>
        get() = sp.getStringSet("times", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("times", v).apply()

    var wifiOnly: Boolean
        get() = sp.getBoolean("wifiOnly", true)
        set(v) = sp.edit().putBoolean("wifiOnly", v).apply()

    /** 0 = hiçbir eski yedek silinmez. */
    var keepCount: Int
        get() = sp.getInt("keepCount", 0)
        set(v) = sp.edit().putInt("keepCount", v).apply()

    /** 0 = sistem, 1 = açık, 2 = koyu */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()

    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamicColor", false)
        set(v) = sp.edit().putBoolean("dynamicColor", v).apply()

    var driveConnected: Boolean
        get() = sp.getBoolean("driveConnected", false)
        set(v) = sp.edit().putBoolean("driveConnected", v).apply()

    /** Kurulumsuz yedek: kullanıcının bir kez seçtiği dosya (ör. Drive'da). */
    fun target(c: Category): String? = sp.getString("target_${c.name}", null)
    fun targetStatus(c: Category): String? = sp.getString("status_${c.name}", null)
    fun targetCount(c: Category): Int = sp.getInt("count_${c.name}", 0)

    fun setTarget(c: Category, uri: String?) = sp.edit()
        .putString("target_${c.name}", uri).remove("status_${c.name}").remove("count_${c.name}").apply()

    fun setTargetResult(c: Category, status: String, count: Int? = null) {
        val e = sp.edit().putString("status_${c.name}", status)
        count?.let { e.putInt("count_${c.name}", it) }
        e.apply()
    }

    val history: List<RunRecord>
        get() {
            val arr = JSONArray(sp.getString("history", "[]"))
            return (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val c = o.getJSONObject("counts")
                val e = o.getJSONArray("errors")
                RunRecord(
                    o.getLong("time"),
                    Category.entries.filter { c.has(it.name) }.associateWith { c.getInt(it.name) },
                    o.getLong("bytes"),
                    (0 until e.length()).map { e.getString(it) }
                )
            }
        }

    fun addRun(run: RunRecord) {
        val arr = JSONArray()
        (history + run).takeLast(20).forEach { r ->
            val counts = JSONObject()
            r.counts.forEach { (k, v) -> counts.put(k.name, v) }
            arr.put(
                JSONObject().put("time", r.time).put("counts", counts)
                    .put("bytes", r.bytes).put("errors", JSONArray(r.errors))
            )
        }
        sp.edit().putString("history", arr.toString()).apply()
    }
}
