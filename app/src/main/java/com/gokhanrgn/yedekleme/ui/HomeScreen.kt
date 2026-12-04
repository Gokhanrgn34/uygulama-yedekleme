package com.gokhanrgn.yedekleme.ui

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.work.Scheduler
import java.util.Date

@Composable
fun Section(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            content()
        }
    }
}

@Composable
fun Screen(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

@Composable
fun HomeScreen(
    state: AppState,
    connect: () -> Unit,
    message: (String) -> Unit,
    open: (Category) -> Unit,
    modifier: Modifier
) {
    val context = state.context
    val (running, status) = workStatus(Scheduler.BACKUP)
    // Arka plan işi bitince geçmiş yeniden okunur.
    val history = remember(state.version, running) { state.prefs.history }
    val last = history.lastOrNull()

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { !it }) message("Bazı izinler verilmedi; o bölümler atlanacak (bkz. Ayarlar).")
        Scheduler.backupNow(context)
    }

    Screen(modifier) {
        Section {
            val connected = state.prefs.driveConnected
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    if (connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                    null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        if (connected) "Google Drive bağlı" else "Google Drive bağlı değil",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        last?.let { "Son yedek: ${DateFormat.format("d MMM yyyy HH:mm", Date(it.time))}" }
                            ?: "Henüz yedek alınmadı",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (running) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(status.orEmpty())
            }
            Button(
                enabled = !running,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                onClick = {
                    if (!connected) connect()
                    else {
                        val wanted = state.prefs.categories.flatMap { it.readPermissions }.toMutableList()
                        if (Category.PHOTOS in state.prefs.categories) wanted.add(Manifest.permission.ACCESS_MEDIA_LOCATION)
                        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
                        permissions.launch(wanted.toTypedArray())
                    }
                }
            ) {
                Icon(Icons.Rounded.CloudUpload, null)
                Spacer(Modifier.width(8.dp))
                Text(if (connected) "Şimdi yedekle" else "Google Drive'a bağlan")
            }
        }

        // Her öğenin kendi ekranı.
        Category.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { c ->
                    ElevatedCard(
                        onClick = { open(c) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.extraLarge
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(c.icon, null, Modifier.size(32.dp), tint = c.color)
                            Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(
                                if (c in Category.available) "Seçenekleri aç" else "Bu sürümde yok",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // Her kategori için en son bilinen sayı.
        val counts = Category.entries.associateWith { c -> history.lastOrNull { c in it.counts }?.counts?.get(c) ?: 0 }
        val dataOnly = Category.available.filter { it.fileName != null }

        Section("Yedek dağılımı") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                DonutChart(dataOnly.map { it.color to counts.getValue(it) }, Modifier.size(150.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dataOnly.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(c.icon, null, Modifier.size(18.dp), tint = c.color)
                            Spacer(Modifier.width(8.dp))
                            Text("${c.title}: ${counts.getValue(c)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            listOf(Category.PHOTOS, Category.APPS).forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(c.icon, null, tint = c.color)
                    Spacer(Modifier.width(8.dp))
                    Text("${c.title}: son çalışmada ${counts.getValue(c)} yeni")
                }
            }
        }

        Section("Yüklenen veri") {
            if (history.isEmpty()) Text("İlk yedekten sonra grafik burada görünür.")
            else {
                BarChart(history.takeLast(14).map { it.bytes }, Modifier.fillMaxWidth().height(120.dp))
                Text(
                    "Son: ${Formatter.formatShortFileSize(context, history.last().bytes)} · " +
                        "son ${history.takeLast(14).size} yedek",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        if (!last?.errors.isNullOrEmpty()) Section("Son yedekteki sorunlar") {
            last!!.errors.forEach { Text("• $it", color = MaterialTheme.colorScheme.error) }
        }
    }
}
