package com.gokhanrgn.yedekleme.work

import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.gokhanrgn.yedekleme.backup.LocalFiles
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.data.Prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date

/** Seçilmiş dosyaların üzerine güncel yedeği yazar; Google Cloud kurulumu gerektirmez. */
class FileBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val prefs = Prefs(context)
        var problem: String? = null
        for (category in Category.available) {
            val target = prefs.target(category) ?: continue
            val now = DateFormat.format("d MMM HH:mm", Date())
            try {
                val data = LocalFiles.export(context, category)
                val count = data.length()
                // Boşalmış ya da yeni bir telefon, dolu yedeğin üzerine yazmasın.
                check(count > 0 && count >= prefs.targetCount(category) / 2) {
                    "öğe sayısı çok azaldı ($count), eski yedek korundu"
                }
                context.contentResolver.openOutputStream(Uri.parse(target), "wt")!!
                    .use { it.write(data.toString().toByteArray()) }
                prefs.setTargetResult(category, "$now: $count öğe yazıldı", count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                prefs.setTargetResult(category, "$now: yazılamadı, ${e.message}")
                problem = "${category.title}: ${e.message}"
            }
        }
        Notifications.show(context, problem?.let { "Dosya yedeği sorunlu. $it" } ?: "Dosya yedeği güncellendi", 6)
        Result.success()
    }
}
