package com.capsula.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap

class NotifListener : NotificationListenerService() {

    private val lastSeen = HashMap<String, String>()

    override fun onListenerConnected() {
        Prefs.init(this)
        MediaHub.attach(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!Prefs.config.value.showNotifications) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || sbn.packageName == packageName) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        when (n.category) {
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SYSTEM -> return
        }
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: ""

        // evita repetir o mesmo aviso quando o app só atualiza a notificação
        val sig = "$title|$text"
        if (lastSeen[sbn.key] == sig) return
        lastSeen[sbn.key] = sig
        if (lastSeen.size > 200) lastSeen.clear()

        val icon = try {
            packageManager.getApplicationIcon(sbn.packageName).toBitmap(96, 96)
        } catch (e: Exception) {
            null
        }
        Bus.notif.value = NotifEvent(System.currentTimeMillis(), sbn.packageName, title, text, icon, n.contentIntent)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        lastSeen.remove(sbn.key)
    }
}
