package com.gokhanrgn.yedekleme.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.work.Scheduler

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(state: AppState, connect: () -> Unit, modifier: Modifier) {
    val context = state.context
    state.version
    val prefs = state.prefs
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        state.refresh()
    }

    Screen(modifier) {
        Section("Otomatik yedekleme saatleri") {
            Text("Her gün seçtiğiniz saatlerde çalışır. Android pil tasarrufu birkaç dakika geciktirebilir.")
            prefs.times.sorted().forEach { time ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(time, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = {
                        state.update { times = times - time }
                        Scheduler.reschedule(context)
                    }) { Icon(Icons.Rounded.Close, "Sil") }
                }
            }
            Button(onClick = {
                TimePickerDialog(context, { _, h, m ->
                    state.update { times = times + "%02d:%02d".format(h, m) }
                    Scheduler.reschedule(context)
                }, 3, 0, true).show()
            }) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Saat ekle")
            }
            Toggle("Otomatik yedekte yalnızca Wi-Fi", prefs.wifiOnly) { state.update { wifiOnly = it } }
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }) { Text("Pil kısıtlamasını kapat") }
        }

        Section("Neler yedeklensin?") {
            Category.available.forEach { c ->
                Toggle(c.title, c in prefs.categories) { on ->
                    state.update { categories = if (on) categories + c else categories - c }
                    if (on && c.readPermissions.isNotEmpty()) permissions.launch(c.readPermissions.toTypedArray())
                }
            }
            Button(onClick = {
                permissions.launch(prefs.categories.flatMap { it.readPermissions }.toTypedArray())
            }) { Text("İzinleri ver") }
            OutlinedButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                )
            }) { Text("Uygulama izin ayarları") }
        }

        Section("Eski yedekler") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Hepsini sakla", 10 to "Son 10", 30 to "Son 30").forEach { (n, label) ->
                    FilterChip(prefs.keepCount == n, { state.update { keepCount = n } }, { Text(label) })
                }
            }
        }

        Section("Görünüm") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Sistem", "Açık", "Koyu").forEachIndexed { i, label ->
                    FilterChip(prefs.theme == i, { state.update { theme = i } }, { Text(label) })
                }
            }
            Toggle("Duvar kâğıdı renkleri (Android 12+)", prefs.dynamicColor) { state.update { dynamicColor = it } }
        }

        Section("Google Drive") {
            Text("Yedekler Drive'ınızdaki \"Telefon Yedekleri\" klasörüne kaydedilir.")
            OutlinedButton(onClick = connect) {
                Text(if (prefs.driveConnected) "Bağlantıyı yenile" else "Bağlan")
            }
        }
    }
}
