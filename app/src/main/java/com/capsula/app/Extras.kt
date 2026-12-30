package com.capsula.app

import android.content.ClipData
import android.content.ClipboardManager
import android.media.AudioManager
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.AirplanemodeInactive
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoNotDisturbOff
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HeadsetOff
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material.icons.filled.WifiTetheringOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.random.Random

// ---------- iluminação nas bordas ----------

@Composable
fun EdgeGlow(color: Color, radiusDp: Float, token: Long, onDone: () -> Unit) {
    val a = remember(token) { Animatable(0f) }
    LaunchedEffect(token) {
        repeat(2) {
            a.animateTo(1f, tween(420))
            a.animateTo(0.25f, tween(420))
        }
        a.animateTo(0f, tween(500))
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val r = radiusDp.dp.toPx()
        listOf(22.dp to 0.10f, 12.dp to 0.22f, 4.dp to 1f).forEach { (w, alpha) ->
            val sw = w.toPx()
            drawRoundRect(
                color = color.copy(alpha = alpha * a.value),
                topLeft = Offset(sw / 2, sw / 2),
                size = Size(size.width - sw, size.height - sw),
                cornerRadius = CornerRadius(r),
                style = Stroke(sw),
            )
        }
    }
}

// ---------- avisos e estados compactos ----------

fun infoIcon(key: String): ImageVector = when (key) {
    "SILENT" -> Icons.Filled.NotificationsOff
    "VIBRATE" -> Icons.Filled.Vibration
    "SOUND" -> Icons.Filled.NotificationsActive
    "DND_ON" -> Icons.Filled.DoNotDisturbOn
    "DND_OFF" -> Icons.Filled.DoNotDisturbOff
    "AIRPLANE" -> Icons.Filled.AirplanemodeActive
    "AIRPLANE_OFF" -> Icons.Filled.AirplanemodeInactive
    "HOTSPOT" -> Icons.Filled.WifiTethering
    "HOTSPOT_OFF" -> Icons.Filled.WifiTetheringOff
    "WIFI" -> Icons.Filled.Wifi
    "WIFI_OFF" -> Icons.Filled.WifiOff
    "CELL" -> Icons.Filled.SignalCellularAlt
    "VPN" -> Icons.Filled.VpnKey
    "VPN_OFF" -> Icons.Filled.LockOpen
    "FULL" -> Icons.Filled.BatteryFull
    "POMO_BREAK" -> Icons.Filled.Coffee
    "POMO_FOCUS" -> Icons.Filled.CenterFocusStrong
    "HOT" -> Icons.Filled.Thermostat
    "ANC" -> Icons.Filled.Headphones
    "AMBIENT" -> Icons.Filled.Hearing
    "NOISE_OFF" -> Icons.Filled.HeadsetOff
    else -> Icons.Filled.Info
}

/** Card de aviso: aparece abaixo da câmera, com ícone, título e subtítulo. */
@Composable
fun CardPill(
    cfg: Config,
    leading: @Composable () -> Unit,
    title: String,
    sub: String,
    subColor: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub.isNotBlank()) Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = subColor ?: LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        if (bottom != null) {
            Spacer(Modifier.height(10.dp))
            bottom()
        }
    }
}

@Composable
fun IconCircle(icon: ImageVector, color: Color) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = color) }
}

@Composable
fun InfoPill(cfg: Config, ev: InfoEvent) {
    val c = Color(ev.color)
    CardPill(cfg, { IconCircle(infoIcon(ev.icon), c) }, ev.title, ev.sub)
}

@Composable
fun ChargeCard(cfg: Config) {
    val ctx = LocalContext.current
    val b by Bus.battery.collectAsState()
    val tick = ticker(2000)
    val details = remember(tick) { Power.details(ctx) }
    val parts = listOfNotNull(
        details.first?.let { "%.1f W".format(it).replace('.', ',') },
        details.second?.let { "cheio em ${fmtMinutes(it)}" },
    )
    CardPill(
        cfg,
        { IconCircle(Icons.Filled.Bolt, Green) },
        "Carregando",
        parts.joinToString(" • ").ifEmpty { "Conectado ao carregador" },
        trailing = { if (b.level >= 0) BatteryRing(b.level, 44.dp) },
    )
}

