package com.capsula.alwayson

import android.app.AlarmManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

val Green = Color(0xFF34C759)
val Orange = Color(0xFFFF9F0A)

data class AodConfig(
    /** Abrir sozinho ao apagar a tela carregando. */
    val enabled: Boolean = true,
    /** Brilho em %. */
    val brightness: Int = 8,
    /** Mostrar o player de música. */
    val media: Boolean = true,
    /** Mostrar segundos no relógio. */
    val seconds: Boolean = false,
    /** Girar pelo sensor mesmo com a rotação do celular bloqueada. */
    val autoRotate: Boolean = true,
    /** Tons de vermelho entre 22h e 6h. */
    val nightRed: Boolean = true,
    /** THIN (fino) ou BOLD (encorpado). */
    val clockStyle: String = "THIN",
    /** Posição dos segundos: SIDE (ao lado, embaixo), TOP (ao lado, em cima), BELOW (abaixo). */
    val secondsPos: String = "SIDE",
    /** Tamanho dos segundos em % do relógio. */
    val secondsScale: Int = 40,
    /** Mostrar o próximo alarme. */
    val showAlarm: Boolean = true,
    /** Ícones dos apps com notificações pendentes embaixo do relógio. */
    val notifIcons: Boolean = true,
    /** Páginas extras (deslizar para o lado). */
    val pagePhotos: Boolean = true,
    val pageCalendar: Boolean = true,
    /** Luz ambiente nas bordas com as cores da capa do álbum. */
    val ambient: Boolean = true,
    /** Ambilight pulsa com a batida da música (precisa da permissão de áudio). */
    val ambientPulse: Boolean = false,
    /** Cor do relógio: SYSTEM (Material You), ALBUM (capa da música), WHITE, CUSTOM (tom escolhido) ou #RRGGBB. */
    val clockColor: String = "SYSTEM",
    /** Tom (0..360) da cor personalizada. */
    val clockHue: Int = 200,
    /** Mostrar o clima embaixo da data. */
    val weather: Boolean = true,
    /** Cidade digitada; vazio = usar a localização aproximada do celular. */
    val weatherCity: String = "",
)

object Prefs {
    private var sp: SharedPreferences? = null
    private var app: Context? = null
    val config = MutableStateFlow(AodConfig())

    fun init(ctx: Context) {
        if (sp != null) return
        app = ctx.applicationContext
        val p = ctx.applicationContext.getSharedPreferences("alwayson", Context.MODE_PRIVATE)
        sp = p
        config.value = AodConfig(
            enabled = p.getBoolean("enabled", true),
            brightness = p.getInt("brightness", 8),
            media = p.getBoolean("media", true),
            seconds = p.getBoolean("seconds", false),
            autoRotate = p.getBoolean("autoRotate", true),
            nightRed = p.getBoolean("nightRed", true),
            clockStyle = p.getString("clockStyle", "THIN") ?: "THIN",
            secondsPos = p.getString("secondsPos", "SIDE") ?: "SIDE",
            secondsScale = p.getInt("secondsScale", 40),
            showAlarm = p.getBoolean("showAlarm", true),
            notifIcons = p.getBoolean("notifIcons", true),
            pagePhotos = p.getBoolean("pagePhotos", true),
            pageCalendar = p.getBoolean("pageCalendar", true),
            ambient = p.getBoolean("ambient", true),
            ambientPulse = p.getBoolean("ambientPulse", false),
            clockColor = p.getString("clockColor", "SYSTEM") ?: "SYSTEM",
            clockHue = p.getInt("clockHue", 200),
            weather = p.getBoolean("weather", true),
            weatherCity = p.getString("weatherCity", "") ?: "",
        )
    }

    fun update(change: (AodConfig) -> AodConfig) {
        val old = config.value
        val c = change(old)
        config.value = c
        sp?.edit()
            ?.putBoolean("enabled", c.enabled)
            ?.putInt("brightness", c.brightness)
            ?.putBoolean("media", c.media)
            ?.putBoolean("seconds", c.seconds)
            ?.putBoolean("autoRotate", c.autoRotate)
            ?.putBoolean("nightRed", c.nightRed)
            ?.putString("clockStyle", c.clockStyle)
            ?.putString("secondsPos", c.secondsPos)
            ?.putInt("secondsScale", c.secondsScale)
            ?.putBoolean("showAlarm", c.showAlarm)
            ?.putBoolean("notifIcons", c.notifIcons)
            ?.putBoolean("pagePhotos", c.pagePhotos)
            ?.putBoolean("pageCalendar", c.pageCalendar)
            ?.putBoolean("ambient", c.ambient)
            ?.putBoolean("ambientPulse", c.ambientPulse)
            ?.putString("clockColor", c.clockColor)
            ?.putInt("clockHue", c.clockHue)
            ?.putBoolean("weather", c.weather)
            ?.putString("weatherCity", c.weatherCity)
            ?.apply()
    }
}

data class BatteryInfo(val level: Int = -1, val charging: Boolean = false, val temp: Float = 0f)

/** Estado do aparelho lido pelo serviço. */
object DeviceState {
    val battery = MutableStateFlow(BatteryInfo())
    val locked = MutableStateFlow(false)
    /** Próximo alarme (hora do dia em ms), 0 se não houver. */
    val nextAlarm = MutableStateFlow(0L)

    fun readBattery(ctx: Context) {
        try {
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            fromIntent(i)
        } catch (_: Exception) {
        }
    }

    fun fromIntent(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        battery.value = BatteryInfo(
            level * 100 / scale,
            i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
            i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
        )
    }

    fun readLocked(ctx: Context) {
        locked.value = try {
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        } catch (_: Exception) {
            false
        }
    }

    fun readAlarm(ctx: Context) {
        nextAlarm.value = try {
            ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}

/** Potência (W) e minutos até 100% durante a carga; null quando o aparelho não informa. */
object Power {
    fun details(ctx: Context): Pair<Float?, Int?> {
        val bm = ctx.getSystemService(BatteryManager::class.java) ?: return null to null
        val batt = try {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val mv = batt?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        // alguns aparelhos informam µA, outros mA; e o sinal varia
        var cur = abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).toDouble())
        if (cur > 20_000) cur /= 1000.0
        val watts = if (mv > 0 && cur > 0 && cur < 20_000) (mv / 1000.0 * cur / 1000.0).toFloat() else null
        val left = try {
            bm.computeChargeTimeRemaining()
        } catch (_: Exception) {
            -1L
        }
        return watts to (if (left > 0) (left / 60_000).toInt() else null)
    }
}

fun fmtMinutes(m: Int): String = if (m >= 60) "${m / 60}h${"%02d".format(m % 60)}" else "$m min"
