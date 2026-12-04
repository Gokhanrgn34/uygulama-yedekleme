package com.gokhanrgn.yedekleme.backup

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.gokhanrgn.yedekleme.data.Category
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Drive kurulumu gerektirmeyen işlemler: dosyaya kaydetme, paylaşma, dosyadan okuma. */
object LocalFiles {
    fun export(context: Context, category: Category): JSONArray = when (category) {
        Category.CONTACTS -> ContactsBackup.export(context)
        Category.SMS -> SmsBackup.export(context)
        Category.CALLS -> CallLogBackup.export(context)
        Category.CALENDAR -> CalendarBackup.export(context)
        else -> error("Desteklenmiyor")
    }

    fun matches(category: Category, data: JSONArray): Boolean = (0 until data.length()).all { i ->
        val o = data.optJSONObject(i)
        when (category) {
            Category.CONTACTS -> data.optJSONArray(i) != null
            Category.SMS -> o != null && o.has("type") && (o.has("body") || o.has("address"))
            Category.CALLS -> o != null && o.has("duration") && o.has("date")
            Category.CALENDAR -> o != null && (o.has("dtstart") || o.has("title"))
            else -> false
        }
    }

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date())

    fun fileName(category: Category) =
        category.fileName!!.removeSuffix(".json") + "_" + stamp() + ".json"

    /** Paylaşım klasörü her seferinde temizlenir; kişisel veri önbellekte birikmesin. */
    private fun shareDir(context: Context) = File(context.cacheDir, "paylas").apply {
        deleteRecursively()
        mkdirs()
    }

    fun jsonFile(context: Context, category: Category): File =
        File(shareDir(context), fileName(category)).apply { writeText(export(context, category).toString()) }

    /** Başka uygulamalarda açılabilen biçim: rehber için VCF, diğerleri için CSV. */
    fun readableFile(context: Context, category: Category): File {
        val data = export(context, category)
        val dir = shareDir(context)
        if (category == Category.CONTACTS) {
            fun clean(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r", "").replace("\n", "\\n")
            val text = buildString {
                for (i in 0 until data.length()) {
                    val rows = data.getJSONArray(i).objects()
                    fun values(type: String) = rows.filter { it.optString("mimetype").endsWith("/$type") }
                        .map { clean(it.optString("data1")) }.filter { it.isNotBlank() }
                    val phones = values("phone_v2")
                    val mails = values("email_v2")
                    val name = values("name").firstOrNull() ?: phones.firstOrNull() ?: mails.firstOrNull() ?: continue
                    append("BEGIN:VCARD\r\nVERSION:3.0\r\nFN:$name\r\nN:$name;;;;\r\n")
                    phones.forEach { append("TEL:$it\r\n") }
                    mails.forEach { append("EMAIL:$it\r\n") }
                    append("END:VCARD\r\n")
                }
            }
            return File(dir, "rehber_${stamp()}.vcf").apply { writeText(text) }
        }
        val columns = when (category) {
            Category.SMS -> listOf("date" to "Tarih", "address" to "Numara", "type" to "Tür", "body" to "Mesaj")
            Category.CALLS -> listOf("date" to "Tarih", "number" to "Numara", "type" to "Tür", "duration" to "Süre (sn)")
            else -> listOf("dtstart" to "Başlangıç", "title" to "Başlık", "eventLocation" to "Yer", "description" to "Açıklama")
        }
        val dates = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US)
        fun cell(key: String, value: String): String {
            var v = value
            // Hesap tablosunda formül olarak çalışmasını önle.
            if (key in setOf("body", "title", "eventLocation", "description", "address") &&
                v.firstOrNull() in listOf('=', '-', '@')
            ) v = "'$v"
            return "\"" + v.replace("\"", "\"\"") + "\""
        }
        val text = buildString {
            append('﻿')
            appendLine(columns.joinToString(";") { it.second })
            data.objects().forEach { o ->
                appendLine(columns.joinToString(";") { (key, _) ->
                    val value = when {
                        !o.has(key) -> ""
                        key == "date" || key == "dtstart" -> dates.format(Date(o.getLong(key)))
                        key == "type" && category == Category.CALLS -> when (o.getInt(key)) {
                            1 -> "Gelen"; 2 -> "Giden"; 3 -> "Cevapsız"; 5 -> "Reddedilen"; else -> "Diğer"
                        }
                        key == "type" -> if (o.getInt(key) == 1) "Gelen" else "Giden"
                        else -> o.getString(key)
                    }
                    cell(key, value)
                })
            }
        }
        return File(dir, category.fileName!!.removeSuffix(".json") + "_" + stamp() + ".csv").apply { writeText(text) }
    }

    fun appFile(context: Context, app: ApplicationInfo): File {
        val label = context.packageManager.getApplicationLabel(app).toString().replace('/', '-')
        val splits = app.splitSourceDirs?.toList().orEmpty()
        val dir = shareDir(context)
        if (splits.isEmpty()) return File(app.sourceDir).copyTo(File(dir, "$label.apk"))
        return File(dir, "$label.zip").also { zip ->
            ZipOutputStream(zip.outputStream().buffered()).use { out ->
                out.setLevel(0)
                (listOf(app.sourceDir) + splits).forEach { path ->
                    out.putNextEntry(ZipEntry(File(path).name))
                    File(path).inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
    }

    fun share(context: Context, uris: List<Uri>, mime: String) {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        intent.clipData = ClipData.newRawUri(null, uris[0]).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(context: Context, file: File, mime: String) =
        share(context, listOf(FileProvider.getUriForFile(context, "${context.packageName}.dosyalar", file)), mime)

    /** Google Cloud'a girilmesi gereken imza parmak izi. */
    fun signature(context: Context): String {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val cert = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return "?"
        return MessageDigest.getInstance("SHA-1").digest(cert.toByteArray()).joinToString(":") { "%02X".format(it) }
    }
}
