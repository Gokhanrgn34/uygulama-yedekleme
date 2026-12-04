package com.gokhanrgn.yedekleme.ui

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gokhanrgn.yedekleme.backup.AppBackup
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.drive.DriveClient
import com.gokhanrgn.yedekleme.drive.DriveFile
import com.gokhanrgn.yedekleme.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RestoreScreen(state: AppState, message: (String) -> Unit, modifier: Modifier) {
    val context = state.context
    val scope = rememberCoroutineScope()
    val drive = remember { DriveClient(context) }
    var snapshots by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var apps by remember { mutableStateOf<List<DriveFile>?>(null) }
    var selected by remember { mutableStateOf<DriveFile?>(null) }
    var files by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val (running, status) = workStatus(Scheduler.RESTORE)

    fun load(block: suspend () -> Unit) {
        scope.launch {
            loading = true
            try { block() } catch (e: Exception) { message(e.message ?: "Hata") }
            loading = false
        }
    }

    fun refresh() = load {
        snapshots = withContext(Dispatchers.IO) {
            drive.list(drive.folder(ROOT_FOLDER)).filter { it.name.startsWith(SNAPSHOT_PREFIX) }
                .sortedByDescending { it.name }
        }
        selected = null
        files = emptyList()
        if (snapshots.isEmpty()) message("Drive'da henüz yedek yok")
    }

    val restore = rememberRestore(context, message)

    Screen(modifier) {
        if (!state.prefs.driveConnected) {
            Section { Text("Önce Özet sekmesinden Google Drive'a bağlanın.") }
            return@Screen
        }
        if (running || status != null) Section {
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status.orEmpty())
        }
        DefaultSmsWarning(context, running, message)

        Button(onClick = { refresh() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Refresh, null)
            Spacer(Modifier.width(8.dp))
            Text("Drive'daki yedekleri getir")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (snapshots.isNotEmpty()) Section("Kayıtlar") {
            snapshots.take(30).forEach { s ->
                FilterChip(
                    selected = selected?.id == s.id,
                    onClick = {
                        selected = s
                        files = emptyList()
                        load { files = withContext(Dispatchers.IO) { drive.list(s.id) } }
                    },
                    label = { Text(s.name.removePrefix(SNAPSHOT_PREFIX)) }
                )
            }
            Category.available.forEach { category ->
                val file = files.find { it.name == category.fileName } ?: return@forEach
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(category.icon, null, tint = category.color)
                    Spacer(Modifier.width(10.dp))
                    Text("${category.title} (${file.properties["count"] ?: "?"})", Modifier.weight(1f))
                    FilledTonalButton(enabled = !running, onClick = { restore(category, file.id, null) }) {
                        Text("Yükle")
                    }
                }
            }
        }

        Section("Fotoğraflar") {
            Text("Telefonda olmayan fotoğraflar Pictures/GeriYuklenen klasörüne indirilir.")
            Button(enabled = !running, onClick = { restore(Category.PHOTOS, null, null) }) {
                Text("Fotoğrafları geri yükle")
            }
        }

        Section("Uygulamalar") {
            Text("Yalnızca kurulum dosyaları geri gelir; uygulama içi veriler dahil değildir.")
            OutlinedButton(enabled = !loading, onClick = {
                load {
                    apps = withContext(Dispatchers.IO) {
                        val root = drive.folder(ROOT_FOLDER)
                        drive.list(drive.folder(APP_FOLDER, root)).sortedBy { it.name.lowercase() }
                    }
                }
            }) { Text("Uygulama listesini getir") }
            if (apps?.isEmpty() == true) Text("Yedeklenmiş uygulama yok.")
            apps?.forEach { app ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(app.name.removeSuffix(".zip"))
                        Text(
                            Formatter.formatShortFileSize(context, app.size),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(enabled = !loading, onClick = {
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    android.net.Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } else load { withContext(Dispatchers.IO) { AppBackup.install(context, drive, app) } }
                    }) { Text("Kur") }
                }
            }
        }
    }
}
