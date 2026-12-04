package com.gokhanrgn.yedekleme.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.gokhanrgn.yedekleme.backup.LocalFiles
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.data.Prefs
import com.gokhanrgn.yedekleme.drive.DriveAuth
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch

/** Ayarlar değiştikçe ekranın yenilenmesi için sürüm sayacı tutar. */
class AppState(val context: Context) {
    val prefs = Prefs(context)
    var version by mutableIntStateOf(0)
        private set
    fun update(block: Prefs.() -> Unit) {
        prefs.block()
        version++
    }
    fun refresh() { version++ }
}

@Composable
fun workStatus(name: String): Pair<Boolean, String?> {
    val context = LocalContext.current
    val flow = remember(name) { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(name) }
    val infos by flow.collectAsState(initial = emptyList())
    val info = infos.lastOrNull() ?: return false to null
    return when (info.state) {
        WorkInfo.State.RUNNING -> true to (info.progress.getString("text") ?: "Başlatılıyor…")
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> true to "Ağ bağlantısı bekleniyor…"
        else -> false to info.outputData.getString("text")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App() {
    val context = LocalContext.current
    val state = remember { AppState(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var driveError by remember { mutableStateOf<String?>(null) }

    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val category = detail?.let { Category.valueOf(it) }
    BackHandler(enabled = category != null) { detail = null }

    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        runCatching {
            Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data)
        }.onSuccess {
            state.update { driveConnected = true }
            message("Google Drive bağlandı")
        }.onFailure { driveError = it.message ?: "Bilinmeyen hata" }
    }

    val connect: () -> Unit = {
        scope.launch {
            try {
                val result = DriveAuth.authorize(context)
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    state.update { driveConnected = true }
                    message("Google Drive bağlandı")
                }
            } catch (e: Exception) {
                driveError = e.message ?: "Bilinmeyen hata"
            }
        }
    }

    driveError?.let { error ->
        AppTheme(state.prefs.theme, state.prefs.dynamicColor) {
            AlertDialog(
                onDismissRequest = { driveError = null },
                title = { Text("Google Drive bağlanamadı") },
                text = {
                    Text(
                        "Google Cloud'da bu uygulama için Android istemcisi tanımlı olmalı.\n\n" +
                            "Paket: ${context.packageName}\nSHA-1: ${LocalFiles.signature(context)}\n\n" +
                            "Hata: $error\n\nBu ayar olmadan da bir öğeyi açıp \"Paylaş / Drive'a gönder\" " +
                            "ile dosyanızı Drive uygulamasına yollayabilirsiniz."
                    )
                },
                confirmButton = { TextButton(onClick = { driveError = null }) { Text("Tamam") } }
            )
        }
    }

    state.version // tema değişikliklerini izle
    AppTheme(state.prefs.theme, state.prefs.dynamicColor) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(category?.title ?: listOf("Yedekle", "Geri yükle", "Ayarlar")[tab]) },
                    navigationIcon = {
                        if (category != null) IconButton(onClick = { detail = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Geri")
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    listOf(
                        "Özet" to Icons.Rounded.Dashboard,
                        "Geri yükle" to Icons.Rounded.CloudDownload,
                        "Ayarlar" to Icons.Rounded.Settings
                    ).forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i; detail = null },
                            icon = { Icon(icon, null) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        ) { padding ->
            val modifier = Modifier.padding(padding)
            if (category != null) CategoryScreen(state, category, connect, ::message, modifier)
            else when (tab) {
                0 -> HomeScreen(state, connect, ::message, { detail = it.name }, modifier)
                1 -> RestoreScreen(state, ::message, modifier)
                else -> SettingsScreen(state, connect, modifier)
            }
        }
    }
}
