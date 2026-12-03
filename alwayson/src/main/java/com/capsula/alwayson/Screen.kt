package com.capsula.alwayson

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.key
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

private val NightRed = Color(0xFFE5393A)

/** Cores da tela: normais, ou tudo em vermelho escuro no modo noturno. */
private data class AodColors(val fg: Color, val soft: Color, val accent: Color, val charge: Color, val alarm: Color, val chip: Color)

@Composable
fun AlwaysOnScreen(manual: Boolean, onExit: (byUser: Boolean) -> Unit, onUnlock: () -> Unit, onBrighten: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val batt by DeviceState.battery.collectAsState()
    val media by MediaHub.info.collectAsState()
    val locked by DeviceState.locked.collectAsState()
    val nextAlarm by DeviceState.nextAlarm.collectAsState()
    val notifApps by Notifs.apps.collectAsState()
    val weather by Weather.now.collectAsState()
    // clima: atualiza ao abrir e a cada 30 min enquanto estiver aberto
    LaunchedEffect(cfg.weather, cfg.weatherCity) {
        while (cfg.weather) {
            Weather.refresh(ctx)
            delay(30 * 60_000L)
        }
    }

    // fecha sozinho ao tirar do carregador ou desbloquear
    var wasLocked by remember { mutableStateOf(locked) }
    var wasCharging by remember { mutableStateOf(batt.charging) }
    LaunchedEffect(batt.charging, locked) {
        if (wasCharging && !batt.charging && !manual) onExit(false)
        if (wasLocked && !locked) onExit(false)
        wasLocked = locked
        wasCharging = batt.charging
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000 - now % 1000 + 5)
        }
    }
    val hour = remember(now / 60_000) { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val night = cfg.nightRed && (hour >= 22 || hour < 6)

    val primary = MaterialTheme.colorScheme.primary
    // cores da capa calculadas uma vez por música (servem ao relógio e ao ambilight)
    val albumColors = remember(media?.art) { albumPalette(media?.art) }
    val albumMain = albumColors?.firstOrNull()
    val clockColor = resolveClockColor(cfg, primary, if (media != null) albumMain else null)
    val accent by animateColorAsState(if (night) NightRed else clockColor, tween(1500), label = "accent")
    val fg by animateColorAsState(if (night) NightRed else Color.White, tween(1500), label = "fg")
    val colors = AodColors(
        fg = fg,
        soft = fg.copy(alpha = 0.65f),
        accent = accent,
        charge = if (night) NightRed else Green,
        alarm = if (night) NightRed else Orange,
        chip = fg.copy(alpha = 0.10f),
    )

    // proteção contra marcas na tela: o conteúdo muda um pouco de lugar a cada minuto
    var shiftX by remember { mutableIntStateOf(0) }
    var shiftY by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            shiftX = Random.nextInt(-14, 15)
            shiftY = Random.nextInt(-14, 15)
        }
    }
    val ox by animateDpAsState(shiftX.dp, tween(2000), label = "ox")
    val oy by animateDpAsState(shiftY.dp, tween(2000), label = "oy")

    // um toque acende um pouco por alguns segundos
    var bright by remember { mutableStateOf(false) }
    LaunchedEffect(bright) {
        onBrighten(bright)
        if (bright) {
            delay(6000)
            bright = false
        }
    }
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(5000)
        hint = false
    }

    val br = Locale("pt", "BR")
    val date = remember(now / 3_600_000) {
        SimpleDateFormat("EEEE, d 'de' MMMM", br).format(Date(now)).replaceFirstChar { it.uppercase() }
    }
    val details = remember(now / 30_000) { Power.details(ctx) }
    val alarmText = if (cfg.showAlarm && nextAlarm > now && nextAlarm - now <= 24 * 3_600_000L) {
        SimpleDateFormat("HH:mm", br).format(Date(nextAlarm))
    } else null
    val m = media
    val showPlayer = m != null && cfg.media

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { bright = true },
                    onDoubleTap = { onExit(true) },
                )
            }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -120f) onUnlock() },
                ) { change, amount ->
                    change.consume()
                    total += amount
                }
            },
    ) {
        // fundo ambilight com as cores da capa (desligado no modo noturno)
        val ambientColors = albumColors
        if (cfg.ambient && !night && m != null && ambientColors != null) {
            AmbientBackground(ambientColors, m.playing, cfg.ambientPulse)
        }
        val pulseOn = cfg.ambient && cfg.ambientPulse && !night && m?.playing == true
        DisposableEffect(pulseOn) {
            if (pulseOn) AudioLevel.start(ctx) else AudioLevel.stop()
            onDispose { AudioLevel.stop() }
        }

        val landscape = maxWidth > maxHeight
        val maxW = maxWidth
        val maxH = maxHeight
        val density = LocalDensity.current
        // relógio ocupa boa parte da tela, ajustado ao tamanho dela e ao estilo
        val units = clockWidthUnits(cfg)
        val stacked = cfg.clockStyle == "STACKED"
        val clockSize: TextUnit = with(density) {
            val byWidth = (if (landscape) maxW * 0.55f else maxW * 0.84f) / (units * 0.6f)
            val byHeight = if (landscape) maxH * (if (stacked) 0.34f else 0.40f) else maxH * (if (stacked) 0.2f else 0.16f)
            minOf(byWidth, byHeight).toSp()
        }
        val analogSize = if (landscape) minOf(maxH * 0.62f, maxW * 0.42f) else minOf(maxW * 0.66f, maxH * 0.36f)

        val chips: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val battText = listOfNotNull(
                    if (batt.level >= 0) "${batt.level}%" else null,
                    details.second?.let { "cheio em ${fmtMinutes(it)}" },
                ).joinToString(" • ")
                if (battText.isNotEmpty()) InfoChip(Icons.Filled.Bolt, battText, colors.charge, colors)
                alarmText?.let { InfoChip(Icons.Filled.Alarm, it, colors.alarm, colors) }
            }
        }

        val clockBlock: @Composable (Alignment.Horizontal) -> Unit = { align ->
            Column(horizontalAlignment = align) {
                ClockView(cfg, now, colors.accent, clockSize, analogSize, align)
                Text(date, color = colors.soft, style = MaterialTheme.typography.titleLarge)
                val w = weather
                if (cfg.weather && w != null) {
                    val (wIcon, wLabel) = weatherLook(w.code, w.isDay)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(wIcon, null, Modifier.size(22.dp), tint = colors.soft)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${w.temp}° · $wLabel · ${w.max}°/${w.min}°",
                            color = colors.soft,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                chips()
                if (cfg.notifIcons && notifApps.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        notifApps.forEach { app ->
                            val img = remember(app.icon) { app.icon?.asImageBitmap() }
                            if (img != null) {
                                Image(
                                    img, null,
                                    Modifier.size(26.dp).clip(CircleShape),
                                    alpha = if (night) 0.6f else 0.9f,
                                    colorFilter = if (night) ColorFilter.tint(colors.fg) else null,
                                )
                            }
                        }
                    }
                }
            }
        }

        // páginas: relógio (sempre), fotos e calendário — deslize para o lado
        val pages = remember(cfg.pagePhotos, cfg.pageCalendar) {
            buildList {
                add("CLOCK")
                if (cfg.pagePhotos) add("PHOTOS")
                if (cfg.pageCalendar) add("CALENDAR")
            }
        }
        val pager = rememberPagerState { pages.size }
        val shortTime = remember(now / 60_000) { SimpleDateFormat("HH:mm", br).format(Date(now)) }
        HorizontalPager(pager, Modifier.fillMaxSize()) { i ->
            when (pages.getOrNull(i)) {
                "PHOTOS" -> Box(Modifier.fillMaxSize().offset(ox, oy)) {
                    PhotosPage(shortTime, date, night, colors.fg)
                }
                "CALENDAR" -> Box(Modifier.fillMaxSize().offset(ox, oy)) {
                    CalendarPage(now, landscape, colors.accent, colors.fg, colors.chip)
                }
                else -> {
                Box(Modifier.fillMaxSize().offset(ox, oy)) {
                    if (landscape) {
                        Row(
                            Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1.15f)) { clockBlock(Alignment.Start) }
                            Spacer(Modifier.width(28.dp))
                            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                if (showPlayer && m != null) PlayerCard(m, large = true, night, colors)
                                else BatteryWidget(batt.level, details.second, details.first, maxH * 0.62f, colors)
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 24.dp).padding(top = 72.dp, bottom = 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            clockBlock(Alignment.CenterHorizontally)
                            Spacer(Modifier.weight(1f))
                            if (showPlayer && m != null) PlayerCard(m, large = false, night, colors)
                            else BatteryWidget(batt.level, details.second, details.first, maxW * 0.55f, colors)
                            Spacer(Modifier.weight(0.4f))
                        }
                    }
                }
                }
            }
        }

        // pontinhos indicando a página (somem depois de alguns segundos)
        if (pages.size > 1) {
            var dots by remember { mutableStateOf(true) }
            LaunchedEffect(pager.currentPage) {
                dots = true
                delay(4000)
                dots = false
            }
            AnimatedVisibility(
                visible = dots,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 52.dp),
                enter = fadeIn(),
                exit = fadeOut(tween(800)),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(pages.size) { i ->
                        Box(
                            Modifier.size(if (i == pager.currentPage) 8.dp else 6.dp).clip(CircleShape)
                                .background(colors.fg.copy(alpha = if (i == pager.currentPage) 0.9f else 0.35f))
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = hint,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
            enter = fadeIn(),
            exit = fadeOut(tween(800)),
        ) {
            Text(
                "Deslize para cima para desbloquear • toque duas vezes para sair",
                color = colors.fg.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun InfoChip(icon: ImageVector, text: String, tint: Color, colors: AodColors) {
    Row(
        Modifier.clip(CircleShape).background(colors.chip).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = tint)
        Spacer(Modifier.width(6.dp))
        Text(text, color = colors.fg.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
    }
}

/** Anel grande de bateria (quando não há música tocando). */
@Composable
private fun BatteryWidget(level: Int, minutesLeft: Int?, watts: Float?, size: Dp, colors: AodColors) {
    val s = size.coerceIn(160.dp, 320.dp)
    Box(Modifier.size(s), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { if (level >= 0) level / 100f else 0f },
            modifier = Modifier.size(s),
            color = colors.charge,
            strokeWidth = 12.dp,
            trackColor = colors.charge.copy(alpha = 0.15f),
            strokeCap = StrokeCap.Round,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Bolt, null, Modifier.size(28.dp), tint = colors.charge)
            Text(
                if (level >= 0) "$level%" else "—",
                color = colors.fg,
                fontSize = (s.value * 0.2f).sp,
                fontWeight = FontWeight.Light,
            )
            minutesLeft?.let {
                Text("cheio em ${fmtMinutes(it)}", color = colors.soft, style = MaterialTheme.typography.bodyMedium)
            }
            watts?.let {
                Text("%.0f W".format(it), color = colors.soft, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Cartão do player com a capa desfocada no fundo. */
@Composable
private fun PlayerCard(m: MediaInfo, large: Boolean, night: Boolean, colors: AodColors) {
    val img = remember(m.art) { m.art?.asImageBitmap() }
    val artSize = if (large) 104.dp else 72.dp
    Box(
        Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.chip)
    ) {
        // fundo: capa desfocada (Android 12+), escurecida
        if (img != null && !night && Build.VERSION.SDK_INT >= 31) {
            Image(
                img, null,
                Modifier.matchParentSize().blur(48.dp),
                contentScale = ContentScale.Crop,
                alpha = 0.55f,
            )
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (img != null) {
                    Image(
                        img, null,
                        Modifier.size(artSize).clip(RoundedCornerShape(18.dp)),
                        contentScale = ContentScale.Crop,
                        alpha = if (night) 0.35f else 1f,
                    )
                } else {
                    Box(
                        Modifier.size(artSize).clip(RoundedCornerShape(18.dp)).background(colors.chip),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.MusicNote, null, tint = colors.fg) }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        m.title, color = colors.fg, fontWeight = FontWeight.SemiBold,
                        style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(m.artist, color = colors.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (m.duration > 0) {
                var pos by remember { mutableLongStateOf(MediaHub.position()) }
                LaunchedEffect(m) {
                    while (true) {
                        pos = MediaHub.position()
                        delay(1000)
                    }
                }
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { (pos.toFloat() / m.duration).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                    color = colors.accent,
                    trackColor = colors.fg.copy(alpha = 0.15f),
                    drawStopIndicator = {},
                )
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text(fmtTime(pos), color = colors.soft, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    Text(fmtTime(m.duration), color = colors.soft, style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ MediaHub.prev() }) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(34.dp), tint = colors.fg) }
                IconButton({ MediaHub.playPause() }, Modifier.size(68.dp)) {
                    Box(
                        Modifier.size(60.dp).clip(CircleShape).background(colors.fg.copy(alpha = if (night) 0.18f else 0.95f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause",
                            Modifier.size(36.dp),
                            tint = if (night) colors.fg else Color.Black,
                        )
                    }
                }
                IconButton({ MediaHub.next() }) { Icon(Icons.Filled.SkipNext, "Próxima", Modifier.size(34.dp), tint = colors.fg) }
            }
        }
    }
}

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
