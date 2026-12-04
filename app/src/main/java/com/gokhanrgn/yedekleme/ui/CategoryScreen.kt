package com.gokhanrgn.yedekleme.ui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.gokhanrgn.yedekleme.backup.LocalFiles
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.drive.DriveClient
import com.gokhanrgn.yedekleme.drive.DriveFile
import com.gokhanrgn.yedekleme.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun Action(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(onClick, Modifier.fillMaxWidth().height(52.dp), enabled = enabled) {
        Icon(icon, null)
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f))
    }
}

@Composable
fun CategoryScreen(
    state: AppState,
    category: Category,
    connect: () -> Unit,
    message: (String) -> Unit,
    modifier: Modifier
) {
    val context = state.context
    state.version
    if (category !in Category.available) {
        Screen(modifier) {
            Section("Bu sürümde SMS yok") {
                Text(
                    "Mesaj yedekleme ve geri yükleme yalnızca \"yedekle-tam-sms.apk\" sürümünde bulunur. " +
                        "Google Play Protect bu sürümün telefondan kurulmasını engellediği için " +
                        "bilgisayardan kurulması gerekir."
                )
            }
        }
        return
    }

    val scope = rememberCoroutineScope()
    val restore = rememberRestore(context, message)
    val (backingUp, backupText) = workStatus(Scheduler.BACKUP)
    val (restoring, restoreText) = workStatus(Scheduler.RESTORE)
    var busy by remember { mutableStateOf(false) }
    var driveBackups by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var apps by remember { mutableStateOf<List<Pair<String, ApplicationInfo>>?>(null) }
    var driveApps by remember { mutableStateOf<List<DriveFile>?>(null) }

    fun work(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(e.message ?: "Hata")
            }
            busy = false
        }
    }

    // Gerekli izin yoksa önce ister, sonra seçilen işlemi yapar.
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) afterPermission?.invoke() else message("İzin verilmedi")
        afterPermission = null
    }
    fun withPermission(block: () -> Unit) {
        val missing = category.readPermissions.filter {
            context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) block()
        else {
            afterPermission = block
            permissions.launch(missing.toTypedArray())
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work {
            val count = withContext(Dispatchers.IO) {
                val data = LocalFiles.export(context, category)
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data.toString().toByteArray()) }
                data.length()
            }
            message("$count öğe kaydedildi")
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work {
            val path = withContext(Dispatchers.IO) {
                val target = File(context.filesDir, "geri_yukle_${category.name}.json")
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
                target.absolutePath
            }
            restore(category, null, path)
        }
    }
    val (writingFile, _) = workStatus(Scheduler.FILES)
    // Yazma bitince durum satırı yenilensin.
    LaunchedEffect(writingFile) { state.refresh() }
    val chooseTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                state.update { setTarget(category, uri.toString()) }
                Scheduler.fileBackupNow(context)
            } catch (e: SecurityException) {
                message("Bu konum kalıcı erişime izin vermiyor; başka bir konum seçin.")
            }
        }
    }
    val pickPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) LocalFiles.share(context, uris, "image/*")
    }

    Screen(modifier) {
        if (backingUp || restoring || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (backingUp) Text(backupText.orEmpty())
        (restoreText)?.let { Text(it) }
        if (category == Category.SMS) DefaultSmsWarning(context, restoring, message)

        Section("Google Drive") {
            if (!state.prefs.driveConnected) {
                Action(Icons.Rounded.CloudOff, "Google Drive'a bağlan", onClick = connect)
            } else {
                Action(Icons.Rounded.CloudUpload, "Drive'a yedekle", !backingUp) {
                    withPermission { Scheduler.backupNow(context, only = category) }
                }
                when (category) {
                    Category.PHOTOS -> Action(Icons.Rounded.CloudDownload, "Drive'dan geri yükle", !restoring) {
                        restore(category, null, null)
                    }
                    Category.APPS -> Action(Icons.Rounded.CloudDownload, "Drive'daki uygulamaları göster", !busy) {
                        work {
                            driveApps = withContext(Dispatchers.IO) {
                                val drive = DriveClient(context)
                                drive.list(drive.folder(APP_FOLDER, drive.folder(ROOT_FOLDER)))
                            }
                        }
                    }
                    else -> Action(Icons.Rounded.CloudDownload, "Drive'dan geri yükle", !busy) {
                        work {
                            driveBackups = withContext(Dispatchers.IO) {
                                val drive = DriveClient(context)
                                drive.list(drive.folder(ROOT_FOLDER))
                                    .filter { it.name.startsWith(SNAPSHOT_PREFIX) }
                                    .sortedByDescending { it.name }
                                    .take(20)
                                    .mapNotNull { snapshot ->
                                        drive.list(snapshot.id, category.fileName).firstOrNull()?.let {
                                            "${snapshot.name.removePrefix(SNAPSHOT_PREFIX)} · " +
                                                "${it.properties["count"] ?: "?"} öğe" to it.id
                                        }
                                    }
                            }
                        }
                    }
                }
            }
            driveBackups?.let { list ->
                if (list.isEmpty()) Text("Drive'da bu öğenin yedeği yok.")
                list.forEach { (label, id) ->
                    OutlinedButton(
                        { restore(category, id, null) }, Modifier.fillMaxWidth(), enabled = !restoring
                    ) { Text(label) }
                }
            }
            driveApps?.let { list ->
                if (list.isEmpty()) Text("Drive'da yedeklenmiş uygulama yok.")
                else Text("Kurmak için alttaki Geri yükle sekmesini kullanın.")
                list.forEach { Text("• ${it.name.removeSuffix(".zip")}") }
            }
        }

        when (category) {
            Category.PHOTOS -> Section("Paylaş") {
                Action(Icons.Rounded.Share, "Fotoğraf seç ve paylaş / gönder") {
                    pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            Category.APPS -> Section("Telefondaki uygulamalar") {
                Action(Icons.Rounded.Apps, "Listeyi göster", !busy) {
                    work {
                        apps = withContext(Dispatchers.IO) {
                            val pm = context.packageManager
                            pm.getInstalledApplications(0)
                                .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
                                .map { pm.getApplicationLabel(it).toString() to it }
                                .sortedBy { it.first.lowercase() }
                        }
                    }
                }
                apps?.forEach { (label, app) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        IconButton(enabled = !busy, onClick = {
                            work {
                                val file = withContext(Dispatchers.IO) { LocalFiles.appFile(context, app) }
                                LocalFiles.share(context, file, "application/octet-stream")
                            }
                        }) { Icon(Icons.Rounded.Share, "$label paylaş") }
                    }
                }
            }
            else -> {
                Section("Kurulumsuz otomatik yedek") {
                    if (state.prefs.target(category) == null) {
                        Text("Bir kez dosya yeri seçin (menüden Drive'ı seçebilirsiniz). Ayarlar'daki saatlerde güncellenir.")
                        Action(Icons.Rounded.AddToDrive, "Drive'da dosya seç") {
                            withPermission { chooseTarget.launch(category.fileName!!) }
                        }
                    } else {
                        Text(state.prefs.targetStatus(category) ?: "Dosya seçildi")
                        if (state.prefs.times.isEmpty()) Text("Otomatik çalışması için Ayarlar'dan saat ekleyin.")
                        Action(Icons.Rounded.Sync, "Şimdi güncelle", !writingFile) {
                            withPermission { Scheduler.fileBackupNow(context) }
                        }
                        TextButton(onClick = { state.update { setTarget(category, null) } }) { Text("Otomatik yedeği kaldır") }
                    }
                }
                Section("Paylaş ve gönder") {
                    Text("Drive kurulumu gerekmez: açılan listeden Drive, WhatsApp veya e-postayı seçin.")
                    Action(Icons.Rounded.Share, "Paylaş / Drive'a gönder", !busy) {
                        withPermission {
                            work {
                                val file = withContext(Dispatchers.IO) { LocalFiles.jsonFile(context, category) }
                                LocalFiles.share(context, file, "application/json")
                            }
                        }
                    }
                    val vcf = category == Category.CONTACTS
                    Action(Icons.Rounded.Description, if (vcf) "VCF olarak paylaş" else "Excel için CSV paylaş", !busy) {
                        withPermission {
                            work {
                                val file = withContext(Dispatchers.IO) { LocalFiles.readableFile(context, category) }
                                LocalFiles.share(context, file, if (vcf) "text/x-vcard" else "text/csv")
                            }
                        }
                    }
                }
                Section("Telefon dosyası") {
                    Action(Icons.Rounded.Save, "Telefona yedek kaydet", !busy) {
                        withPermission { save.launch(LocalFiles.fileName(category)) }
                    }
                    Action(Icons.Rounded.FolderOpen, "Dosyadan geri yükle", !busy && !restoring) {
                        openFile.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                    }
                }
            }
        }
    }
}
