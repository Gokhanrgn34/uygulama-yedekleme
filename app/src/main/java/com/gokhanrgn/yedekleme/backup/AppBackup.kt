package com.gokhanrgn.yedekleme.backup

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import com.gokhanrgn.yedekleme.drive.DriveClient
import com.gokhanrgn.yedekleme.drive.DriveFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Kullanıcının yüklediği uygulamaların kurulum dosyalarını (APK) yedekler; uygulama verisi alınamaz. */
object AppBackup {
    suspend fun backup(
        context: Context,
        drive: DriveClient,
        folderId: String,
        progress: suspend (Int, Int) -> Unit
    ): Triple<Int, Long, Int> {
        val pm = context.packageManager
        val done = drive.list(folderId).mapNotNull { it.properties["key"] }.toHashSet()
        val apps = pm.getInstalledApplications(0).filter {
            it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName
        }
        var count = 0
        var bytes = 0L
        var failed = 0
        apps.forEachIndexed { index, app ->
            progress(index + 1, apps.size)
            val zip = File(context.cacheDir, "app.zip")
            try {
                val version = pm.getPackageInfo(app.packageName, 0).longVersionCode
                val key = "${app.packageName}:$version".takeLast(100)
                if (key !in done) {
                    val parts = listOf(app.sourceDir) + (app.splitSourceDirs?.toList() ?: emptyList())
                    ZipOutputStream(zip.outputStream().buffered()).use { out ->
                        out.setLevel(0)
                        parts.forEach { path ->
                            out.putNextEntry(ZipEntry(File(path).name))
                            File(path).inputStream().use { it.copyTo(out) }
                            out.closeEntry()
                        }
                    }
                    val label = pm.getApplicationLabel(app).toString().replace('/', '-')
                    drive.upload(
                        "$label ($version).zip", folderId, "application/zip", zip.length(), mapOf("key" to key)
                    ) { zip.inputStream() }
                    count++
                    bytes += zip.length()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            } finally {
                zip.delete()
            }
        }
        return Triple(count, bytes, failed)
    }

    /** Seçilen yedeği indirip Android'in kurulum onayını ister. */
    suspend fun install(context: Context, drive: DriveClient, file: DriveFile) {
        val zip = File(context.cacheDir, "kurulum.zip")
        try {
            zip.outputStream().use { drive.download(file.id, it) }
            val installer = context.packageManager.packageInstaller
            val id = installer.createSession(
                PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            )
            installer.openSession(id).use { session ->
                ZipInputStream(zip.inputStream().buffered()).use { input ->
                    var index = 0
                    while (input.nextEntry != null) {
                        session.openWrite("parca${index++}.apk", 0, -1).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(
                    context, id, Intent(context, InstallReceiver::class.java), flags
                )
                session.commit(callback.intentSender)
            }
        } finally {
            zip.delete()
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            PackageInstaller.STATUS_SUCCESS ->
                Toast.makeText(context, "Uygulama kuruldu", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(
                context,
                "Kurulamadı: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
