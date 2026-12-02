package com.capsula.alwayson

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Estilos do relógio (chave → nome na tela). */
val CLOCK_STYLES = listOf(
    "THIN" to "Fino",
    "BOLD" to "Encorpado",
    "OUTLINE" to "Contorno",
    "NEON" to "Neon",
    "SERIF" to "Serifado",
    "MONO" to "Monoespaçado",
    "STACKED" to "Empilhado",
    "ANALOG" to "Analógico",
)

/** Posições dos segundos. */
val SECONDS_POSITIONS = listOf(
    "SIDE" to "Ao lado (embaixo)",
    "TOP" to "Ao lado (em cima)",
    "BELOW" to "Abaixo do relógio",
)

/** Quantos "algarismos de largura" o relógio ocupa numa linha (para caber na tela). */
fun clockWidthUnits(cfg: AodConfig): Float {
    val secs = if (cfg.seconds && cfg.secondsPos != "BELOW") 3f * cfg.secondsScale / 100f else 0f
    return when (cfg.clockStyle) {
        "STACKED" -> 2f + if (cfg.seconds && cfg.secondsPos != "BELOW") 3f * cfg.secondsScale / 100f else 0f
        else -> 5f + secs
    }
}

private fun clockTextStyle(style: String, size: TextUnit, color: Color, strokePx: Float): TextStyle {
    val base = TextStyle(
        fontSize = size,
        lineHeight = size * 1.2f,
        color = color,
        fontFeatureSettings = "tnum",
    )
    return when (style) {
        "BOLD" -> base.copy(fontWeight = FontWeight.Bold)
        "OUTLINE" -> base.copy(fontWeight = FontWeight.Bold, drawStyle = Stroke(width = strokePx))
        "NEON" -> base.copy(
            fontWeight = FontWeight.Light,
            shadow = Shadow(color = color, blurRadius = strokePx * 6f),
        )
        "SERIF" -> base.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal)
        "MONO" -> base.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light)
        "STACKED" -> base.copy(fontWeight = FontWeight.Bold, lineHeight = size * 1.02f)
        else -> base.copy(fontWeight = FontWeight.Thin)
    }
}

/**
 * Um algarismo que, ao mudar, desliza para o lugar. Animação própria (sem recorte):
 * o algarismo antigo desce e some enquanto o novo desce de cima e aparece.
 */
@Composable
private fun RollingDigit(ch: Char, style: TextStyle) {
    var current by remember { mutableStateOf(ch) }
    var previous by remember { mutableStateOf<Char?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(ch) {
        if (ch != current) {
            previous = current
            current = ch
            progress.snapTo(0f)
            progress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            previous = null
        }
    }
    val shift = with(LocalDensity.current) { style.fontSize.toPx() * 0.22f }
    val p = progress.value
    Box(contentAlignment = Alignment.Center) {
        previous?.let { old ->
            Text(
                old.toString(), style = style, softWrap = false, overflow = TextOverflow.Visible, maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    translationY = shift * p
                    alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
                },
            )
        }
        Text(
            current.toString(), style = style, softWrap = false, overflow = TextOverflow.Visible, maxLines = 1,
            modifier = Modifier.graphicsLayer {
                translationY = -shift * (1f - p)
                alpha = if (previous == null) 1f else ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
            },
        )
    }
}

@Composable
private fun RollingText(text: String, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEach { ch ->
            if (ch.isDigit()) RollingDigit(ch, style)
            else Text(ch.toString(), style = style, softWrap = false, overflow = TextOverflow.Visible, maxLines = 1)
        }
    }
}

/**
 * Relógio do Always On, no estilo e com os segundos escolhidos nas configurações.
 * [fontSize] é o tamanho dos números grandes; [analogSize] o diâmetro do relógio analógico.
 */
@Composable
fun ClockView(cfg: AodConfig, now: Long, color: Color, fontSize: TextUnit, analogSize: Dp, align: Alignment.Horizontal) {
    val cal = remember(now / 1000) { Calendar.getInstance().apply { timeInMillis = now } }
    val hh = "%02d".format(cal.get(Calendar.HOUR_OF_DAY))
    val mm = "%02d".format(cal.get(Calendar.MINUTE))
    val ss = "%02d".format(cal.get(Calendar.SECOND))

    if (cfg.clockStyle == "ANALOG") {
        AnalogClock(cal, cfg.seconds, color, analogSize)
        return
    }

    val density = LocalDensity.current
    val strokePx = with(density) { fontSize.toPx() * 0.025f }.coerceAtLeast(2f)
    val big = clockTextStyle(cfg.clockStyle, fontSize, color, strokePx)
    val secSize = fontSize * (cfg.secondsScale / 100f)
    val small = clockTextStyle(cfg.clockStyle, secSize, color.copy(alpha = 0.8f), strokePx * cfg.secondsScale / 100f)
    // compensa a diferença de tamanho para alinhar os segundos à base (ou ao topo) dos números
    val gap = with(density) { ((fontSize.toPx() - secSize.toPx()) * 0.16f).toDp() }

    val seconds: @Composable () -> Unit = { RollingText(ss, small) }

    Column(horizontalAlignment = align) {
        if (cfg.clockStyle == "STACKED") {
            Row(verticalAlignment = if (cfg.secondsPos == "TOP") Alignment.Top else Alignment.Bottom) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy((-8).dp)) {
                    RollingText(hh, big)
                    RollingText(mm, big)
                }
                if (cfg.seconds && cfg.secondsPos != "BELOW") {
                    Box(Modifier.padding(start = 8.dp, top = if (cfg.secondsPos == "TOP") gap else 0.dp, bottom = if (cfg.secondsPos == "SIDE") gap else 0.dp)) {
                        seconds()
                    }
                }
            }
        } else {
            Row(verticalAlignment = if (cfg.secondsPos == "TOP") Alignment.Top else Alignment.Bottom) {
                RollingText("$hh:$mm", big)
                if (cfg.seconds && cfg.secondsPos != "BELOW") {
                    Box(Modifier.padding(start = 6.dp, top = if (cfg.secondsPos == "TOP") gap else 0.dp, bottom = if (cfg.secondsPos == "SIDE") gap else 0.dp)) {
                        seconds()
                    }
                }
            }
        }
        if (cfg.seconds && cfg.secondsPos == "BELOW") seconds()
    }
}

