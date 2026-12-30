package com.capsula.app

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Um alarme da Cápsula. [days]: bit 0 = domingo … bit 6 = sábado; 0 = toca uma vez só.
 */
data class CapAlarm(
    val id: Int,
    val hour: Int,
    val minute: Int,
    val days: Int = 0,
    val label: String = "",
    val enabled: Boolean = true,
)

/** Recebe a hora do alarme do sistema (funciona com a tela desligada). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alarms.init(context)
        Clock.init(context)
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Alarms.schedule(context)
            else -> Alarms.onFire(context, intent.getIntExtra("id", -1))
        }
    }
}

/** Alarme do app Relógio do celular, lido da notificação dele (com os botões que ele oferece). */
data class ClockNotif(val key: String, val title: String, val text: String, val actions: List<Pair<String, PendingIntent>>)

object Alarms {
    val list = MutableStateFlow<List<CapAlarm>>(emptyList())
    /** Soneca em andamento: id do alarme e quando volta a tocar (0 = nenhuma). */
    val snoozeId = MutableStateFlow(-1)
    val snoozeAt = MutableStateFlow(0L)
    /** Notificação de alarme do app Relógio (próximo alarme ou tocando), se houver. */
    val clockNotif = MutableStateFlow<ClockNotif?>(null)

    val ClockPackages = setOf(
        "com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock",
        "com.oneplus.deskclock", "com.miui.clock", "com.coloros.alarmclock",
    )

    private var app: Context? = null

