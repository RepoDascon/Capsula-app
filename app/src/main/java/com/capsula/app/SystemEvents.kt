package com.capsula.app

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

/** Aviso curto de sistema. icon: chave do ícone (ver infoIcon na interface). */
data class InfoEvent(
    val time: Long,
    val icon: String,
    val title: String,
    val sub: String = "",
    val color: Long = 0xFFFFFFFF,
)

data class VolumeEvent(val time: Long, val stream: Int, val level: Int, val max: Int, val ringer: Int)

/** Eventos do sistema que a cápsula mostra. */
object Sys {
    val info = MutableStateFlow<InfoEvent?>(null)
    val volume = MutableStateFlow<VolumeEvent?>(null)
    val locked = MutableStateFlow(false)
    val unlockEvent = MutableStateFlow(0L)
    /** Próximo alarme do relógio (hora do dia em ms), 0 se não houver. */
    val nextAlarm = MutableStateFlow(0L)
    /** Velocidade da internet em bytes/s: download, upload. */
    val speed = MutableStateFlow(0L to 0L)
    /** Tela ligada. Com a tela apagada, tudo que roda periodicamente fica parado para poupar bateria. */
    val screenOn = MutableStateFlow(true)

    private val handler = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var started = false
    private var firstRinger = true
    private var lastWifi: Boolean? = null
    private var lastVpn: Boolean? = null
    private val samples = ArrayDeque<Pair<Long, Long>>()
    private var lastRx = -1L
    private var lastTx = -1L
    private var netCallback: ConnectivityManager.NetworkCallback? = null

    fun post(icon: String, title: String, sub: String = "", color: Long = 0xFFFFFFFF) {
        info.value = InfoEvent(System.currentTimeMillis(), icon, title, sub, color)
    }

