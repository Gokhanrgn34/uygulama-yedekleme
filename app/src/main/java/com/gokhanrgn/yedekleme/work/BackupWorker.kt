package com.gokhanrgn.yedekleme.work

import android.content.Context
import android.content.pm.PackageManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gokhanrgn.yedekleme.backup.*
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.data.Prefs
import com.gokhanrgn.yedekleme.data.RunRecord
import com.gokhanrgn.yedekleme.drive.DriveClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val ROOT_FOLDER = "Telefon Yedekleri"
const val PHOTO_FOLDER = "Fotoğraflar"
const val APP_FOLDER = "Uygulamalar"
const val SNAPSHOT_PREFIX = "Yedek "

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private suspend fun report(text: String) {
        setProgress(workDataOf("text" to text))
        // Arka planda ön plan servisi başlatılamazsa iş yine de devam eder.
        runCatching { setForeground(Notifications.foreground(applicationContext, text)) }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val prefs = Prefs(context)
        val only = inputData.getString("only")?.let { Category.valueOf(it) }
        val selected = only?.let { setOf(it) } ?: prefs.categories
        val counts = mutableMapOf<Category, Int>()
        val errors = mutableListOf<String>()
        var bytes = 0L
        try {
            report("Google Drive'a bağlanılıyor…")
            val drive = DriveClient(context)
            val root = drive.folder(ROOT_FOLDER)
            var snapshot: String? = null

            for (category in Category.entries.filter { it in selected }) {
                if (category.readPermissions.any {
                        context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                    }
                ) {
                    errors.add("${category.title}: izin verilmemiş")
                    continue
                }
                report("${category.title} yedekleniyor…")
                try {
                    val progress: suspend (Int, Int) -> Unit = { i, n -> report("${category.title}: $i / $n") }
                    when (category) {
                        Category.PHOTOS, Category.APPS -> {
                            val (count, size, failed) =
                                if (category == Category.PHOTOS)
                                    PhotoBackup.backup(context, drive, drive.folder(PHOTO_FOLDER, root), progress)
                                else AppBackup.backup(context, drive, drive.folder(APP_FOLDER, root), progress)
                            counts[category] = count
                            bytes += size
                            if (failed > 0) errors.add("${category.title}: $failed öğe yüklenemedi")
                        }
                        else -> {
                            val data = when (category) {
                                Category.CONTACTS -> ContactsBackup.export(context)
                                Category.SMS -> SmsBackup.export(context)
                                Category.CALLS -> CallLogBackup.export(context)
                                else -> CalendarBackup.export(context)
                            }
                            val json = data.toString().toByteArray()
                            val folder = snapshot ?: drive.createFolder(
                                SNAPSHOT_PREFIX + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()) + (only?.let { " (${it.title})" } ?: ""),
                                root
                            ).also { snapshot = it }
                            drive.upload(
                                category.fileName!!, folder, "application/json", json.size.toLong(),
                                mapOf("count" to data.length().toString())
                            ) { json.inputStream() }
                            counts[category] = data.length()
                            bytes += json.size
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors.add("${category.title}: ${e.message}")
                }
            }

            // Eski yedekleri yalnızca bu çalışma tamamen başarılıysa temizle.
            if (only == null && prefs.keepCount > 0 && errors.isEmpty() && snapshot != null) {
                drive.list(root).filter { it.name.startsWith(SNAPSHOT_PREFIX) && !it.name.endsWith(")") }
                    .sortedByDescending { it.name }
                    .drop(prefs.keepCount)
                    .forEach { drive.delete(it.id) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errors.add(e.message ?: "Bilinmeyen hata")
        }

        prefs.addRun(RunRecord(System.currentTimeMillis(), counts, bytes, errors))
        Notifications.show(
            context,
            if (errors.isEmpty()) "Yedekleme tamamlandı" else "Yedekleme sorunlu: ${errors.first()}"
        )
        // Zincirdeki sonraki işlerin iptal olmaması için her zaman success döner.
        Result.success()
    }
}
