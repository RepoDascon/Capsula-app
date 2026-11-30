package com.capsula.app

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import kotlinx.coroutines.flow.MutableStateFlow

enum class Action(val label: String) {
    NONE("Nada"),
    EXPAND("Expandir painel"),
    MEDIA_PLAY_PAUSE("Play / Pause"),
    MEDIA_NEXT("Próxima faixa"),
    MEDIA_PREV("Faixa anterior"),
    FLASHLIGHT("Lanterna"),
    SCREENSHOT("Captura de tela"),
    NOTIFICATIONS("Abrir notificações"),
    QUICK_SETTINGS("Configurações rápidas"),
    LOCK("Bloquear tela"),
    HOME("Tela inicial"),
    BACK("Voltar"),
    RECENTS("Apps recentes"),
    CODES("Mostrar códigos"),
    TIMER("Abrir timer"),
    STOPWATCH("Iniciar/pausar cronômetro"),
    NOISE("Alternar controle de ruído (Buds)"),
    QUICK_NOTE("Nova nota rápida"),
    DISMISS("Dispensar aviso"),
    OPEN_APP("Abrir um app");

    companion object {
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: NONE
    }
}

data class NotifEvent(
    val time: Long,
    val pkg: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val intent: PendingIntent?,
)

data class BatteryInfo(val level: Int, val charging: Boolean, val temp: Float = 0f)

/** Estado compartilhado entre o serviço, a cápsula e a tela de configurações. */
object Bus {
    val notif = MutableStateFlow<NotifEvent?>(null)
    /** level = -1 enquanto ainda não foi lida. */
    val battery = MutableStateFlow(BatteryInfo(-1, false))
    val chargeEvent = MutableStateFlow(0L)
    val expanded = MutableStateFlow(false)
    val page = MutableStateFlow(0)
    /** true quando a cápsula está escondida automaticamente (tela cheia, jogo, app escolhido). */
    val hidden = MutableStateFlow(false)
    val hideReason = MutableStateFlow<String?>(null)
    /** Largura ocupada pela cápsula principal agora (dp), para as extras saírem do caminho. */
    val mainWidth = MutableStateFlow(0f)
    /** false se este aparelho não informa tela cheia para a cápsula. */
    val fullscreenSupported = MutableStateFlow(false)
}

fun sendPendingIntent(ctx: Context, pi: PendingIntent): Boolean = try {
    val opts = ActivityOptions.makeBasic()
    if (Build.VERSION.SDK_INT >= 34) {
        @Suppress("DEPRECATION")
        opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
    }
    pi.send(ctx, 0, null, null, null, null, opts.toBundle())
    true
} catch (e: Exception) {
    false
}

object Torch {
    val on = MutableStateFlow(false)
    /** Intensidade máxima suportada (1 = sem ajuste; Android 13+ e aparelhos compatíveis). */
    val maxLevel = MutableStateFlow(1)
    val level = MutableStateFlow(1)
    private var camId: String? = null
    private var ready = false

    fun init(ctx: Context) {
        if (ready) return
        try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            camId = cm.cameraIdList.firstOrNull { id ->
                val ch = cm.getCameraCharacteristics(id)
                ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            val id = camId
            if (id != null && Build.VERSION.SDK_INT >= 33) {
                val ch = cm.getCameraCharacteristics(id)
                maxLevel.value = ch.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                level.value = ch.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1
            }
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == camId) on.value = enabled
                }

                override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
                    if (cameraId == camId) level.value = newStrengthLevel
                }
            }, Handler(Looper.getMainLooper()))
            ready = true
        } catch (_: Exception) {
        }
    }

    /** 0 desliga; 1..máximo liga com essa intensidade. */
    fun setLevel(ctx: Context, lvl: Int) {
        init(ctx)
        val id = camId ?: return
        val cm = ctx.getSystemService(CameraManager::class.java)
        try {
            if (lvl <= 0) {
                cm.setTorchMode(id, false)
            } else if (Build.VERSION.SDK_INT >= 33 && maxLevel.value > 1) {
                level.value = lvl.coerceIn(1, maxLevel.value)
                cm.turnOnTorchWithStrengthLevel(id, level.value)
            } else {
                cm.setTorchMode(id, true)
            }
        } catch (_: Exception) {
        }
    }

    fun toggle(ctx: Context) {
        init(ctx)
        val id = camId ?: return
        if (id.isNotEmpty()) setLevel(ctx, if (on.value) 0 else level.value)
    }
}

object Codes {
    fun render(content: String, format: String, size: Int): Bitmap? = try {
        val bar = format == "BAR"
        val fmt = if (bar) BarcodeFormat.CODE_128 else BarcodeFormat.QR_CODE
        val m = MultiFormatWriter().encode(
            content, fmt, size, if (bar) size / 3 else size,
            mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8"),
        )
        val w = m.width
        val h = m.height
        val px = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) px[y * w + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, w, 0, 0, w, h) }
    } catch (e: Exception) {
        null
    }
}

object AppInfo {
    fun load(ctx: Context, pkg: String): Pair<ImageBitmap?, String> = try {
        val pm = ctx.packageManager
        val ai = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationIcon(ai).toBitmap(128, 128).asImageBitmap() to pm.getApplicationLabel(ai).toString()
    } catch (e: Exception) {
        null to pkg
    }
}
