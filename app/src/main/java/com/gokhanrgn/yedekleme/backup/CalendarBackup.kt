package com.gokhanrgn.yedekleme.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

object CalendarBackup {
    private val TEXT = arrayOf(
        Events.TITLE, Events.DESCRIPTION, Events.EVENT_LOCATION, Events.EVENT_TIMEZONE,
        Events.RRULE, Events.RDATE, Events.EXDATE, Events.DURATION
    )
    private val NUMBERS = arrayOf(Events.DTSTART, Events.DTEND, Events.ALL_DAY)
    private const val ACCOUNT = "Yedekle"

    fun export(context: Context): JSONArray = JSONArray(
        context.queryJson(Events.CONTENT_URI, TEXT + NUMBERS, "${Events.DELETED} = 0")
    )

    private fun key(o: JSONObject) =
        "${o.optString(Events.TITLE)}|${o.optLong(Events.DTSTART)}|${o.optString(Events.RRULE)}"

    /** Etkinlikler, cihazda oluşturulan "Geri Yüklenenler" takvimine eklenir. */
    fun restore(context: Context, data: JSONArray): Int {
        val existing = export(context).objects().map(::key).toHashSet()
        val toAdd = data.objects().filter { it.has(Events.DTSTART) && existing.add(key(it)) }
        if (toAdd.isEmpty()) return 0
        val calendarId = localCalendar(context)
        var added = 0
        toAdd.forEach { o ->
            val v = ContentValues().apply {
                put(Events.CALENDAR_ID, calendarId)
                TEXT.forEach { if (o.has(it)) put(it, o.getString(it)) }
                NUMBERS.forEach { if (o.has(it)) put(it, o.getLong(it)) }
                if (!o.has(Events.EVENT_TIMEZONE)) put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                // Tekrarlayan etkinlikte süre, tekil etkinlikte bitiş zorunludur.
                if (o.has(Events.RRULE) || o.has(Events.RDATE)) {
                    remove(Events.DTEND)
                    if (!o.has(Events.DURATION)) put(Events.DURATION, "P3600S")
                } else {
                    remove(Events.DURATION)
                    if (!o.has(Events.DTEND)) put(Events.DTEND, o.getLong(Events.DTSTART) + 3_600_000)
                }
            }
            if (context.contentResolver.insert(Events.CONTENT_URI, v) != null) added++
        }
        return added
    }

    private fun localCalendar(context: Context): Long {
        context.queryJson(
            Calendars.CONTENT_URI, arrayOf(Calendars._ID),
            "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?",
            arrayOf(ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL)
        ).firstOrNull()?.let { return it.getLong(Calendars._ID) }

        val uri = Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, ACCOUNT)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()
        val v = ContentValues().apply {
            put(Calendars.ACCOUNT_NAME, ACCOUNT)
            put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(Calendars.NAME, "geri_yuklenenler")
            put(Calendars.CALENDAR_DISPLAY_NAME, "Geri Yüklenenler")
            put(Calendars.CALENDAR_COLOR, 0xFF3D5AFE.toInt())
            put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
            put(Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(Calendars.VISIBLE, 1)
            put(Calendars.SYNC_EVENTS, 1)
        }
        val created = context.contentResolver.insert(uri, v) ?: error("Takvim oluşturulamadı.")
        return ContentUris.parseId(created)
    }
}