    fun init(ctx: Context) {
        if (app != null) return
        app = ctx.applicationContext
        val sp = sp(ctx)
        list.value = try {
            val arr = JSONArray(sp.getString("list", "[]"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CapAlarm(
                    o.getInt("id"), o.getInt("h"), o.getInt("m"), o.optInt("d", 0),
                    o.optString("l", ""), o.optBoolean("on", true),
                )
            }.sortedBy { it.hour * 60 + it.minute }
        } catch (_: Exception) {
            emptyList()
        }
        snoozeId.value = sp.getInt("snoozeId", -1)
        snoozeAt.value = sp.getLong("snoozeAt", 0L)
        if (snoozeAt.value < System.currentTimeMillis() - 60_000) clearSnooze()
    }

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("alarms", Context.MODE_PRIVATE)

    private fun save() {
        val ctx = app ?: return
        val arr = JSONArray()
        list.value.forEach {
            arr.put(JSONObject().put("id", it.id).put("h", it.hour).put("m", it.minute).put("d", it.days).put("l", it.label).put("on", it.enabled))
        }
        sp(ctx).edit().putString("list", arr.toString())
            .putInt("snoozeId", snoozeId.value).putLong("snoozeAt", snoozeAt.value).apply()
        schedule(ctx)
    }

    fun newId(): Int = (list.value.maxOfOrNull { it.id } ?: 0) + 1

    fun upsert(a: CapAlarm) {
        list.value = (list.value.filter { it.id != a.id } + a).sortedBy { it.hour * 60 + it.minute }
        if (snoozeId.value == a.id) clearSnooze()
        save()
    }

    fun delete(id: Int) {
        list.value = list.value.filter { it.id != id }
        if (snoozeId.value == id) clearSnooze()
        save()
    }

    fun setEnabled(id: Int, on: Boolean) {
        list.value = list.value.map { if (it.id == id) it.copy(enabled = on) else it }
        if (!on && snoozeId.value == id) clearSnooze()
        save()
    }

    private fun clearSnooze() {
        snoozeId.value = -1
        snoozeAt.value = 0L
    }

    /** Próxima vez que [a] toca, a partir de [from] (ms). */
    fun nextTrigger(a: CapAlarm, from: Long = System.currentTimeMillis()): Long {
        val c = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, a.hour)
            set(Calendar.MINUTE, a.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= from) c.add(Calendar.DAY_OF_YEAR, 1)
        if (a.days != 0) {
            repeat(7) {
                val dow = c.get(Calendar.DAY_OF_WEEK) - 1 // 0 = domingo
                if (a.days and (1 shl dow) != 0) return c.timeInMillis
                c.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return c.timeInMillis
    }

    /** O próximo alarme da Cápsula a tocar: (id, quando). */
    fun upcoming(): Pair<Int, Long>? {
        val now = System.currentTimeMillis()
        val cands = list.value.filter { it.enabled }.map { it.id to nextTrigger(it, now) }.toMutableList()
        if (snoozeAt.value > now) cands += snoozeId.value to snoozeAt.value
        return cands.minByOrNull { it.second }
    }

    private fun firePending(ctx: Context, id: Int) = PendingIntent.getBroadcast(
        ctx, 8, Intent(ctx, AlarmReceiver::class.java).setAction("com.capsula.app.ALARM").putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Agenda só o próximo alarme; quando ele toca, agenda o seguinte. */
    fun schedule(ctx: Context) {
        init(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val next = upcoming()
        val pi = firePending(ctx, next?.first ?: -1)
        if (next == null) {
            try { am.cancel(pi) } catch (_: Exception) {}
            return
        }
        val show = PendingIntent.getActivity(
            ctx, 9, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            // setAlarmClock: hora exata, acorda o celular e aparece como "próximo alarme" no sistema
            am.setAlarmClock(AlarmManager.AlarmClockInfo(next.second, show), pi)
        } catch (_: SecurityException) {
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.second, pi) } catch (_: Exception) {}
        }
    }

    fun onFire(ctx: Context, id: Int) {
        init(ctx)
        val now = System.currentTimeMillis()
        val snoozed = id == snoozeId.value && snoozeAt.value in 1..(now + 5_000)
        val a = list.value.firstOrNull { it.id == id }
        if (a == null || (!a.enabled && !snoozed)) { schedule(ctx); return }
        if (snoozed) clearSnooze()
        // alarme de uma vez só: desliga depois de tocar
        if (a.days == 0 && !snoozed) list.value = list.value.map { if (it.id == id) it.copy(enabled = false) else it }
        save()
        Clock.ringAlarm(a.id, a.label.ifBlank { "Alarme" } + " · " + "%02d:%02d".format(a.hour, a.minute))
        try {
            ctx.startActivity(
                Intent(ctx, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            )
        } catch (_: Exception) {
        }
    }

    fun snooze(minutes: Int = 10) {
        val id = Clock.ringAlarmId.value
        Clock.stopAlarm()
        if (id < 0) return
        snoozeId.value = id
        snoozeAt.value = System.currentTimeMillis() + minutes * 60_000L
        save()
    }

    fun cancelSnooze() {
        clearSnooze()
        save()
    }

    // ---------- app Relógio ----------

    fun onClockNotification(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val isAlarm = n.category == Notification.CATEGORY_ALARM ||
            n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.contains("alarm", true) == true ||
            (n.actions?.isNotEmpty() == true)
        if (!isAlarm) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Alarme"
        val text = (ex.getCharSequence(Notification.EXTRA_TEXT) ?: ex.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString() ?: ""
        val actions = n.actions.orEmpty().mapNotNull { act ->
            val label = act.title?.toString() ?: return@mapNotNull null
            val pi = act.actionIntent ?: return@mapNotNull null
            if (act.remoteInputs?.isNotEmpty() == true) return@mapNotNull null
            label to pi
        }
        clockNotif.value = ClockNotif(sbn.key, title, text, actions)
    }

    fun onClockNotificationRemoved(sbn: StatusBarNotification) {
        if (clockNotif.value?.key == sbn.key) clockNotif.value = null
    }

    fun openClockAlarms(ctx: Context) {
        try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun daysText(days: Int): String {
        if (days == 0) return "Uma vez"
        if (days == 0x7F) return "Todos os dias"
        if (days == 0x3E) return "Dias úteis"
        if (days == 0x41) return "Fim de semana"
        val names = listOf("dom", "seg", "ter", "qua", "qui", "sex", "sáb")
        return (0..6).filter { days and (1 shl it) != 0 }.joinToString(", ") { names[it] }
    }
}
