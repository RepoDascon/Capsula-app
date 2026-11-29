package com.capsula.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/**
 * Lê o som que está tocando no celular e transforma em 4 faixas (grave → agudo).
 * O Android exige a permissão de "Microfone" para isso, mas nada é gravado:
 * só a intensidade do som de saída é lida.
 */
object AudioViz {
    const val BANDS = 4
    val bands = MutableStateFlow(FloatArray(BANDS))
    /** true enquanto chegam dados reais; se o aparelho bloquear, as barras voltam à animação simples. */
    val alive = MutableStateFlow(false)

    private var viz: Visualizer? = null
    private val smooth = FloatArray(BANDS)
    private var lastSound = 0L
    private val edges = intArrayOf(1, 3, 8, 20, 64)

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(ctx: Context) {
        if (viz != null || !hasPermission(ctx)) return
        try {
            val v = Visualizer(0)
            v.enabled = false
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = 512.coerceIn(range[0], range[1])
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer?, w: ByteArray?, rate: Int) {}
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                    if (fft != null) process(fft)
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.enabled = true
            viz = v
        } catch (_: Throwable) {
            viz = null
            alive.value = false
        }
    }

    fun stop() {
        viz?.let {
            try {
                it.enabled = false
                it.release()
            } catch (_: Throwable) {
            }
        }
        viz = null
        alive.value = false
        smooth.fill(0f)
        bands.value = FloatArray(BANDS)
    }

    private fun process(fft: ByteArray) {
        val n = fft.size / 2
        var total = 0f
        for (b in 0 until BANDS) {
            var mag = 0f
            var cnt = 0
            val to = min(edges[b + 1], n)
            for (k in edges[b] until to) {
                mag += hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
                cnt++
            }
            val avg = if (cnt > 0) mag / cnt else 0f
            total += avg
            // escala logarítmica + reforço nos agudos (que naturalmente têm menos energia)
            val level = (ln(1f + avg * (1f + b * 0.6f)) / ln(1f + 40f)).coerceIn(0f, 1f)
            smooth[b] = if (level > smooth[b]) level else smooth[b] * 0.8f + level * 0.2f
        }
        val now = SystemClock.elapsedRealtime()
        if (total > 1f) lastSound = now
        alive.value = now - lastSound < 1500
        bands.value = smooth.copyOf()
    }
}

/** Cor marcante da capa do álbum, clareada se for escura demais para o fundo preto. */
fun albumColor(bmp: Bitmap?): Color? {
    if (bmp == null) return null
    return try {
        val p = Palette.from(bmp).maximumColorCount(16).resizeBitmapArea(96 * 96).generate()
        val sw = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.mutedSwatch ?: p.dominantSwatch ?: return null
        val c = Color(sw.rgb)
        if (c.luminance() < 0.25f) lerp(c, Color.White, 0.35f) else c
    } catch (_: Exception) {
        null
    }
}
