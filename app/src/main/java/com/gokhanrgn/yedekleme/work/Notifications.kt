package com.gokhanrgn.yedekleme.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.gokhanrgn.yedekleme.R

object Notifications {
    private const val CHANNEL = "yedekleme"

    private fun build(context: Context, text: String, ongoing: Boolean): Notification {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Yedekleme", NotificationManager.IMPORTANCE_LOW)
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("Yedekle")
            .setContentText(text)
            .setOngoing(ongoing)
            .build()
    }

    fun foreground(context: Context, text: String) =
        ForegroundInfo(1, build(context, text, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    fun show(context: Context, text: String, id: Int = 2) {
        context.getSystemService(NotificationManager::class.java).notify(id, build(context, text, false))
    }
}
