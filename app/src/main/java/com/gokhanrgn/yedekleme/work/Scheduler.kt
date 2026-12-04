package com.gokhanrgn.yedekleme.work

import android.content.Context
import androidx.work.*
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.data.Prefs
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object Scheduler {
    const val BACKUP = "yedekleme"
    const val RESTORE = "geriyukleme"
    const val FILES = "dosyayedegi"
    private const val TRIGGER_TAG = "zamanlayici"

    private fun network(wifiOnly: Boolean) = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .build()

    /** only verilirse yalnızca o kategori yedeklenir. */
    fun backupNow(context: Context, wifiOnly: Boolean = false, only: Category? = null) {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(network(wifiOnly))
            .setInputData(workDataOf("only" to only?.name))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(BACKUP, ExistingWorkPolicy.KEEP, request)
    }

    fun fileBackupNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            FILES, ExistingWorkPolicy.APPEND_OR_REPLACE, OneTimeWorkRequestBuilder<FileBackupWorker>().build()
        )
    }

    fun restore(context: Context, category: Category, fileId: String?, localPath: String? = null) {
        val request = OneTimeWorkRequestBuilder<RestoreWorker>()
            .setConstraints(network(false))
            .setInputData(workDataOf("category" to category.name, "fileId" to fileId, "localPath" to localPath))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RESTORE, ExistingWorkPolicy.KEEP, request)
    }

    /** Saat listesi değiştiğinde tüm zamanlayıcıları yeniden kurar. */
    fun reschedule(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TRIGGER_TAG)
        Prefs(context).times.forEach { schedule(context, it, ExistingWorkPolicy.REPLACE) }
    }

    fun schedule(context: Context, time: String, policy: ExistingWorkPolicy) {
        val now = ZonedDateTime.now()
        var next = now.with(LocalTime.parse(time))
        // Birkaç dakika erken tetiklenme aynı güne ikinci kez kurulmasın.
        if (!next.isAfter(now.plusMinutes(1))) next = next.plusDays(1)
        val request = OneTimeWorkRequestBuilder<TriggerWorker>()
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("time" to time))
            .addTag(TRIGGER_TAG)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("saat_${time}_${next.toLocalDate()}", policy, request)
    }
}

/** Saati gelince yedeklemeyi kuyruğa alır ve ertesi günü kurar. */
class TriggerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val time = inputData.getString("time") ?: return Result.failure()
        val prefs = Prefs(applicationContext)
        if (time in prefs.times) {
            if (prefs.driveConnected) Scheduler.backupNow(applicationContext, prefs.wifiOnly)
            if (Category.available.any { prefs.target(it) != null }) Scheduler.fileBackupNow(applicationContext)
            Scheduler.schedule(applicationContext, time, ExistingWorkPolicy.KEEP)
        }
        return Result.success()
    }
}
