package com.gokhanrgn.yedekleme.ui

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.provider.Telephony
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    var pending by remember { mutableStateOf<Pair<Category, String?>?>(null) }
    var confirm by remember { mutableStateOf<Pair<Category, String?>?>(null) }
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

    fun start() {
        pending?.let { Scheduler.restore(context, it.first, it.second) }
        pending = null
    }

    val smsRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Telephony.Sms.getDefaultSmsPackage(context) == context.packageName) start()
        else message("Mesajlar için geçici olarak varsayılan SMS uygulaması olarak seçilmeli.")
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { !it }) {
            message("İzin verilmeden geri yüklenemez")
        } else if (pending?.first == Category.SMS) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles.isRoleHeld(RoleManager.ROLE_SMS)) start()
            else smsRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else start()
    }

    confirm?.let { request ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${request.first.title} geri yüklensin mi?") },
            text = {
                Text(
                    if (request.first == Category.SMS)
                        "Uygulama geçici olarak varsayılan SMS uygulaması olacak. İşlem bitince eski SMS " +
                            "uygulamanızı hemen geri seçin; bu sürede MMS alınamaz."
                    else "Telefonda bulunmayan öğeler eklenir; mevcut veriler silinmez."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    pending = request
                    val category = request.first
                    permissions.launch((category.readPermissions + category.writePermissions).toTypedArray())
                }) { Text("Geri yükle") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Vazgeç") } }
        )
    }

    Screen(modifier) {
        if (!state.prefs.driveConnected) {
            Section { Text("Önce Özet sekmesinden Google Drive'a bağlanın.") }
            return@Screen
        }
        if (running || status != null) Section {
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status.orEmpty())
        }
        if (Telephony.Sms.getDefaultSmsPackage(context) == context.packageName) Section("Dikkat") {
            Text("Bu uygulama şu an varsayılan SMS uygulaması. Geri yükleme bitince eskisini seçin.")
            Button(enabled = !running, onClick = {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (e: ActivityNotFoundException) {
                    message("Ayarlar > Uygulamalar > Varsayılan uygulamalar yolunu açın")
                }
            }) { Text("Varsayılan uygulamaları aç") }
        }

        Button(onClick = { refresh() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Refresh, null)
            Spacer(Modifier.width(8.dp))
            Text("Drive'daki yedekleri getir")
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (snapshots.isNotEmpty()) Section("Rehber, mesaj, arama, takvim") {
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
            Category.entries.forEach { category ->
                val file = files.find { it.name == category.fileName } ?: return@forEach
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(category.icon, null, tint = category.color)
                    Spacer(Modifier.width(10.dp))
                    Text("${category.title} (${file.properties["count"] ?: "?"})", Modifier.weight(1f))
                    FilledTonalButton(enabled = !running, onClick = { confirm = category to file.id }) {
                        Text("Yükle")
                    }
                }
            }
        }

        Section("Fotoğraflar") {
            Text("Telefonda olmayan fotoğraflar Pictures/GeriYuklenen klasörüne indirilir.")
            Button(enabled = !running, onClick = { confirm = Category.PHOTOS to null }) {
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
