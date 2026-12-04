package com.gokhanrgn.yedekleme.data

import android.Manifest
import android.os.Build
import com.gokhanrgn.yedekleme.BuildConfig

enum class Category(val title: String, val fileName: String?) {
    CONTACTS("Rehber", "rehber.json"),
    SMS("Mesajlar", "mesajlar.json"),
    CALLS("Arama kayıtları", "aramalar.json"),
    CALENDAR("Takvim", "takvim.json"),
    PHOTOS("Fotoğraflar", null),
    APPS("Uygulamalar", null);

    companion object {
        /** Bu sürümde kullanılabilen kategoriler. */
        val available: List<Category> get() = entries.filter { BuildConfig.SMS || it != SMS }
    }

    /** Yedekleme için gereken izinler. */
    val readPermissions: List<String>
        get() = when (this) {
            CONTACTS -> listOf(Manifest.permission.READ_CONTACTS)
            SMS -> listOf(Manifest.permission.READ_SMS)
            CALLS -> listOf(Manifest.permission.READ_CALL_LOG)
            CALENDAR -> listOf(Manifest.permission.READ_CALENDAR)
            PHOTOS -> listOf(
                if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
                else Manifest.permission.READ_EXTERNAL_STORAGE
            )
            APPS -> emptyList()
        }

    val writePermissions: List<String>
        get() = when (this) {
            CONTACTS -> listOf(Manifest.permission.WRITE_CONTACTS)
            CALLS -> listOf(Manifest.permission.WRITE_CALL_LOG)
            CALENDAR -> listOf(Manifest.permission.WRITE_CALENDAR)
            else -> emptyList()
        }
}

data class RunRecord(
    val time: Long,
    val counts: Map<Category, Int>,
    val bytes: Long,
    val errors: List<String>
)
