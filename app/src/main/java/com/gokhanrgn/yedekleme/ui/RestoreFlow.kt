package com.gokhanrgn.yedekleme.ui

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.gokhanrgn.yedekleme.data.Category
import com.gokhanrgn.yedekleme.work.Scheduler

private data class Request(val category: Category, val fileId: String?, val localPath: String?)

/** Onay, izinler ve (SMS için) varsayılan uygulama rolünü sırayla alıp geri yüklemeyi başlatır. */
@Composable
fun rememberRestore(context: Context, message: (String) -> Unit): (Category, String?, String?) -> Unit {
    var confirm by remember { mutableStateOf<Request?>(null) }
    var pending by remember { mutableStateOf<Request?>(null) }

    fun start() {
        pending?.let { Scheduler.restore(context, it.category, it.fileId, it.localPath) }
        pending = null
    }

    val smsRole = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Telephony.Sms.getDefaultSmsPackage(context) == context.packageName) start()
        else message("Mesajlar için geçici olarak varsayılan SMS uygulaması olarak seçilmeli.")
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { !it }) {
            message("İzin verilmeden geri yüklenemez")
        } else if (pending?.category == Category.SMS) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles.isRoleHeld(RoleManager.ROLE_SMS)) start()
            else smsRole.launch(roles.createRequestRoleIntent(RoleManager.ROLE_SMS))
        } else start()
    }

    confirm?.let { request ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("${request.category.title} geri yüklensin mi?") },
            text = {
                Text(
                    if (request.category == Category.SMS)
                        "Uygulama geçici olarak varsayılan SMS uygulaması olacak. İşlem bitince eski SMS " +
                            "uygulamanızı hemen geri seçin; bu sürede MMS alınamaz."
                    else "Telefonda bulunmayan öğeler eklenir; mevcut veriler silinmez."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    pending = request
                    permissions.launch(
                        (request.category.readPermissions + request.category.writePermissions).toTypedArray()
                    )
                }) { Text("Geri yükle") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Vazgeç") } }
        )
    }
    return { category, fileId, localPath -> confirm = Request(category, fileId, localPath) }
}

@Composable
fun DefaultSmsWarning(context: Context, running: Boolean, message: (String) -> Unit) {
    if (Telephony.Sms.getDefaultSmsPackage(context) != context.packageName) return
    Section("Dikkat") {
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
}
