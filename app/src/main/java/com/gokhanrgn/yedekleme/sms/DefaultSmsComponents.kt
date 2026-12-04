package com.gokhanrgn.yedekleme.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import com.gokhanrgn.yedekleme.work.Notifications

/*
 * Android yalnızca varsayılan SMS uygulamasının mesaj yazmasına izin verir.
 * Geri yükleme süresince gelen SMS'ler kaybolmasın diye gelen kutusuna kaydedilir.
 */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (parts.isEmpty()) return
        val values = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, parts[0].originatingAddress)
            put(Telephony.Sms.BODY, parts.joinToString("") { it.messageBody.orEmpty() })
            put(Telephony.Sms.DATE, System.currentTimeMillis())
            put(Telephony.Sms.DATE_SENT, parts[0].timestampMillis)
            put(Telephony.Sms.READ, 0)
        }
        context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
        Notifications.show(context, "Yeni SMS: ${parts[0].originatingAddress}. Varsayılan SMS uygulamanızı geri seçin.", 4)
    }
}

class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifications.show(context, "MMS geldi ama alınamadı. Varsayılan SMS uygulamanızı geri seçin.", 5)
    }
}

class RespondService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
