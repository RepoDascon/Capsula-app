package com.capsula.app

import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Bolt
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
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private sealed interface CapEvent {
    data class Notif(val n: NotifEvent) : CapEvent
    data object Charging : CapEvent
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
    LaunchedEffect(chargeEvt) {
        if (chargeEvt == 0L || !cfg.showCharging || System.currentTimeMillis() - chargeEvt > 3000) return@LaunchedEffect
        event = CapEvent.Charging
        delay(3000)
        if (event == CapEvent.Charging) event = null
    }

    val scheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(ctx) else darkColorScheme()
    MaterialTheme(colorScheme = scheme) {
        val bg = when (cfg.bgStyle) {
            "YOU" -> scheme.primaryContainer
            "GRAY" -> Color(0xFF202124)
            else -> Color.Black
        }
        val fg = if (cfg.bgStyle == "YOU") scheme.onPrimaryContainer else Color.White

        val gestures = if (expanded) Modifier else Modifier.pointerInput(cfg, event) {
            detectTapGestures(
                onTap = {
                    val e = event
                    if (e is CapEvent.Notif) {
                        event = null
                        svc.openNotif(e.n)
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

        val e = event
        val m = media
        val round = expanded || e is CapEvent.Notif
        CompositionLocalProvider(LocalContentColor provides fg) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(if (round) 28.dp else (cfg.height / 2).dp))
                    .background(bg)
                    .then(gestures)
                    .animateContentSize(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
            ) {
                when {
                    expanded -> ExpandedPanel(svc, cfg, m)
                    e is CapEvent.Notif -> NotifPill(cfg, e.n)
                    e is CapEvent.Charging -> ChargePill(cfg)
                    m != null && m.playing && cfg.showMedia -> MediaPill(cfg, m)
                    else -> Spacer(Modifier.size(cfg.width.dp, cfg.height.dp))
                }
            }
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
    val t = rememberInfiniteTransition(label = "bars")
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(420, 300, 520, 360).forEach { d ->
            val f by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(d), RepeatMode.Reverse), label = "bar")
            Box(Modifier.width(3.dp).fillMaxHeight(f).clip(RoundedCornerShape(2.dp)).background(color))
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
                Icons.Filled.MusicNote to "Mídia",
                Icons.Filled.Tune to "Controles",
                Icons.Filled.Apps to "Atalhos",
                Icons.Filled.QrCode2 to "Códigos",
            )
            tabs.forEachIndexed { i, (icon, label) ->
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
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "page",
        ) { p ->
            when (p) {
                0 -> MediaPage(media)
                1 -> ControlsPage(svc)
                2 -> ShortcutsPage(svc, cfg)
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
