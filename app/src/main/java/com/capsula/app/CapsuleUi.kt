package com.capsula.app

import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.luminance

private sealed interface CapEvent {
    data class Notif(val n: NotifEvent) : CapEvent
    data object Charging : CapEvent
    data class Device(val e: BtEvent) : CapEvent
}

private val Green = Color(0xFF34C759)

@Composable
fun CapsuleRoot(svc: CapsuleService) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val media by MediaHub.info.collectAsState()
    val notif by Bus.notif.collectAsState()
    val chargeEvt by Bus.chargeEvent.collectAsState()
    val expanded by Bus.expanded.collectAsState()
    val haptic = LocalHapticFeedback.current
    var event by remember { mutableStateOf<CapEvent?>(null) }

    LaunchedEffect(notif) {
        val n = notif ?: return@LaunchedEffect
        if (!cfg.showNotifications || System.currentTimeMillis() - n.time > 3000) return@LaunchedEffect
        val e = CapEvent.Notif(n)
        event = e
        delay(cfg.popupSeconds * 1000L)
        if (event == e) event = null
    }
    val btEvt by BtHub.event.collectAsState()
    LaunchedEffect(btEvt) {
        val b = btEvt ?: return@LaunchedEffect
        if (!cfg.showDevices || System.currentTimeMillis() - b.time > 4000) return@LaunchedEffect
        val ev = CapEvent.Device(b)
        event = ev
        delay(cfg.popupSeconds * 1000L)
        if (event == ev) event = null
    }
    LaunchedEffect(chargeEvt) {
        if (chargeEvt == 0L || !cfg.showCharging || System.currentTimeMillis() - chargeEvt > 3000) return@LaunchedEffect
        event = CapEvent.Charging
        delay(3000)
        if (event == CapEvent.Charging) event = null
    }

    // Timer / cronômetro / alarme
    val timerEnd by Clock.timerEnd.collectAsState()
    val timerPaused by Clock.timerPaused.collectAsState()
    val swStart by Clock.swStart.collectAsState()
    val swAcc by Clock.swAcc.collectAsState()
    val ringing by Clock.ringing.collectAsState()
    val hidden by Bus.hidden.collectAsState()
    val clockOn = timerEnd > 0 || timerPaused > 0 || swStart > 0 || swAcc > 0
    LaunchedEffect(ringing) { if (ringing) Bus.expanded.value = false }

    // Guarda o último conteúdo para que ele continue visível enquanto some (fade-out).
    var lastNotif by remember { mutableStateOf<NotifEvent?>(null) }
    var lastMedia by remember { mutableStateOf<MediaInfo?>(null) }
    var lastDevice by remember { mutableStateOf<BtEvent?>(null) }
    var deviceH by remember { mutableIntStateOf(0) }
    var notifH by remember { mutableIntStateOf(0) }
    var panelH by remember { mutableIntStateOf(0) }
    var alarmH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    val e = event
    val m = media
    if (e is CapEvent.Notif) lastNotif = e.n
    if (m != null) lastMedia = m
    if (e is CapEvent.Device) lastDevice = e.e

    val kind = when {
        ringing -> Kind.ALARM
        expanded -> Kind.PANEL
        e is CapEvent.Notif -> Kind.NOTIF
        e is CapEvent.Charging -> Kind.CHARGE
        e is CapEvent.Device -> Kind.DEVICE
        clockOn -> Kind.CLOCK
        m != null && m.playing && cfg.showMedia -> Kind.MEDIA
        else -> Kind.IDLE
    }

    // Visualizador de áudio: só liga enquanto a cápsula de música está visível.
    val vizOn = kind == Kind.MEDIA && !hidden && cfg.realVisualizer
    DisposableEffect(vizOn) {
        if (vizOn) AudioViz.start(ctx) else AudioViz.stop()
        onDispose { AudioViz.stop() }
    }

    // Tamanho-alvo da cápsula em cada estado.
    val cw = cfg.width
    val ch = cfg.height
    val ew = cfg.expandedWidth
    val idleW = if (cfg.shape == "CIRCLE") ch else cw
    val targetW = when (kind) {
        Kind.IDLE -> idleW
        Kind.MEDIA -> cw + ch * 2 + 24
        Kind.CHARGE -> cw + ch * 2 + 40
        Kind.CLOCK -> cw + ch * 2 + 72
        Kind.NOTIF, Kind.PANEL, Kind.DEVICE, Kind.ALARM -> ew
    }.dp
    val targetH = when (kind) {
        Kind.NOTIF -> if (notifH > 0) notifH else ch + 72
        Kind.PANEL -> if (panelH > 0) panelH else 320
        Kind.DEVICE -> if (deviceH > 0) deviceH else ch + 72
        Kind.ALARM -> if (alarmH > 0) alarmH else ch + 72
        else -> ch
    }.dp
    val rounded = cfg.shape == "ROUNDED"
    val targetR = when (kind) {
        Kind.NOTIF, Kind.DEVICE, Kind.ALARM -> if (rounded) 18 else 28
        Kind.PANEL -> if (rounded) 20 else 32
        else -> if (rounded) minOf(ch / 2, 12) else ch / 2
    }.dp

    val w = remember { Animatable(targetW, Dp.VectorConverter) }
    val h = remember { Animatable(targetH, Dp.VectorConverter) }
    val r = remember { Animatable(targetR, Dp.VectorConverter) }

    LaunchedEffect(targetW, targetH, targetR) {
        // A janela cresce UMA vez antes da animação e encolhe UMA vez depois,
        // em vez de ser redimensionada a cada quadro.
        svc.resize(maxOf(w.value, targetW).value, maxOf(h.value, targetH).value)
        coroutineScope {
            launch { w.animateTo(targetW, SizeSpring) }
            launch { h.animateTo(targetH, SizeSpring) }
            launch { r.animateTo(targetR, SizeSpring) }
        }
        svc.resize(targetW.value, targetH.value)
    }

    val baseScheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(ctx) else darkColorScheme()
    // Cor de destaque: segue a capa do álbum quando há música.
    val art = lastMedia?.art
    val album = remember(art) { albumColor(art) }
    val accentTarget = if (cfg.albumColor && m != null && album != null) album else baseScheme.primary
    val accent by animateColorAsState(accentTarget, tween(700), label = "accent")
    val scheme = baseScheme.copy(
        primary = accent,
        onPrimary = if (accent.luminance() > 0.5f) Color.Black else Color.White,
    )
    val closeSource = remember { MutableInteractionSource() }
    val panelSource = remember { MutableInteractionSource() }

    // Borda arco-íris animada
    val rainbowShift by rememberInfiniteTransition(label = "rainbow").animateFloat(
        0f, 600f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "shift",
    )

    MaterialTheme(colorScheme = scheme) {
        val bg = when (cfg.bgStyle) {
            "YOU" -> baseScheme.primaryContainer
            "GRAY" -> Color(0xFF202124)
            "GLASS" -> Color(0xC7141414)
            else -> Color.Black
        }
        val fg = if (cfg.bgStyle == "YOU") baseScheme.onPrimaryContainer else Color.White
        val shape = RoundedCornerShape(r.value)
        val borderMod = when (cfg.border) {
            "YOU" -> Modifier.border(1.5.dp, baseScheme.primary, shape)
            "ALBUM" -> Modifier.border(1.5.dp, accent, shape)
            "RAINBOW" -> Modifier.border(
                2.dp,
                Brush.linearGradient(
                    Rainbow,
                    start = Offset(rainbowShift, 0f),
                    end = Offset(rainbowShift + 300f, 300f),
                    tileMode = TileMode.Mirror,
                ),
                shape,
            )
            else -> Modifier
        }

        val gestures = if (expanded) {
            // toques em áreas vazias do painel não fecham nem atravessam
            Modifier.clickable(panelSource, null) {}
        } else Modifier.pointerInput(cfg, event, ringing) {
            detectTapGestures(
                onTap = {
                    val ev = event
                    if (ringing) {
                        Clock.stopAlarm()
                    } else if (ev is CapEvent.Notif) {
                        event = null
                        svc.openNotif(ev.n)
                    } else if (ev is CapEvent.Device) {
                        event = null
                        Bus.page.value = 1
                        Bus.expanded.value = true
                    } else if (ev == null && clockOn && Action.of(cfg.tapAction) == Action.EXPAND) {
                        Bus.page.value = 4
                        Bus.expanded.value = true
                    } else {
                        svc.run(Action.of(cfg.tapAction), cfg.tapApp)
                    }
                },
                onDoubleTap = { svc.run(Action.of(cfg.doubleAction), cfg.doubleApp) },
                onLongPress = {
                    if (cfg.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    svc.run(Action.of(cfg.longAction), cfg.longApp)
                },
            )
        }

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (expanded) {
                Box(Modifier.fillMaxSize().clickable(closeSource, null) { Bus.expanded.value = false })
            }
            CompositionLocalProvider(LocalContentColor provides fg) {
                Box(
                    Modifier
                        .size(w.value, h.value)
                        .clip(shape)
                        .background(bg)
                        .then(borderMod)
                        .then(gestures)
                ) {
                    AnimatedContent(
                        targetState = kind,
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                        transitionSpec = {
                            (fadeIn(tween(220, delayMillis = 70)) togetherWith fadeOut(tween(90)))
                                .using(SizeTransform(clip = false) { _, _ -> snap() })
                        },
                        label = "capsule",
                    ) { k ->
                        // O conteúdo é medido no tamanho natural (sem ser espremido)
                        // e centralizado; a cápsula só o recorta enquanto cresce.
                        Box(
                            Modifier
                                .wrapContentSize(Alignment.TopCenter, unbounded = true)
                                .onSizeChanged {
                                    val dp = with(density) { it.height.toDp().value.roundToInt() }
                                    if (k == Kind.PANEL) panelH = dp
                                    if (k == Kind.NOTIF) notifH = dp
                                    if (k == Kind.DEVICE) deviceH = dp
                                    if (k == Kind.ALARM) alarmH = dp
                                }
                        ) {
                            when (k) {
                                Kind.PANEL -> ExpandedPanel(svc, cfg, media)
                                Kind.NOTIF -> lastNotif?.let { NotifPill(cfg, it) }
                                Kind.CHARGE -> ChargePill(cfg)
                                Kind.DEVICE -> lastDevice?.let { DevicePill(cfg, it) }
                                Kind.MEDIA -> lastMedia?.let { MediaPill(cfg, it) }
                                Kind.CLOCK -> ClockPill(cfg)
                                Kind.ALARM -> AlarmPill(cfg)
                                Kind.IDLE -> Spacer(Modifier.size(idleW.dp, ch.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class Kind { IDLE, MEDIA, CHARGE, NOTIF, PANEL, DEVICE, CLOCK, ALARM }

private val SizeSpring = spring<Dp>(dampingRatio = 0.8f, stiffness = 420f)

private val Orange = Color(0xFFFF9F0A)

private val Rainbow = listOf(
    Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFFFFD60A), Color(0xFF32D74B),
    Color(0xFF64D2FF), Color(0xFF0A84FF), Color(0xFFBF5AF2),
)

/** Recompõe a cada [ms] enquanto estiver na tela (para relógios ao vivo). */
@Composable
private fun ticker(ms: Long): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(ms)
            now = SystemClock.elapsedRealtime()
        }
    }
    return now
}

@Composable
private fun ClockPill(cfg: Config) {
    ticker(200)
    val timer = Clock.timerActive()
    val paused = timer && !Clock.timerRunning() || (!timer && !Clock.swRunning())
    val color = if (timer) Orange else MaterialTheme.colorScheme.primary
    Row(
        Modifier.height(cfg.height.dp).width((cfg.width + cfg.height * 2 + 72).dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(if (timer) Icons.Filled.HourglassBottom else Icons.Filled.Timer, null, tint = color)
        Text(
            if (timer) fmtClock(Clock.timerRemaining()) else fmtClock(Clock.swElapsed()),
            color = color.copy(alpha = if (paused) 0.6f else 1f),
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun AlarmPill(cfg: Config) {
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Orange),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.HourglassBottom, null, tint = Color.Black) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Timer", fontWeight = FontWeight.SemiBold)
                Text("Tempo esgotado!", style = MaterialTheme.typography.bodySmall, color = Orange)
            }
            FilledIconButton(
                { Clock.stopAlarm() },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Orange, contentColor = Color.Black),
            ) { Icon(Icons.Filled.Stop, "Parar") }
        }
    }
}

// ---------- estados compactos ----------

@Composable
private fun MediaPill(cfg: Config, m: MediaInfo) {
    val h = cfg.height.dp
    Row(
        Modifier.height(h).width((cfg.width + cfg.height * 2 + 24).dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Art(m.art, h - 10.dp, CircleShape)
        Bars(Modifier.padding(end = 6.dp))
    }
}

@Composable
private fun ChargePill(cfg: Config) {
    val b by Bus.battery.collectAsState()
    Row(
        Modifier.height(cfg.height.dp).width((cfg.width + cfg.height * 2 + 40).dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(Icons.Filled.Bolt, "Carregando", tint = Green)
        Text("${b.level}%", color = Green, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NotifPill(cfg: Config, n: NotifEvent) {
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = remember(n) { n.icon?.asImageBitmap() }
            if (icon != null) Image(icon, null, Modifier.size(40.dp).clip(CircleShape))
            else Icon(Icons.Filled.Notifications, null, Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.text.isNotBlank()) Text(
                    n.text,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
        }
    }
}

private fun levelColor(level: Int) = when {
    level <= 10 -> Color(0xFFFF453A)
    level <= 20 -> Color(0xFFFF9F0A)
    else -> Green
}

private fun deviceIcon(kind: String): ImageVector = when (kind) {
    "HEAD" -> Icons.Filled.Headphones
    "WATCH" -> Icons.Filled.Watch
    else -> Icons.Filled.Bluetooth
}

@Composable
private fun DevicePill(cfg: Config, ev: BtEvent) {
    val d = ev.device
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) { Icon(deviceIcon(d.kind), null) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (ev.low) "Bateria fraca" else "Conectado",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ev.low) levelColor(d.level) else LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
            BatteryRing(d.level, 44.dp)
        }
    }
}

@Composable
private fun BatteryRing(level: Int, size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (level < 0) {
            Icon(Icons.Filled.Bluetooth, null)
        } else {
            CircularProgressIndicator(
                progress = { level / 100f },
                modifier = Modifier.size(size),
                color = levelColor(level),
                strokeWidth = 4.dp,
                trackColor = Color.White.copy(alpha = 0.15f),
                strokeCap = StrokeCap.Round,
            )
            Text("$level", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DeviceRow(d: BtDevice) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(deviceIcon(d.kind), null, Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(d.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (d.level >= 0) {
            LinearProgressIndicator(
                progress = { d.level / 100f },
                modifier = Modifier.width(56.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = levelColor(d.level),
                trackColor = Color.White.copy(alpha = 0.15f),
                drawStopIndicator = {},
            )
            Spacer(Modifier.width(8.dp))
            Text("${d.level}%", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Art(bmp: Bitmap?, size: Dp, shape: Shape) {
    val img = remember(bmp) { bmp?.asImageBitmap() }
    if (img != null) {
        Image(img, null, Modifier.size(size).clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(
            Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.MusicNote, null, Modifier.size(size * 0.6f), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun Bars(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val alive by AudioViz.alive.collectAsState()
    val bands by AudioViz.bands.collectAsState()
    val t = rememberInfiniteTransition(label = "bars")
    Row(
        modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(420, 300, 520, 360).forEachIndexed { i, d ->
            val fake by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d), RepeatMode.Reverse), label = "bar")
            val real by animateFloatAsState(
                (0.18f + bands.getOrElse(i) { 0f } * 0.82f).coerceIn(0.18f, 1f),
                spring(dampingRatio = 0.6f, stiffness = 900f),
                label = "real",
            )
            Box(
                Modifier.width(3.5.dp).fillMaxHeight(if (alive) real else fake)
                    .clip(RoundedCornerShape(2.dp)).background(color)
            )
        }
    }
}

// ---------- painel expandido ----------

@Composable
private fun ExpandedPanel(svc: CapsuleService, cfg: Config, media: MediaInfo?) {
    val page by Bus.page.collectAsState()
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Spacer(Modifier.height(cfg.height.dp + 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val tabs = listOf(
                Triple(Icons.Filled.MusicNote, "Mídia", 0),
                Triple(Icons.Filled.Tune, "Controles", 1),
                Triple(Icons.Filled.Timer, "Timer", 4),
                Triple(Icons.Filled.Apps, "Atalhos", 2),
                Triple(Icons.Filled.QrCode2, "Códigos", 3),
            )
            tabs.forEach { (icon, label, i) ->
                val sel = page == i
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { Bus.page.value = i }
                        .padding(10.dp)
                ) {
                    Icon(icon, label, tint = if (sel) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                (fadeIn(tween(180, delayMillis = 60)) togetherWith fadeOut(tween(90)))
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            },
            contentAlignment = Alignment.TopCenter,
            label = "page",
        ) { p ->
            when (p) {
                0 -> MediaPage(media)
                1 -> ControlsPage(svc)
                2 -> ShortcutsPage(svc, cfg)
                4 -> TimerPage()
                else -> CodesPage(cfg)
            }
        }
    }
}

@Composable
private fun EmptyText(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        textAlign = TextAlign.Center,
        color = LocalContentColor.current.copy(alpha = 0.7f),
    )
}

private fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
private fun MediaPage(m: MediaInfo?) {
    val ctx = LocalContext.current
    if (m == null) {
        EmptyText("Nada tocando agora")
        return
    }
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { MediaHub.openApp(ctx) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(m.art, 64.dp, RoundedCornerShape(16.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    m.artist,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
        }
        val dur = m.duration
        if (dur > 0) {
            var pos by remember { mutableLongStateOf(MediaHub.position()) }
            var drag by remember { mutableStateOf<Float?>(null) }
            LaunchedEffect(m) {
                while (true) {
                    pos = MediaHub.position()
                    delay(500)
                }
            }
            Slider(
                value = drag ?: pos.coerceIn(0L, dur).toFloat(),
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { MediaHub.seekTo(it.toLong()) }
                    drag = null
                },
                valueRange = 0f..dur.toFloat(),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(fmt(drag?.toLong() ?: pos), style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.weight(1f))
                Text(fmt(dur), style = MaterialTheme.typography.labelSmall)
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ MediaHub.prev() }) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
            Spacer(Modifier.width(16.dp))
            FilledIconButton({ MediaHub.playPause() }, Modifier.size(56.dp)) {
                Icon(if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", Modifier.size(32.dp))
            }
            Spacer(Modifier.width(16.dp))
            IconButton({ MediaHub.next() }) { Icon(Icons.Filled.SkipNext, "Próxima", Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun ControlsPage(svc: CapsuleService) {
    val ctx = LocalContext.current
    val torch by Torch.on.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            QuickTile(if (torch) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff, "Lanterna", torch) {
                svc.run(Action.FLASHLIGHT, "")
            }
            QuickTile(Icons.Filled.Screenshot, "Captura", false) { svc.run(Action.SCREENSHOT, "") }
            QuickTile(Icons.Filled.Notifications, "Avisos", false) { svc.run(Action.NOTIFICATIONS, "") }
            QuickTile(Icons.Filled.Lock, "Bloquear", false) { svc.run(Action.LOCK, "") }
        }

        if (Settings.System.canWrite(ctx)) {
            val cr = ctx.contentResolver
            var br by remember {
                mutableFloatStateOf(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128).toFloat())
            }
            SliderRow(Icons.Filled.BrightnessMedium, br, 1f..255f) {
                br = it
                try {
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, it.roundToInt())
                } catch (_: Exception) {
                }
            }
        } else {
            TextButton({
                Bus.expanded.value = false
                try {
                    ctx.startActivity(
                        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            }) {
                Icon(Icons.Filled.BrightnessMedium, null)
                Spacer(Modifier.width(8.dp))
                Text("Permitir controle de brilho")
            }
        }

        val am = remember { ctx.getSystemService(AudioManager::class.java) }
        val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat().coerceAtLeast(1f) }
        var vol by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
        SliderRow(Icons.AutoMirrored.Filled.VolumeUp, vol, 0f..max) {
            vol = it
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, it.roundToInt(), 0)
            } catch (_: Exception) {
            }
        }

        val devices by BtHub.devices.collectAsState()
        if (Prefs.config.value.showDevices && devices.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            devices.forEach { DeviceRow(it) }
        }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = if (active) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun SliderRow(icon: ImageVector, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Slider(value = value, onValueChange = onChange, modifier = Modifier.weight(1f), valueRange = range)
    }
}

@Composable
private fun TimerPage() {
    ticker(50)
    val timerEnd by Clock.timerEnd.collectAsState()
    val timerPaused by Clock.timerPaused.collectAsState()
    val total by Clock.timerTotal.collectAsState()
    val swStart by Clock.swStart.collectAsState()
    val swAcc by Clock.swAcc.collectAsState()
    var mode by remember { mutableIntStateOf(if (Clock.swActive() && !Clock.timerActive()) 1 else 0) }
    val chipBg = Color.White.copy(alpha = 0.10f)

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.clip(CircleShape).background(chipBg).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf("Timer", "Cronômetro").forEachIndexed { i, label ->
                val sel = mode == i
                Text(
                    label,
                    Modifier
                        .clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { mode = i }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val big = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

        if (mode == 0) {
            val active = timerEnd > 0 || timerPaused > 0
            val running = timerEnd > 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ Clock.addTime(-60_000) }, enabled = active || total > 60_000) { Icon(Icons.Filled.Remove, "−1 min") }
                Text(fmtClock(Clock.timerRemaining()), style = big, color = if (active) Orange else LocalContentColor.current)
                IconButton({ Clock.addTime(60_000) }) { Icon(Icons.Filled.Add, "+1 min") }
            }
            if (!active) {
                Spacer(Modifier.height(6.dp))
                listOf(1, 3, 5, 10, 15, 30).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                        row.forEach { min ->
                            val sel = total == min * 60_000L
                            Text(
                                "$min min",
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f) else chipBg)
                                    .clickable { Clock.setTotal(min * 60_000L) }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    IconButton({ Clock.resetTimer() }) { Icon(Icons.Filled.Refresh, "Zerar") }
                }
                FilledIconButton(
                    { if (running) Clock.pauseTimer() else Clock.startTimer() },
                    Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Orange, contentColor = Color.Black),
                ) {
                    Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(30.dp))
                }
            }
        } else {
            val running = swStart > 0
            Text(fmtStopwatch(Clock.swElapsed()), style = big)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (running || swAcc > 0) {
                    IconButton({ Clock.swReset() }) { Icon(Icons.Filled.Refresh, "Zerar") }
                }
                FilledIconButton({ Clock.swToggle() }, Modifier.size(56.dp)) {
                    Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(30.dp))
                }
            }
        }
    }
}

@Composable
private fun ShortcutsPage(svc: CapsuleService, cfg: Config) {
    if (cfg.shortcuts.isEmpty()) {
        EmptyText("Adicione atalhos no app Cápsula")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cfg.shortcuts.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { pkg -> AppTile(pkg) { svc.launchApp(pkg) } }
                repeat(4 - row.size) { Spacer(Modifier.width(64.dp)) }
            }
        }
    }
}

@Composable
fun AppTile(pkg: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val info = remember(pkg) { AppInfo.load(ctx, pkg) }
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val icon = info.first
        if (icon != null) Image(icon, info.second, Modifier.size(44.dp)) else Spacer(Modifier.size(44.dp))
        Spacer(Modifier.height(4.dp))
        Text(info.second, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CodesPage(cfg: Config) {
    if (cfg.codes.isEmpty()) {
        EmptyText("Adicione códigos no app Cápsula")
        return
    }
    var sel by remember { mutableStateOf<Code?>(null) }
    val s = sel
    if (s == null) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cfg.codes.forEach { c ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { sel = c }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (c.format == "BAR") Icons.Filled.ViewWeek else Icons.Filled.QrCode2, null)
                    Spacer(Modifier.width(12.dp))
                    Text(c.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    } else {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val bmp = remember(s) { Codes.render(s.content, s.format, 720)?.asImageBitmap() }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
                if (bmp != null) {
                    Image(
                        bmp, s.name,
                        Modifier.fillMaxWidth().aspectRatio(if (s.format == "BAR") 3f else 1f),
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None,
                    )
                } else {
                    Text("Conteúdo inválido para este formato", color = Color.Black)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(s.name, fontWeight = FontWeight.SemiBold)
            TextButton({ sel = null }) { Text("Voltar") }
        }
    }
}
