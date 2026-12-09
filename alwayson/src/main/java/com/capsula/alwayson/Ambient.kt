package com.capsula.alwayson

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.content.ContextCompat
import androidx.palette.graphics.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/** Três cores marcantes da capa do álbum, clareadas se estiverem escuras demais para brilhar. */
fun albumPalette(bmp: Bitmap?): List<Color>? {
    if (bmp == null) return null
    return try {
        val p = Palette.from(bmp).maximumColorCount(24).resizeBitmapArea(112 * 112).generate()
        val swatches = listOfNotNull(
            p.vibrantSwatch, p.lightVibrantSwatch, p.darkVibrantSwatch,
            p.mutedSwatch, p.lightMutedSwatch, p.dominantSwatch,
        ).distinctBy { it.rgb }
        if (swatches.isEmpty()) return null
        val cols = swatches.map { sw ->
            val c = Color(sw.rgb)
            if (c.luminance() < 0.2f) lerp(c, Color.White, 0.3f) else c
        }
        List(3) { cols[it % cols.size] }
    } catch (_: Exception) {
        null
    }
}

/**
 * Intensidade do som que está tocando (0..1), para o ambilight pulsar com a música.
 * O Android chama a permissão de "Microfone", mas nada é gravado: só o volume do som de saída é lido.
 */
object AudioLevel {
    val level = MutableStateFlow(0f)
    /**
     * true enquanto chega som de verdade. Muitos celulares não entregam o som quando ele vai
     * para fones Bluetooth ou é tocado pelo chip de áudio (economia de bateria): aí o
     * ambilight pulsa num ritmo simulado.
     */
    val real = MutableStateFlow(false)
    private var viz: Visualizer? = null
    private var smooth = 0f
    private var lastSound = 0L
    private var appCtx: Context? = null
    private var startedAt = 0L
    private var gotSound = false

    /** Resultado da última vez que a música tocou com o Always On aberto (null = nunca testado). */
    fun lastResult(ctx: Context): Boolean? {
        val p = ctx.getSharedPreferences("pulse", Context.MODE_PRIVATE)
        return if (p.contains("real")) p.getBoolean("real", false) else null
    }

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(ctx: Context) {
        if (viz != null || !hasPermission(ctx)) return
        appCtx = ctx.applicationContext
        startedAt = SystemClock.elapsedRealtime()
        gotSound = false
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
        }
    }

    fun stop() {
        // guarda se o som chegou (mostrado nos ajustes), só se tocou tempo suficiente para saber
        val ctx = appCtx
        if (ctx != null && startedAt > 0 && SystemClock.elapsedRealtime() - startedAt > 5000) {
            ctx.getSharedPreferences("pulse", Context.MODE_PRIVATE).edit().putBoolean("real", gotSound).apply()
        }
        startedAt = 0
        real.value = false
        viz?.let {
            try {
                it.enabled = false
                it.release()
            } catch (_: Throwable) {
            }
        }
        viz = null
        smooth = 0f
        level.value = 0f
    }

    private fun process(fft: ByteArray) {
        // graves (onde está a batida): primeiras faixas do espectro
        val n = min(fft.size / 2, 10)
        var mag = 0f
        for (k in 1 until n) mag += hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
        val avg = mag / (n - 1).coerceAtLeast(1)
        val now = SystemClock.elapsedRealtime()
        if (avg > 1f) {
            lastSound = now
            gotSound = true
        }
        real.value = now - lastSound < 1500
        val target = (ln(1f + avg) / ln(1f + 60f)).coerceIn(0f, 1f)
        // sobe rápido na batida, desce devagar
        smooth = if (target > smooth) target else smooth * 0.85f + target * 0.15f
        level.value = if (now - lastSound < 1500) smooth else 0f
    }
}

/**
 * Luz ambiente nas bordas da tela com as cores da capa do álbum. "Respira" devagar e,
 * se [pulse] estiver ligado, fica mais forte nas batidas da música.
 */
@Composable
fun AmbientBackground(colors: List<Color>, playing: Boolean, pulse: Boolean) {
    val c1 by animateColorAsState(colors[0], tween(1500), label = "c1")
    val c2 by animateColorAsState(colors[1], tween(1500), label = "c2")
    val c3 by animateColorAsState(colors[2], tween(1500), label = "c3")
    val audio by AudioLevel.level.collectAsState()
    val real by AudioLevel.real.collectAsState()
    val t = rememberInfiniteTransition(label = "ambient")
    // ritmo simulado (~118 batidas por minuto) quando o celular não entrega o som
    val fake by t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 508
            0f at 0
            0.8f at 70 using FastOutSlowInEasing
            0.15f at 360
            0f at 508
        }),
        label = "fake",
    )
    val source = when {
        !pulse || !playing -> 0f
        real -> audio
        else -> fake * 0.7f
    }
    val beat by animateFloatAsState(source, spring(dampingRatio = 0.7f, stiffness = 300f), label = "beat")
    val breath by t.animateFloat(0.75f, 1f, infiniteRepeatable(tween(4200), RepeatMode.Reverse), label = "breath")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    val on by animateFloatAsState(if (playing) 1f else 0.45f, tween(1200), label = "on")

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val base = min(w, h)
        val strength = (0.42f * breath + 0.38f * beat) * on
        val edge = base * (0.30f + 0.12f * beat)

        // bordas (como a luz atrás de uma TV)
        drawRect(
            Brush.horizontalGradient(listOf(c1.copy(alpha = strength), Color.Transparent), 0f, edge),
            size = Size(edge, h),
        )
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, c2.copy(alpha = strength)), w - edge, w),
            topLeft = Offset(w - edge, 0f), size = Size(edge, h),
        )
        drawRect(
            Brush.verticalGradient(listOf(c3.copy(alpha = strength * 0.8f), Color.Transparent), 0f, edge),
            size = Size(w, edge),
        )
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, lerp(c1, c2, 0.5f).copy(alpha = strength * 0.8f)), h - edge, h),
            topLeft = Offset(0f, h - edge), size = Size(w, edge),
        )
        // brilho suave que passeia devagar pela tela
        val cx = w * (0.25f + 0.5f * drift)
        val cy = h * (0.7f - 0.4f * drift)
        drawCircle(
            Brush.radialGradient(listOf(c2.copy(alpha = strength * 0.35f), Color.Transparent), Offset(cx, cy), base * 0.6f),
            radius = base * 0.6f, center = Offset(cx, cy),
        )
    }
}