/** Compacto: ícone à esquerda da câmera e conteúdo à direita. */
@Composable
fun CompactPill(cfg: Config, extra: Int, left: @Composable () -> Unit, right: @Composable () -> Unit) {
    Row(
        Modifier.height(cfg.height.dp).width((cfg.width + cfg.height * 2 + extra).dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        left()
        right()
    }
}

@Composable
fun VolumePill(cfg: Config, v: VolumeEvent) {
    val icon = when {
        v.stream == AudioManager.STREAM_RING && v.ringer == AudioManager.RINGER_MODE_SILENT -> Icons.Filled.NotificationsOff
        v.stream == AudioManager.STREAM_RING && v.ringer == AudioManager.RINGER_MODE_VIBRATE -> Icons.Filled.Vibration
        v.stream == AudioManager.STREAM_RING -> Icons.Filled.NotificationsActive
        v.level == 0 -> Icons.Filled.VolumeOff
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }
    val target = if (v.max > 0) v.level.toFloat() / v.max else 0f
    val p by animateFloatAsState(target, spring(stiffness = 600f), label = "vol")
    CompactPill(cfg, 100, { Icon(icon, null, Modifier.size(22.dp)) }) {
        LinearProgressIndicator(
            progress = { p },
            modifier = Modifier.width(72.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.White.copy(alpha = 0.15f),
            drawStopIndicator = {},
        )
    }
}

@Composable
fun UnlockPill(cfg: Config) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(220)
        open = true
    }
    val s by animateFloatAsState(if (open) 1.15f else 1f, spring(dampingRatio = 0.4f, stiffness = 500f), label = "lock")
    CompactPill(cfg, 8, {
        Crossfade(open, label = "lockIcon") { o ->
            Icon(if (o) Icons.Filled.LockOpen else Icons.Filled.Lock, null, Modifier.size(20.dp).scale(s))
        }
    }) { Spacer(Modifier.size(1.dp)) }
}

@Composable
fun LockedPill(cfg: Config) {
    CompactPill(cfg, 8, { Icon(Icons.Filled.Lock, null, Modifier.size(20.dp)) }) { Spacer(Modifier.size(1.dp)) }
}

