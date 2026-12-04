package com.gokhanrgn.yedekleme.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gokhanrgn.yedekleme.backup.*
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.drive.DriveClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File

class RestoreWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private suspend fun report(text: String) {
        setProgress(workDataOf("text" to text))
        runCatching { setForeground(Notifications.foreground(applicationContext, text)) }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val category = Category.valueOf(inputData.getString("category")!!)
        val message = try {
            report("${category.title} geri yükleniyor…")
            val drive by lazy { DriveClient(context) }
            val added = if (category == Category.PHOTOS) {
                val root = drive.folder(ROOT_FOLDER)
                val files = drive.list(drive.folder(PHOTO_FOLDER, root))
                PhotoBackup.restore(context, drive, files) { i, n -> report("Fotoğraf: $i / $n") }
            } else {
                val localPath = inputData.getString("localPath")
                val text = if (localPath != null) {
                    File(localPath).let { f -> f.readText().also { f.delete() } }
                } else {
                    val bytes = ByteArrayOutputStream()
                    drive.download(inputData.getString("fileId")!!, bytes)
                    bytes.toString("UTF-8")
                }
                val data = JSONArray(text)
                check(LocalFiles.matches(category, data)) { "Bu dosya ${category.title} yedeği değil." }
                when (category) {
                    Category.CONTACTS -> ContactsBackup.restore(context, data)
                    Category.SMS -> SmsBackup.restore(context, data)
                    Category.CALLS -> CallLogBackup.restore(context, data)
                    Category.CALENDAR -> CalendarBackup.restore(context, data)
                    else -> error("Desteklenmiyor")
                }
            }
            "${category.title}: $added öğe geri yüklendi" +
                if (category == Category.SMS) ". Varsayılan SMS uygulamanızı şimdi geri seçin!" else ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "${category.title} geri yüklenemedi: ${e.message}"
        }
        Notifications.show(context, message, 3)
        Result.success(workDataOf("text" to message))
    }
}
