package com.capsula.app

import android.app.Notification
import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap

class NotifListener : NotificationListenerService() {

    companion object {
        var instance: NotifListener? = null
            private set

        /** Liga/desliga o Não Perturbe (usado pelas automações). */
        fun setDnd(on: Boolean): Boolean {
            val l = instance ?: return false
            return try {
                l.requestInterruptionFilter(
                    if (on) NotificationListenerService.INTERRUPTION_FILTER_PRIORITY
                    else NotificationListenerService.INTERRUPTION_FILTER_ALL
                )
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private val lastSeen = HashMap<String, String>()

    override fun onListenerConnected() {
        instance = this
        Prefs.init(this)
        MediaHub.attach(this)
        try {
            activeNotifications?.forEach {
                handleLive(it)
                if (it.packageName in Alarms.ClockPackages) Alarms.onClockNotification(it)
            }
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    /** Ícone do app (guardado: apps de navegação atualizam a notificação a cada segundo). */
    private val icons = HashMap<String, android.graphics.Bitmap?>()

    private fun appIcon(pkg: String) = icons.getOrPut(pkg) {
        if (icons.size > 60) icons.clear()
        try {
            packageManager.getApplicationIcon(pkg).toBitmap(96, 96)
        } catch (e: Exception) {
            null
        }
    }

    /** Notificações contínuas dos apps escolhidos viram atividades ao vivo. */
    private fun handleLive(sbn: StatusBarNotification): Boolean {
        val cfg = Prefs.config.value
        if (!cfg.liveEnabled || sbn.packageName !in cfg.liveApps) return false
        val n = sbn.notification ?: return false
        if (!sbn.isOngoing || n.category == Notification.CATEGORY_TRANSPORT) return false
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_SUB_TEXT))
            ?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return false
        val max = ex.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val prog = ex.getInt(Notification.EXTRA_PROGRESS, 0)
        val indeterminate = ex.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        val pct = if (max > 0 && !indeterminate) (prog * 100 / max).coerceIn(0, 100) else -1
        Live.upsert(
            LiveItem(sbn.key, sbn.packageName, title, text, appIcon(sbn.packageName), pct, n.contentIntent, System.currentTimeMillis())
        )
        return true
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName in Alarms.ClockPackages) Alarms.onClockNotification(sbn)
        if (handleLive(sbn)) return
        val cfg = Prefs.config.value
        if (!cfg.showNotifications && !cfg.edgeLighting) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || sbn.packageName == packageName) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        when (n.category) {
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SYSTEM -> return
        }
        // respeita o Não Perturbe
        try {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL) {
                val ranking = Ranking()
                if (currentRanking.getRanking(sbn.key, ranking) && !ranking.matchesInterruptionFilter()) return
            }
        } catch (_: Exception) {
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

        Bus.notif.value = NotifEvent(System.currentTimeMillis(), sbn.packageName, title, text, appIcon(sbn.packageName), n.contentIntent)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        lastSeen.remove(sbn.key)
        Live.remove(sbn.key)
        Alarms.onClockNotificationRemoved(sbn)
    }
}
