package com.capsula.app

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.WindowManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Modo compatível com bancos: a cápsula roda com a permissão "Sobrepor a outros apps",
 * sem usar Acessibilidade. O app em primeiro plano vem do "Acesso ao uso" (opcional).
 */
class OverlayService : Service() {

    companion object {
        private const val CHANNEL = "capsula_ativa"

        fun canDraw(ctx: Context) = Settings.canDrawOverlays(ctx)

        fun hasUsageAccess(ctx: Context): Boolean = try {
            val ops = ctx.getSystemService(AppOpsManager::class.java)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) ==
                AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }

        /** Liga o modo sobreposição se ele foi escolhido e a Acessibilidade não está rodando. */
        fun startIfWanted(ctx: Context) {
            Prefs.init(ctx)
            if (!Prefs.config.value.overlayMode || CapsuleService.instance != null || !canDraw(ctx)) return
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, OverlayService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, OverlayService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private var host: CapsuleHost? = null
    private val handler = Handler(Looper.getMainLooper())
    private val scope = kotlinx.coroutines.MainScope()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        goForeground()
        if (CapsuleService.instance != null || !canDraw(this)) {
            stopSelf()
            return
        }
        host = CapsuleHost(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null).also { it.start() }
        // com a tela apagada não há app em primeiro plano para descobrir
        scope.launch {
            Sys.screenOn.collect { on ->
                handler.removeCallbacks(usagePoll)
                if (on) handler.post(usagePoll)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host?.configChanged()
    }

    override fun onDestroy() {
        scope.cancel()
        handler.removeCallbacks(usagePoll)
        host?.destroy()
        host = null
        super.onDestroy()
    }

    /** O Android exige uma notificação fixa para manter o app rodando. */
    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Cápsula ativa", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Mantém a cápsula funcionando no modo sobreposição. Pode ser minimizada."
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
            .setContentTitle("Cápsula ativa")
            .setContentText("Modo sobreposição (compatível com bancos)")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    /** Descobre o app em primeiro plano pelo "Acesso ao uso" (para ocultar em apps e automações). */
    private val usagePoll = object : Runnable {
        override fun run() {
            if (!Sys.screenOn.value) return
            // só consulta quando alguma função precisa saber o app aberto
            val c = Prefs.config.value
            val needed = c.hideApps.isNotEmpty() || c.hideGames || c.touchApps.isNotEmpty() ||
                c.rules.any { it.enabled && (it.trigger == Trigger.APP_OPEN.name || it.trigger == Trigger.APP_CLOSE.name) }
            if (!needed || !hasUsageAccess(this@OverlayService)) {
                handler.postDelayed(this, 5000)
                return
            }
            try {
                val usm = getSystemService(UsageStatsManager::class.java)
                val now = System.currentTimeMillis()
                val events = usm.queryEvents(now - 10_000, now)
                val e = UsageEvents.Event()
                var pkg: String? = null
                var cls: String? = null
                while (events.hasNextEvent()) {
                    events.getNextEvent(e)
                    if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                        pkg = e.packageName
                        cls = e.className
                    }
                }
                if (pkg != null) host?.onForeground(pkg, cls)
            } catch (_: Exception) {
            }
            handler.postDelayed(this, 1000)
        }
    }
}

/** Religa o modo sobreposição depois de reiniciar o celular. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            OverlayService.startIfWanted(context)
            Alarms.schedule(context)
        }
    }
}