@Composable
fun SpeedPill(cfg: Config) {
    val sp by Sys.speed.collectAsState()
    val up = sp.second > sp.first
    CompactPill(cfg, 90, {
        Icon(if (up) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }) {
        Text(fmtSpeed(if (up) sp.second else sp.first), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun NextAlarmPill(cfg: Config, at: Long) {
    val tick = ticker(30_000)
    val mins = remember(tick, at) { ((at - System.currentTimeMillis()) / 60_000).toInt().coerceAtLeast(0) }
    CompactPill(cfg, 72, { Icon(Icons.Filled.Alarm, null, Modifier.size(20.dp), tint = Orange) }) {
        Text(fmtMinutes(mins), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = Orange)
    }
}

// ---------- atividades ao vivo ----------

@Composable
fun AppIconCircle(bmp: android.graphics.Bitmap?, size: Dp) {
    val img = remember(bmp) { bmp?.asImageBitmap() }
    if (img != null) Image(img, null, Modifier.size(size).clip(CircleShape))
    else Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
}

@Composable
fun LivePill(cfg: Config, item: LiveItem) {
    CompactPill(cfg, 40, { AppIconCircle(item.icon, (cfg.height - 10).dp) }) {
        if (item.progress >= 0) {
            CircularProgressIndicator(
                progress = { item.progress / 100f },
                modifier = Modifier.size((cfg.height - 14).dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                trackColor = Color.White.copy(alpha = 0.15f),
                strokeCap = StrokeCap.Round,
            )
        } else {
            val a by rememberInfiniteTransition(label = "live").animateFloat(
                0.3f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "dot",
            )
            Box(Modifier.size(9.dp).clip(CircleShape).background(Green.copy(alpha = a)))
        }
    }
}

@Composable
fun LivePopup(cfg: Config, item: LiveItem) {
    val ctx = LocalContext.current
    val name = remember(item.pkg) { AppInfo.load(ctx, item.pkg).second }
    val bar: (@Composable () -> Unit)? = if (item.progress >= 0) {
        {
                LinearProgressIndicator(
                    progress = { item.progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.15f),
                    drawStopIndicator = {},
                )
        }
    } else null
    CardPill(
        cfg,
        { AppIconCircle(item.icon, 40.dp) },
        item.title.ifBlank { name },
        item.text,
        bottom = bar,
    )
}

// ---------- letra ----------

@Composable
fun LyricsPill(cfg: Config, m: MediaInfo, line: String) {
    val h = cfg.height.dp
    Column(Modifier.width(cfg.expandedWidth.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.height(h).width((cfg.width + cfg.height * 2 + 24).dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Art(m.art, h - 10.dp, CircleShape)
            Bars(Modifier.padding(end = 6.dp))
        }
        AnimatedContent(
            targetState = line,
            transitionSpec = {
                (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(260))) togetherWith
                    (slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(160)))
            },
            label = "lyric",
        ) { text ->
            Text(
                text.ifBlank { "♪" },
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------- olhos animados ----------

@Composable
fun IdleEyes(widthDp: Int, heightDp: Int) {
    var blink by remember { mutableStateOf(false) }
    var lookX by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            Sys.screenOn.first { it }
            delay(Random.nextLong(2200, 5200))
            blink = true
            delay(130)
            blink = false
            if (Random.nextBoolean()) lookX = listOf(-1f, 0f, 1f).random()
        }
    }
    val sy by animateFloatAsState(if (blink) 0.1f else 1f, tween(90), label = "blink")
    val lx by animateFloatAsState(lookX, spring(stiffness = 120f), label = "look")
    val eyeH = (heightDp * 0.5f).dp
    val eyeW = (heightDp * 0.36f).dp
    Row(
        Modifier.width(widthDp.dp).height(heightDp.dp).padding(horizontal = (heightDp * 0.55f).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        repeat(2) {
            Box(
                Modifier.width(eyeW).height(eyeH).scale(1f, sy).clip(RoundedCornerShape(50)).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.offset(x = (eyeW.value * 0.18f * lx).dp)
                        .size(eyeW * 0.55f).clip(CircleShape).background(Color.Black)
                )
            }
        }
    }
}

// ---------- bolha da segunda atividade ----------

@Composable
fun BubbleContent(kind: String, media: MediaInfo?, live: LiveItem?, sizeDp: Int) {
    val inner = (sizeDp - 8).dp
    when (kind) {
        "CLOCK" -> {
            val tick = ticker(1000)
            val pomo = Clock.pomoPhase.value
            val color = when (pomo) {
                1 -> Tomato
                2 -> Green
                else -> if (Clock.timerActive()) Orange else MaterialTheme.colorScheme.primary
            }
            val frac = remember(tick) {
                if (Clock.timerActive()) {
                    val total = when (pomo) {
                        1 -> Clock.FOCUS_MS
                        2 -> Clock.BREAK_MS
                        else -> Clock.timerTotal.value
                    }.coerceAtLeast(1)
                    (Clock.timerRemaining().toFloat() / total).coerceIn(0f, 1f)
                } else 1f
            }
            CircularProgressIndicator(
                progress = { frac },
                modifier = Modifier.size(inner),
                color = color,
                strokeWidth = 3.dp,
                trackColor = color.copy(alpha = 0.2f),
                strokeCap = StrokeCap.Round,
            )
        }
        "MEDIA" -> Art(media?.art, inner, CircleShape)
        "LIVE" -> AppIconCircle(live?.icon, inner)
    }
}

// ---------- notas ----------

@Composable
fun NotesPage(svc: CapsuleHost, cfg: Config) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                .clickable { svc.openQuickNote() }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null)
            Spacer(Modifier.width(10.dp))
            Text("Nova nota", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        if (cfg.notes.isEmpty()) {
            EmptyText("Suas notas aparecem aqui. Toque numa nota para editar.")
        } else {
            Column(
                Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                cfg.notes.forEachIndexed { i, note ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { svc.openQuickNote(i, note) }
                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(note, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
                        IconButton({
                            ctx.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("nota", note))
                            Toast.makeText(ctx, "Nota copiada", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Filled.ContentCopy, "Copiar", Modifier.size(19.dp))
                        }
                        IconButton({ Prefs.update { it.copy(notes = it.notes.filterIndexed { j, _ -> j != i }) } }) {
                            Icon(Icons.Filled.Delete, "Apagar", Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

// ---------- calculadora ----------

@Composable
fun CalcPage() {
    var expr by remember { mutableStateOf("") }
    val result = remember(expr) { Calc.eval(expr) }
    val ops = setOf('+', '−', '×', '÷')
    fun press(k: String) {
        expr = when (k) {
            "C" -> ""
            "⌫" -> expr.dropLast(1)
            "=" -> result ?: expr
            "( )" -> {
                val open = expr.count { it == '(' } - expr.count { it == ')' }
                val last = expr.lastOrNull()
                if (open > 0 && last != null && (last.isDigit() || last == ')' || last == '%')) "$expr)" else "$expr("
            }
            else -> {
                val last = expr.lastOrNull()
                if (k.length == 1 && k[0] in ops && last != null && last in ops) expr.dropLast(1) + k else expr + k
            }
        }
    }
    val rows = listOf(
        listOf("C", "( )", "%", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "−"),
        listOf("1", "2", "3", "+"),
        listOf("0", ",", "⌫", "="),
    )
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text(
            expr.ifEmpty { "0" },
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (result != null && expr.any { it in ops || it == '%' }) "= $result" else " ",
            style = MaterialTheme.typography.bodyMedium,
            color = LocalContentColor.current.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(8.dp))
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    val isOp = k.length == 1 && (k[0] in ops || k == "%")
                    val isEq = k == "="
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
                            .background(
                                when {
                                    isEq -> MaterialTheme.colorScheme.primary
                                    isOp || k == "C" || k == "( )" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    else -> Color.White.copy(alpha = 0.08f)
                                }
                            )
                            .clickable { press(k) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            k,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isEq) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current,
                        )
                    }
                }
            }
        }
    }
}
