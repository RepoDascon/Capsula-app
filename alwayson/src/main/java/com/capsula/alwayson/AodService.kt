package com.capsula.alwayson

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Serviço leve que fica de olho na tela: quando ela apaga com o celular carregando,
 * abre o Always On. O Android exige uma notificação fixa para mantê-lo rodando.
 */
class AodService : Service() {

    companion object {
        private const val CHANNEL = "alwayson_ativo"

        fun start(ctx: Context) {
            Prefs.init(ctx)
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, AodService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private var firstBattery = true

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    DeviceState.readLocked(c)
                    AlwaysOn.onScreenOff(c)
                }
                Intent.ACTION_SCREEN_ON -> DeviceState.readLocked(c)
                Intent.ACTION_USER_PRESENT -> {
                    DeviceState.locked.value = false
                    AlwaysOn.onUnlocked()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val was = DeviceState.battery.value.charging
                    DeviceState.fromIntent(i)
                    if (!firstBattery && !was && DeviceState.battery.value.charging) {
                        AlwaysOn.onPlugged()
                        // abre na hora ao conectar, se a tela estiver apagada ou bloqueada
                        AlwaysOn.onChargerConnected(c)
                    }
                    firstBattery = false
                }
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> DeviceState.readAlarm(c)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        goForeground()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        } catch (_: Exception) {
        }
        DeviceState.readBattery(this)
        DeviceState.readLocked(this)
        DeviceState.readAlarm(this)
        MediaHub.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Always On ativo", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Mantém o Always On pronto para abrir ao carregar. Pode ser minimizada."
                    setShowBadge(false)
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Always On pronto")
            .setContentText("Abre ao apagar a tela com o celular carregando")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }
}

/** Religa o serviço depois de reiniciar o celular ou atualizar o app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        if (Prefs.config.value.enabled) AodService.start(context)
    }
}