/** Relógio de ponteiros, com marcações das horas. */
@Composable
private fun AnalogClock(cal: Calendar, showSeconds: Boolean, color: Color, size: Dp) {
    val h = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
    val m = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
    val s = cal.get(Calendar.SECOND).toFloat()
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = center
        drawCircle(color.copy(alpha = 0.18f), radius = r, style = Stroke(width = r * 0.025f))
        for (i in 0 until 60) {
            val a = (i / 60f) * 2 * PI - PI / 2
            val major = i % 5 == 0
            val inner = r * if (major) 0.84f else 0.92f
            drawLine(
                color.copy(alpha = if (major) 0.9f else 0.3f),
                Offset(c.x + cos(a).toFloat() * inner, c.y + sin(a).toFloat() * inner),
                Offset(c.x + cos(a).toFloat() * r * 0.97f, c.y + sin(a).toFloat() * r * 0.97f),
                strokeWidth = if (major) r * 0.03f else r * 0.012f,
                cap = StrokeCap.Round,
            )
        }
        fun hand(value: Float, total: Float, length: Float, width: Float, col: Color) {
            val a = (value / total) * 2 * PI - PI / 2
            drawLine(
                col,
                Offset(c.x - cos(a).toFloat() * r * 0.08f, c.y - sin(a).toFloat() * r * 0.08f),
                Offset(c.x + cos(a).toFloat() * r * length, c.y + sin(a).toFloat() * r * length),
                strokeWidth = width,
                cap = StrokeCap.Round,
            )
        }
        hand(h, 12f, 0.5f, r * 0.06f, color)
        hand(m, 60f, 0.75f, r * 0.04f, color)
        if (showSeconds) hand(s, 60f, 0.85f, r * 0.015f, Orange)
        drawCircle(color, radius = r * 0.045f, center = c)
    }
}


/** Cores prontas do relógio (chave, nome, cor). */
val CLOCK_COLORS = listOf(
    Triple("WHITE", "Branco", Color(0xFFFFFFFF)),
    Triple("#FF6B6B", "Vermelho", Color(0xFFFF6B6B)),
    Triple("#FFA24C", "Laranja", Color(0xFFFFA24C)),
    Triple("#FFD84D", "Amarelo", Color(0xFFFFD84D)),
    Triple("#5EE38A", "Verde", Color(0xFF5EE38A)),
    Triple("#3FE0D0", "Ciano", Color(0xFF3FE0D0)),
    Triple("#64A8FF", "Azul", Color(0xFF64A8FF)),
    Triple("#A98BFF", "Roxo", Color(0xFFA98BFF)),
    Triple("#FF7EC8", "Rosa", Color(0xFFFF7EC8)),
)

/** Cor do tom personalizado: viva, mas clara o bastante para ler no preto. */
fun hueColor(hue: Int): Color = Color.hsv(hue.coerceIn(0, 360).toFloat() % 360f, 0.55f, 1f)

/**
 * Resolve a cor do relógio pela configuração.
 * [system] é a cor do Material You e [album] a cor da capa da música (se houver).
 */
fun resolveClockColor(cfg: AodConfig, system: Color, album: Color?): Color = when (cfg.clockColor) {
    "SYSTEM" -> system
    "ALBUM" -> album ?: system
    "CUSTOM" -> hueColor(cfg.clockHue)
    else -> CLOCK_COLORS.firstOrNull { it.first == cfg.clockColor }?.third ?: system
}

/** Nome curto da cor escolhida (para o resumo nos ajustes). */
fun clockColorName(cfg: AodConfig): String = when (cfg.clockColor) {
    "SYSTEM" -> "Cor do sistema"
    "ALBUM" -> "Cor do álbum"
    "CUSTOM" -> "Cor personalizada"
    else -> CLOCK_COLORS.firstOrNull { it.first == cfg.clockColor }?.second ?: "Cor do sistema"
}
