package com.capsula.alwayson

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
 * Luz ambiente nas bordas da tela com as cores da capa do álbum. "Respira" devagar.
 */
@Composable
fun AmbientBackground(colors: List<Color>, playing: Boolean) {
    val c1 by animateColorAsState(colors[0], tween(1500), label = "c1")
    val c2 by animateColorAsState(colors[1], tween(1500), label = "c2")
    val c3 by animateColorAsState(colors[2], tween(1500), label = "c3")
    val t = rememberInfiniteTransition(label = "ambient")
    val breath by t.animateFloat(0.75f, 1f, infiniteRepeatable(tween(4200), RepeatMode.Reverse), label = "breath")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    val on by animateFloatAsState(if (playing) 1f else 0.45f, tween(1200), label = "on")

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val base = min(w, h)
        val strength = 0.5f * breath * on
        val edge = base * 0.32f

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