    private val cfg get() = Prefs.config.value

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_SCREEN_ON -> {
                    updateLocked(ctx)
                    screenOn.value = true
                    readNextAlarm(ctx)
                    handler.removeCallbacks(speedTick)
                    handler.post(speedTick)
                    handler.removeCallbacks(alarmTick)
                    handler.postDelayed(alarmTick, 60_000)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    updateLocked(ctx)
                    screenOn.value = false
                    // nada de contas a cada segundo com a tela apagada
                    handler.removeCallbacks(speedTick)
                    handler.removeCallbacks(alarmTick)
                    resetSpeed()
                }
                Intent.ACTION_USER_PRESENT -> {
                    locked.value = false
                    unlockEvent.value = System.currentTimeMillis()
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    if (firstRinger) { firstRinger = false; return }
                    if (!cfg.showRinger) return
                    when (i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, -1)) {
                        AudioManager.RINGER_MODE_SILENT -> post("SILENT", "Silencioso", color = 0xFFFF453A)
                        AudioManager.RINGER_MODE_VIBRATE -> post("VIBRATE", "Vibrar", color = 0xFFFF9F0A)
                        AudioManager.RINGER_MODE_NORMAL -> post("SOUND", "Som ativado", color = 0xFF32D74B)
                    }
                }
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> {
                    if (!cfg.showRinger) return
                    val nm = ctx.getSystemService(NotificationManager::class.java)
                    if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                        post("DND_OFF", "Não perturbe desativado")
                    } else {
                        post("DND_ON", "Não perturbe ativado", color = 0xFFBF5AF2)
                    }
                }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    if (!cfg.showConnections) return
                    if (i.getBooleanExtra("state", false)) post("AIRPLANE", "Modo avião ativado", color = 0xFFFF9F0A)
                    else post("AIRPLANE_OFF", "Modo avião desativado")
                }
                "android.net.wifi.WIFI_AP_STATE_CHANGED" -> {
                    if (!cfg.showConnections) return
                    when (i.getIntExtra("wifi_state", -1)) {
                        13 -> post("HOTSPOT", "Roteador ligado", color = 0xFF32D74B)
                        11 -> post("HOTSPOT_OFF", "Roteador desligado")
                    }
                }
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> readNextAlarm(ctx)
            }
        }
    }

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (started) return
        started = true
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
            addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(ctx.applicationContext, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        } catch (_: Exception) {
        }
        updateLocked(ctx)
        screenOn.value = try {
            ctx.getSystemService(PowerManager::class.java).isInteractive
        } catch (_: Exception) {
            true
        }
        readNextAlarm(ctx)
        startNetwork(ctx)
        handler.post(speedTick)
        handler.postDelayed(alarmTick, 60_000)
    }

    fun stop(ctx: Context) {
        if (!started) return
        started = false
        try { ctx.applicationContext.unregisterReceiver(receiver) } catch (_: Exception) {}
        netCallback?.let {
            try { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        netCallback = null
        handler.removeCallbacks(speedTick)
        handler.removeCallbacks(alarmTick)
    }

    private fun updateLocked(ctx: Context) {
        locked.value = try {
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        } catch (_: Exception) {
            false
        }
    }

    private fun readNextAlarm(ctx: Context) {
        nextAlarm.value = try {
            ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun startNetwork(ctx: Context) {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                val cell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                val pw = lastWifi
                val pv = lastVpn
                lastWifi = wifi
                lastVpn = vpn
                if (pw == null || pv == null || !cfg.showConnections) return
                if (wifi && !pw) post("WIFI", "Wi-Fi conectado", color = 0xFF0A84FF)
                if (!wifi && pw && cell) post("CELL", "Usando dados móveis")
                if (vpn && !pv) post("VPN", "VPN conectada", color = 0xFF32D74B)
                if (!vpn && pv) post("VPN_OFF", "VPN desconectada")
            }

            override fun onLost(network: Network) {
                val pw = lastWifi ?: return
                if (pw && cfg.showConnections) post("WIFI_OFF", "Sem conexão")
                lastWifi = false
                lastVpn = false
            }
        }
        try {
            cm.registerDefaultNetworkCallback(cb, handler)
            netCallback = cb
        } catch (_: Exception) {
        }
    }

    private fun resetSpeed() {
        lastRx = -1
        lastTx = -1
        samples.clear()
        if (speed.value.first != 0L || speed.value.second != 0L) speed.value = 0L to 0L
    }

    /**
     * Mede a velocidade da internet a cada segundo, só com a tela ligada e só se alguma
     * função usa (aviso de velocidade ou informação ao lado da câmera). Sem uso, confere
     * a cada 5 s se passou a ser usada.
     */
    private val speedTick = object : Runnable {
        override fun run() {
            if (!screenOn.value) {
                resetSpeed()
                return // volta a rodar quando a tela acender
            }
            val c = cfg
            val wantSpeed = c.showSpeed || c.sideLeft == "SPEED" || c.sideRight == "SPEED"
            if (!wantSpeed) {
                resetSpeed()
                handler.postDelayed(this, 5000)
                return
            }
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
                // aparelho não informa o tráfego
            } else if (lastRx >= 0 && rx >= lastRx && tx >= lastTx) {
                samples.addLast((rx - lastRx) to (tx - lastTx))
                while (samples.size > 3) samples.removeFirst()
                speed.value = samples.sumOf { it.first } / samples.size to samples.sumOf { it.second } / samples.size
            }
            lastRx = rx
            lastTx = tx
            handler.postDelayed(this, 1000)
        }
    }

    private val alarmTick = object : Runnable {
        override fun run() {
            app?.let { readNextAlarm(it) }
            if (screenOn.value) handler.postDelayed(this, 60_000)
        }
    }
}

/** Detalhes do carregamento: potência (W, pode ser null) e minutos até 100% (null se desconhecido). */
object Power {
    fun details(ctx: Context): Pair<Float?, Int?> {
        val bm = ctx.getSystemService(BatteryManager::class.java) ?: return null to null
        val batt = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val mv = batt?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        // alguns aparelhos informam µA, outros mA; e o sinal varia
        var cur = abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toDouble())
        if (cur > 20_000) cur /= 1000.0 // µA → mA
        val watts = if (mv > 0 && cur > 0 && cur < 20_000) (mv / 1000.0 * cur / 1000.0).toFloat() else null
        val left = try {
            bm.computeChargeTimeRemaining()
        } catch (_: Exception) {
            -1L
        }
        val mins = if (left > 0) (left / 60_000).toInt() else null
        return watts to mins
    }
}

fun fmtSpeed(bps: Long): String = when {
    bps >= 1_000_000 -> "%.1f MB/s".format(bps / 1_000_000.0).replace('.', ',')
    else -> "${bps / 1_000} KB/s"
}

fun fmtMinutes(m: Int): String = if (m >= 60) "${m / 60}h${"%02d".format(m % 60)}" else "${m} min"
