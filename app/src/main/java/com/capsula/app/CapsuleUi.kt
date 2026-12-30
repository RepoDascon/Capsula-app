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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.graphics.ColorFilter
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
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.runtime.mutableStateMapOf
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Alarm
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
    data class Info(val e: InfoEvent) : CapEvent
    data class LivePop(val item: LiveItem) : CapEvent
    data object Unlock : CapEvent
}

internal val Green = Color(0xFF34C759)

@Composable
fun CapsuleRoot(svc: CapsuleHost) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val media by MediaHub.info.collectAsState()
    val notif by Bus.notif.collectAsState()
    val chargeEvt by Bus.chargeEvent.collectAsState()
    val expanded by Bus.expanded.collectAsState()
    val btEvt by BtHub.event.collectAsState()
    val infoEvt by Sys.info.collectAsState()
    val volEvt by Sys.volume.collectAsState()
    val unlockEvt by Sys.unlockEvent.collectAsState()
    val locked by Sys.locked.collectAsState()
    val nextAlarm by Sys.nextAlarm.collectAsState()
    val speed by Sys.speed.collectAsState()
    val liveItems by Live.items.collectAsState()
    val liveUpd by Live.update.collectAsState()
    val lyrics by Lyrics.lines.collectAsState()
    val screenOn by Sys.screenOn.collectAsState()
    val haptic = LocalHapticFeedback.current
    var event by remember { mutableStateOf<CapEvent?>(null) }

    /** Mostra um evento por alguns segundos, se ainda for recente. */
    suspend fun show(ev: CapEvent, time: Long, ms: Long, maxAge: Long = 3000) {
        if (System.currentTimeMillis() - time > maxAge) return
        event = ev
        delay(ms)
        if (event == ev) event = null
    }

    val popupMs = cfg.popupSeconds * 1000L
    // Fila de notificações: aparecem uma de cada vez, sem que uma apague a outra.
    val queue = remember { mutableStateListOf<NotifEvent>() }
    LaunchedEffect(notif) {
        val n = notif ?: return@LaunchedEffect
        if (!cfg.showNotifications || System.currentTimeMillis() - n.time > 3000) return@LaunchedEffect
        // mensagem nova da mesma conversa substitui a que ainda está esperando
        val i = queue.indexOfFirst { it.pkg == n.pkg && it.title == n.title }
        if (i > 0) queue[i] = n else queue.add(n)
        while (queue.size > 12) queue.removeAt(1)
    }
    LaunchedEffect(Unit) {
        while (true) {
            snapshotFlow { queue.firstOrNull() }.first { it != null }
            val n = queue.first()
            val ev = CapEvent.Notif(n)
            event = ev
            val base = Prefs.config.value.popupSeconds * 1000L
            // com mais avisos esperando, cada um fica um pouco menos
            val ms = if (queue.size > 1) maxOf(2500L, base * 2 / 3) else base
            withTimeoutOrNull(ms) { snapshotFlow { event }.first { it != ev } }
            val cur = event
            if (cur != null && cur != ev && cur !is CapEvent.Notif) {
                // outro aviso (bateria, fone…) passou na frente: mostra esta depois
                snapshotFlow { event }.first { it == null }
                continue
            }
            if (queue.firstOrNull() === n) queue.removeAt(0)
            if (event == ev) event = null
            delay(160)
        }
    }
    LaunchedEffect(btEvt) { btEvt?.let { if (cfg.showDevices) show(CapEvent.Device(it), it.time, popupMs, 4000) } }
    LaunchedEffect(chargeEvt) { if (chargeEvt != 0L && cfg.showCharging) show(CapEvent.Charging, chargeEvt, 4000) }
    LaunchedEffect(infoEvt) { infoEvt?.let { show(CapEvent.Info(it), it.time, 2500) } }
    LaunchedEffect(liveUpd) { liveUpd?.let { if (cfg.liveEnabled) show(CapEvent.LivePop(it), it.time, popupMs) } }
    LaunchedEffect(unlockEvt) { if (unlockEvt != 0L && cfg.showLock) show(CapEvent.Unlock, unlockEvt, 1300) }

    // Barra de volume: some 1,5 s depois do último toque
    var volOn by remember { mutableStateOf(false) }
    LaunchedEffect(volEvt) {
        val v = volEvt ?: return@LaunchedEffect
        if (System.currentTimeMillis() - v.time > 1500) return@LaunchedEffect
        volOn = true
        delay(1500)
        volOn = false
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
    var lastInfo by remember { mutableStateOf<InfoEvent?>(null) }
    var lastLivePop by remember { mutableStateOf<LiveItem?>(null) }
    var lastVol by remember { mutableStateOf<VolumeEvent?>(null) }
    val heights = remember { mutableStateMapOf<Kind, Int>() }
    val density = LocalDensity.current

    val e = event
    val m = media
    if (e is CapEvent.Notif) lastNotif = e.n
    if (m != null) lastMedia = m
    if (e is CapEvent.Device) lastDevice = e.e
    if (e is CapEvent.Info) lastInfo = e.e
    if (e is CapEvent.LivePop) lastLivePop = e.item
    volEvt?.let { lastVol = it }

    // Linha atual da letra (só muda o estado quando a linha troca)
    var lyricLine by remember { mutableStateOf<String?>(null) }
    val playing = m != null && m.playing
    LaunchedEffect(lyrics, playing, cfg.showLyrics, screenOn) {
        val l = lyrics
        if (l == null || !playing || !cfg.showLyrics || !screenOn) {
            lyricLine = null
            return@LaunchedEffect
        }
        while (true) {
            val line = Lyrics.lineAt(l, MediaHub.position())?.text
            if (line != lyricLine) lyricLine = line
            delay(250)
        }
    }

    // Próximo alarme: só à noite (21h–6h) e se for nas próximas 12 h
    var showAlarm by remember { mutableStateOf(false) }
    LaunchedEffect(nextAlarm, cfg.showNextAlarm, screenOn) {
        while (screenOn) {
            val now = System.currentTimeMillis()
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            showAlarm = cfg.showNextAlarm && nextAlarm > now && nextAlarm - now <= 12 * 3_600_000L &&
                (hour >= 21 || hour < 6)
            delay(30_000)
        }
    }

    // Informação fixa nos lados da câmera (cápsula parada)
    val sideL = sideContent(cfg.sideLeft)
    val sideR = sideContent(cfg.sideRight)
    val sideW = maxOf(sideWidthDp(sideL), sideWidthDp(sideR))

    // Atividades contínuas (podem aparecer duas ao mesmo tempo)
    val live = liveItems.lastOrNull()
    val actives = buildList {
        if (clockOn) add("CLOCK")
        if (cfg.liveEnabled && live != null) add("LIVE")
        if (playing && cfg.showMedia) add("MEDIA")
    }

    val kind = when {
        ringing -> Kind.ALARM
        expanded -> Kind.PANEL
        volOn -> Kind.VOLUME
        e is CapEvent.Notif -> Kind.NOTIF
        e is CapEvent.Charging -> Kind.CHARGE
        e is CapEvent.Device -> Kind.DEVICE
        e is CapEvent.Info -> Kind.INFO
        e is CapEvent.LivePop -> Kind.LIVE_POP
        e is CapEvent.Unlock -> Kind.UNLOCK
        actives.isNotEmpty() -> when (actives.first()) {
            "CLOCK" -> Kind.CLOCK
            "LIVE" -> Kind.LIVE
            else -> if (lyricLine != null) Kind.LYRICS else Kind.MEDIA
        }
        cfg.showSpeed && (speed.first > 50_000 || speed.second > 50_000) -> Kind.SPEED
        showAlarm -> Kind.NEXT_ALARM
        sideL != null || sideR != null -> Kind.SIDES
        locked && cfg.showLock -> Kind.LOCKED
        else -> Kind.IDLE
    }
    val persistent = kind == Kind.CLOCK || kind == Kind.LIVE || kind == Kind.MEDIA || kind == Kind.LYRICS
    val second = if (cfg.split && persistent) actives.getOrNull(1) else null

    // Visualizador de áudio: só liga enquanto a cápsula de música está visível.
    val vizOn = (kind == Kind.MEDIA || kind == Kind.LYRICS) && !hidden && cfg.realVisualizer && screenOn
    DisposableEffect(vizOn) {
        if (vizOn) AudioViz.start(ctx) else AudioViz.stop()
        onDispose { AudioViz.stop() }
    }

    // Tamanho-alvo da cápsula em cada estado.
    val cw = cfg.width
    val ch = cfg.height
    val ew = cfg.expandedWidth
    val idleW = if (cfg.shape == "CIRCLE") ch else cw
    val card = kind in CardKinds
    val targetW = when (kind) {
        Kind.IDLE -> idleW
        Kind.MEDIA -> cw + ch * 2 + 24
        Kind.CLOCK -> cw + ch * 2 + 72
        Kind.VOLUME -> cw + ch * 2 + 100
        Kind.UNLOCK, Kind.LOCKED -> cw + ch * 2 + 8
        Kind.LIVE -> cw + ch * 2 + 40
        Kind.SPEED -> cw + ch * 2 + 90
        Kind.NEXT_ALARM -> cw + ch * 2 + 72
        Kind.SIDES -> idleW + sideW * 2
        else -> ew
    }.dp
    val targetH = when {
        kind == Kind.PANEL -> heights[kind] ?: 320
        card -> heights[kind] ?: (ch + 64)
        else -> ch
    }.dp
    val rounded = cfg.shape == "ROUNDED"
    val targetR = when {
        kind == Kind.PANEL -> if (rounded) 20 else 32
        card -> if (rounded) 18 else 28
        else -> if (rounded) minOf(ch / 2, 12) else ch / 2
    }.dp
    val bubble = ch
    val extraW = if (second != null) (bubble + 8) * 2 else 0

    val w = remember { Animatable(targetW, Dp.VectorConverter) }
    val h = remember { Animatable(targetH, Dp.VectorConverter) }
    val r = remember { Animatable(targetR, Dp.VectorConverter) }

    LaunchedEffect(targetW, targetH, targetR, extraW) {
        // A janela cresce UMA vez antes da animação e encolhe UMA vez depois,
        // em vez de ser redimensionada a cada quadro.
        svc.resize(maxOf(w.value, targetW).value + extraW, maxOf(h.value, targetH).value)
        Bus.mainWidth.value = maxOf(w.value, targetW).value + extraW
        coroutineScope {
            launch { w.animateTo(targetW, SizeSpring) }
            launch { h.animateTo(targetH, SizeSpring) }
            launch { r.animateTo(targetR, SizeSpring) }
        }
        svc.resize(targetW.value + extraW, targetH.value)
        Bus.mainWidth.value = targetW.value + extraW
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

    // Borda arco-íris animada (a animação só existe com essa borda escolhida: animação
    // infinita parada no fundo continuaria acordando a tela a cada quadro)
    val rainbowShift = if (cfg.border == "RAINBOW" && screenOn) {
        rememberInfiniteTransition(label = "rainbow").animateFloat(
            0f, 600f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "shift",
        ).value
    } else 0f

    // Arrasto: a cápsula acompanha um pouco o dedo e volta com mola
    var drag by remember { mutableStateOf(Offset.Zero) }
    val maxPull = with(density) { 10.dp.toPx() }
    val pullX by animateFloatAsState((drag.x * 0.25f).coerceIn(-maxPull, maxPull), spring(dampingRatio = 0.5f, stiffness = 600f), label = "pullX")
    val pullY by animateFloatAsState((drag.y * 0.25f).coerceIn(-maxPull, maxPull), spring(dampingRatio = 0.5f, stiffness = 600f), label = "pullY")

    fun openLive(item: LiveItem?) {
        val it = item ?: return
        svc.openIntent(it.intent, it.pkg)
    }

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

        fun act(name: String, app: String) {
            val a = Action.of(name)
            if (a == Action.DISMISS) event = null else svc.run(a, app)
        }
        val swipe = if (expanded) Modifier else Modifier.pointerInput(cfg) {
            val threshold = 36.dp.toPx()
            detectDragGestures(
                onDragStart = { drag = Offset.Zero },
                onDragCancel = { drag = Offset.Zero },
                onDragEnd = {
                    val d = drag
                    drag = Offset.Zero
                    val ev = event
                    val horizontal = abs(d.x) > abs(d.y)
                    val done = when {
                        horizontal && abs(d.x) > threshold -> {
                            if (ev is CapEvent.Notif) {
                                // deslizar para o lado num aviso limpa a fila inteira
                                queue.clear()
                                event = null
                            } else if (d.x < 0) act(cfg.swipeLeft, cfg.swipeLeftApp)
                            else act(cfg.swipeRight, cfg.swipeRightApp)
                            true
                        }
                        !horizontal && d.y < -threshold -> {
                            if (ev != null) event = null else act(cfg.swipeUp, cfg.swipeUpApp)
                            true
                        }
                        !horizontal && d.y > threshold -> {
                            act(cfg.swipeDown, cfg.swipeDownApp)
                            true
                        }
                        else -> false
                    }
                    if (done && cfg.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
            ) { change, amount ->
                change.consume()
                drag += amount
            }
        }

        val gestures = if (expanded) {
            // toques em áreas vazias do painel não fecham nem atravessam
            Modifier.clickable(panelSource, null) {}
        } else Modifier.pointerInput(cfg, ringing, kind, live) {
            detectTapGestures(
                onTap = {
                    val ev = event
                    val expandAction = Action.of(cfg.tapAction) == Action.EXPAND
                    when {
                        ringing -> Clock.stopAlarm()
                        ev is CapEvent.Notif -> { event = null; svc.openNotif(ev.n) }
                        ev is CapEvent.Device -> { event = null; Bus.page.value = 1; Bus.expanded.value = true }
                        ev is CapEvent.LivePop -> { event = null; openLive(ev.item) }
                        ev is CapEvent.Info -> event = null
                        kind == Kind.CLOCK && expandAction -> { Bus.page.value = 4; Bus.expanded.value = true }
                        kind == Kind.LIVE && expandAction -> openLive(live)
                        else -> svc.run(Action.of(cfg.tapAction), cfg.tapApp)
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
                        .graphicsLayer {
                            translationX = pullX
                            translationY = pullY
                        }
                        .size(w.value, h.value)
                        .clip(shape)
                        .background(bg)
                        .then(borderMod)
                        .then(swipe)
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
                                    if (k == Kind.PANEL || k in CardKinds) {
                                        heights[k] = with(density) { it.height.toDp().value.roundToInt() }
                                    }
                                }
                        ) {
                            when (k) {
                                Kind.PANEL -> ExpandedPanel(svc, cfg, media)
                                Kind.NOTIF -> lastNotif?.let { NotifPill(cfg, it, cfg.privacyLock && locked, queue.size - 1) }
                                Kind.CHARGE -> ChargeCard(cfg)
                                Kind.DEVICE -> lastDevice?.let { DevicePill(cfg, it) }
                                Kind.INFO -> lastInfo?.let { InfoPill(cfg, it) }
                                Kind.LIVE_POP -> lastLivePop?.let { LivePopup(cfg, it) }
                                Kind.MEDIA -> lastMedia?.let { MediaPill(cfg, it) }
                                Kind.LYRICS -> lastMedia?.let { LyricsPill(cfg, it, lyricLine.orEmpty()) }
                                Kind.CLOCK -> ClockPill(cfg)
                                Kind.ALARM -> AlarmPill(cfg)
                                Kind.VOLUME -> lastVol?.let { VolumePill(cfg, it) }
                                Kind.UNLOCK -> UnlockPill(cfg)
                                Kind.LOCKED -> LockedPill(cfg)
                                Kind.LIVE -> live?.let { LivePill(cfg, it) }
                                Kind.SPEED -> SpeedPill(cfg)
                                Kind.NEXT_ALARM -> NextAlarmPill(cfg, nextAlarm)
                                Kind.SIDES -> SidesPill(cfg, idleW, sideW, sideL, sideR)
                                Kind.IDLE -> if (cfg.idleDecor == "EYES" && cfg.shape != "CIRCLE") {
                                    IdleEyes(idleW, ch)
                                } else {
                                    Spacer(Modifier.size(idleW.dp, ch.dp))
                                }
                            }
                        }
                    }
                }
                // Bolha da segunda atividade, à direita da cápsula
                AnimatedVisibility(
                    visible = second != null,
                    modifier = Modifier.offset(x = w.value / 2 + 8.dp + bubble.dp / 2),
                    enter = scaleIn(spring(dampingRatio = 0.6f)) + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                ) {
                    var lastSecond by remember { mutableStateOf("MEDIA") }
                    second?.let { lastSecond = it }
                    Box(
                        Modifier
                            .size(bubble.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .then(borderMod)
                            .clickable {
                                when (lastSecond) {
                                    "CLOCK" -> { Bus.page.value = 4; Bus.expanded.value = true }
                                    "MEDIA" -> { Bus.page.value = 0; Bus.expanded.value = true }
                                    "LIVE" -> openLive(live)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        BubbleContent(lastSecond, lastMedia, live, bubble)
                    }
                }
            }
        }
    }
}

private enum class Kind {
    IDLE, MEDIA, LYRICS, CHARGE, NOTIF, PANEL, DEVICE, CLOCK, ALARM,
    VOLUME, INFO, LIVE, LIVE_POP, UNLOCK, LOCKED, SPEED, NEXT_ALARM, SIDES,
}

/** Estados que aparecem como card abaixo da câmera (altura medida pelo conteúdo). */
private val CardKinds = setOf(Kind.NOTIF, Kind.DEVICE, Kind.ALARM, Kind.CHARGE, Kind.INFO, Kind.LIVE_POP, Kind.LYRICS)

private val SizeSpring = spring<Dp>(dampingRatio = 0.8f, stiffness = 420f)

internal val Orange = Color(0xFFFF9F0A)
internal val Tomato = Color(0xFFFF6347)

internal val Rainbow = listOf(
    Color(0xFFFF453A), Color(0xFFFF9F0A), Color(0xFFFFD60A), Color(0xFF32D74B),
    Color(0xFF64D2FF), Color(0xFF0A84FF), Color(0xFFBF5AF2),
)

/**
 * Recompõe a cada [ms] enquanto estiver na tela (para relógios ao vivo).
 * Com a tela apagada fica parado (não acorda o processador à toa).
 */
@Composable
internal fun ticker(ms: Long): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            Sys.screenOn.first { it }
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
    val pomo = Clock.pomoPhase.collectAsState().value
    val paused = timer && !Clock.timerRunning() || (!timer && !Clock.swRunning())
    val color = when {
        pomo == 1 -> Tomato
        pomo == 2 -> Green
        timer -> Orange
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        Modifier.height(cfg.height.dp).width((cfg.width + cfg.height * 2 + 72).dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(
            when {
                pomo == 1 -> Icons.Filled.CenterFocusStrong
                pomo == 2 -> Icons.Filled.Coffee
                timer -> Icons.Filled.HourglassBottom
                else -> Icons.Filled.Timer
            },
            null, tint = color,
        )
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
    val label by Clock.ringLabel.collectAsState()
    val isAlarm = Clock.ringAlarmId.collectAsState().value >= 0
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Orange),
                contentAlignment = Alignment.Center,
            ) { Icon(if (isAlarm) Icons.Filled.Alarm else Icons.Filled.HourglassBottom, null, tint = Color.Black) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (isAlarm) label.substringBefore(" · ") else "Timer", fontWeight = FontWeight.SemiBold)
                Text(if (isAlarm) label.substringAfter(" · ", "") else "Tempo esgotado!", style = MaterialTheme.typography.bodySmall, color = Orange)
            }
            if (isAlarm) {
                TextButton({ Alarms.snooze(10) }) { Text("Soneca", color = Orange) }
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
private fun NotifPill(cfg: Config, n: NotifEvent, private: Boolean = false, more: Int = 0) {
    val ctx = LocalContext.current
    val appName = remember(n.pkg) { AppInfo.load(ctx, n.pkg).second }
    val title = if (private) appName else n.title
    val body = if (private) "Nova notificação" else n.text
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
        Spacer(Modifier.height(cfg.height.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = remember(n) { n.icon?.asImageBitmap() }
            if (icon != null) Image(icon, null, Modifier.size(40.dp).clip(CircleShape))
            else Icon(Icons.Filled.Notifications, null, Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title, Modifier.weight(1f, fill = false),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (more > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "+$more",
                            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (body.isNotBlank()) Text(
                    body,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = LocalContentColor.current.copy(alpha = 0.75f),
                )
            }
        }
    }
}

internal fun levelColor(level: Int) = when {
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
    val all by BudsBattery.levels.collectAsState()
    val buds = all[d.address]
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
            if (buds == null) BatteryRing(d.level, 44.dp)
        }
        // Galaxy Buds: esquerdo, direito e estojo separados
        AnimatedVisibility(visible = buds != null) {
            val b = buds ?: return@AnimatedVisibility
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                BudItem("Esquerdo", b.left, b.placeLeft)
                BudItem("Direito", b.right, b.placeRight)
                if (b.case >= 0) BudItem("Estojo", b.case, -1)
            }
        }
    }
}

@Composable
private fun BudItem(label: String, level: Int, place: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (level >= 0) BatteryRing(level, 40.dp)
        else Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Text("—") }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
        val where = when (place) {
            1 -> "no ouvido"
            2 -> "fora"
            3 -> "no estojo"
            else -> null
        }
        if (where != null) Text(
            where,
            style = MaterialTheme.typography.labelSmall,
            color = LocalContentColor.current.copy(alpha = 0.6f),
        )
    }
}

@Composable
internal fun BatteryRing(level: Int, size: Dp) {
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
    val all by BudsBattery.levels.collectAsState()
    val buds = all[d.address]
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(deviceIcon(d.kind), null, Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(d.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (buds != null) {
            val parts = listOfNotNull(
                if (buds.left >= 0) "E ${buds.left}%" else null,
                if (buds.right >= 0) "D ${buds.right}%" else null,
                if (buds.case >= 0) "Estojo ${buds.case}%" else null,
            )
            Text(parts.joinToString("  "), style = MaterialTheme.typography.labelMedium)
        } else if (d.level >= 0) {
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
internal fun Art(bmp: Bitmap?, size: Dp, shape: Shape) {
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
internal fun Bars(modifier: Modifier = Modifier) {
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
private fun ExpandedPanel(svc: CapsuleHost, cfg: Config, media: MediaInfo?) {
    val page by Bus.page.collectAsState()
    Column(Modifier.width(cfg.expandedWidth.dp).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Spacer(Modifier.height(cfg.height.dp + 4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            val tabs = listOf(
                Triple(Icons.Filled.MusicNote, "Mídia", 0),
                Triple(Icons.Filled.Tune, "Controles", 1),
                Triple(Icons.Filled.Timer, "Timer", 4),
                Triple(Icons.Filled.Alarm, "Alarmes", 7),
                Triple(Icons.Filled.Apps, "Atalhos", 2),
                Triple(Icons.Filled.QrCode2, "Códigos", 3),
                Triple(Icons.Filled.EditNote, "Notas", 5),
                Triple(Icons.Filled.Calculate, "Calculadora", 6),
            )
            tabs.forEach { (icon, label, i) ->
                val sel = page == i
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { Bus.page.value = i }
                        .padding(7.dp)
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
                5 -> NotesPage(svc, cfg)
                6 -> CalcPage()
                7 -> AlarmsPage(svc)
                else -> CodesPage(cfg)
            }
        }
    }
}

@Composable
internal fun EmptyText(text: String) {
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
                    Sys.screenOn.first { it }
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
        if (m.buttons.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                m.buttons.forEach { btn ->
                    IconButton({ MediaHub.custom(btn.action) }) {
                        val img = remember(btn.icon) { btn.icon?.asImageBitmap() }
                        if (img != null) {
                            Image(
                                img, btn.name, Modifier.size(22.dp),
                                colorFilter = ColorFilter.tint(LocalContentColor.current),
                            )
                        } else {
                            Text(btn.name.take(2), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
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
private fun ControlsPage(svc: CapsuleHost) {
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

        // Intensidade da lanterna (Android 13+ em aparelhos compatíveis)
        val maxTorch by Torch.maxLevel.collectAsState()
        val torchLevel by Torch.level.collectAsState()
        if (maxTorch > 1 && torch) {
            SliderRow(Icons.Filled.FlashlightOn, torchLevel.toFloat(), 1f..maxTorch.toFloat()) {
                Torch.setLevel(ctx, it.roundToInt())
            }
        }

        // Controle de ruído dos Galaxy Buds
        val budsAll by BudsBattery.levels.collectAsState()
        val btList by BtHub.devices.collectAsState()
        val buds = BudsBattery.currentAddress()?.let { budsAll[it] }
        val hasBuds = buds != null || btList.any { it.kind == "HEAD" && it.name.contains("Buds", ignoreCase = true) }
        if (hasBuds && Prefs.config.value.budsDetail) {
            val noise = buds?.noise ?: -1
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.10f)).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                listOf(
                    BudsBattery.NOISE_OFF to "Desligado",
                    BudsBattery.NOISE_AMBIENT to "Ambiente",
                    BudsBattery.NOISE_ANC to "Cancelar ruído",
                ).forEach { (mode, label) ->
                    val sel = noise == mode
                    Text(
                        label,
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { BudsBattery.setNoise(ctx, mode) }
                            .padding(vertical = 7.dp),
                        textAlign = TextAlign.Center,
                        color = if (sel) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }

        if (hasBuds) BudsFocusRow()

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

        // Bateria do celular: nível e temperatura
        val batt by Bus.battery.collectAsState()
        if (batt.level >= 0) {
            val hot = batt.temp >= 42f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (batt.charging) Icons.Filled.Bolt else Icons.Filled.BatteryFull, null, Modifier.size(22.dp), tint = levelColor(batt.level))
                Spacer(Modifier.width(10.dp))
                Text("${batt.level}%", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                if (batt.temp > 0f) {
                    Icon(Icons.Filled.Thermostat, null, Modifier.size(18.dp), tint = if (hot) Color(0xFFFF453A) else LocalContentColor.current)
                    Text(
                        "%.1f °C".format(batt.temp).replace('.', ','),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (hot) Color(0xFFFF453A) else LocalContentColor.current,
                    )
                }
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

        val pc = Prefs.config.value
        if (pc.showSpeed || pc.sideLeft == "SPEED" || pc.sideRight == "SPEED") {
            val sp by Sys.speed.collectAsState()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Text("↓ ${fmtSpeed(sp.first)}", style = MaterialTheme.typography.labelLarge)
                Text("↑ ${fmtSpeed(sp.second)}", style = MaterialTheme.typography.labelLarge)
            }
        }

        val devices by BtHub.devices.collectAsState()
        LaunchedEffect(Unit) { BudsBattery.refreshAll(ctx) }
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
    val pomo by Clock.pomoPhase.collectAsState()
    val cycle by Clock.pomoCycle.collectAsState()
    var mode by remember {
        mutableIntStateOf(
            when {
                Clock.pomoPhase.value != 0 -> 2
                Clock.swActive() && !Clock.timerActive() -> 1
                else -> 0
            }
        )
    }
    val chipBg = Color.White.copy(alpha = 0.10f)

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.clip(CircleShape).background(chipBg).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            listOf("Timer", "Cronômetro", "Pomodoro").forEachIndexed { i, label ->
                val sel = mode == i
                Text(
                    label,
                    Modifier
                        .clip(CircleShape)
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable { mode = i }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else LocalContentColor.current,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val big = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")

        if (mode == 2) {
            val active = pomo != 0
            val running = timerEnd > 0
            val color = if (pomo == 2) Green else Tomato
            Text(
                when (pomo) {
                    1 -> "Foco • ciclo $cycle"
                    2 -> "Pausa • ciclo $cycle"
                    else -> "25 min de foco, 5 de pausa"
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (active) color else LocalContentColor.current.copy(alpha = 0.7f),
            )
            Text(
                if (active) fmtClock(Clock.timerRemaining()) else "25:00",
                style = big,
                color = if (active) color else LocalContentColor.current,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (active) {
                    IconButton({ Clock.resetTimer() }) { Icon(Icons.Filled.Stop, "Encerrar") }
                }
                FilledIconButton(
                    {
                        when {
                            !active -> Clock.startPomodoro()
                            running -> Clock.pauseTimer()
                            else -> Clock.startTimer()
                        }
                    },
                    Modifier.size(56.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = color, contentColor = Color.Black),
                ) {
                    Icon(if (active && running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(30.dp))
                }
            }
        } else if (mode == 0) {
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
private fun ShortcutsPage(svc: CapsuleHost, cfg: Config) {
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


/**
 * Para onde vão os toques dos fones agora: qual perfil está nos fones (e de qual app) e quem
 * recebe tocar/pausar/próxima. Com um botão para usar o perfil do app aberto.
 */
@Composable
private fun BudsFocusRow() {
    val ctx = LocalContext.current
    val st by TouchProfiles.status.collectAsState()
    val media by MediaHub.info.collectAsState()
    val cfg by Prefs.config.collectAsState()
    val tick = ticker(1000)
    val open = remember(tick) { TouchProfiles.currentApp }
    val scrolling = remember(tick) { ScrollControl.active }
    val name = { p: String? -> p?.let { AppInfo.load(ctx, it).second } }

    val profileText = when {
        cfg.touchApps.isEmpty() -> null
        st.sending -> "Enviando para os fones…"
        st.failed -> "Não consegui falar com os fones"
        st.preset == null -> "Perfil ainda não enviado"
        else -> "Segurar: ${st.preset!!.short} · ${name(st.app) ?: "padrão"}"
    }
    val tapsText = when {
        scrolling -> "Toques rolam a tela em ${name(open) ?: "este app"}"
        media != null -> "Toques controlam ${name(media!!.pkg)}${if (media!!.playing) "" else " (pausado)"}"
        else -> "Toques: último app de mídia"
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Headphones, null, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            profileText?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                tapsText,
                style = MaterialTheme.typography.labelMedium,
                color = LocalContentColor.current.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // escolher na hora qual perfil usar (útil quando os fones voltaram ao padrão)
        if (cfg.touchApps.isNotEmpty()) {
            var menu by remember { mutableStateOf(false) }
            Box {
                Text(
                    if (TouchProfiles.hasProfile(open) && st.app != open && !st.sending) "Usar ${name(open)}" else "Trocar",
                    Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable {
                            if (TouchProfiles.hasProfile(open) && st.app != open && !st.sending) TouchProfiles.applyNow(ctx)
                            else menu = true
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Padrão · ${TouchPreset.of(cfg.touchDefault)?.short ?: "Modo de ruído"}") },
                        onClick = { menu = false; TouchProfiles.applyFor(ctx, null) },
                    )
                    cfg.touchApps.forEach { (pkg, preset) ->
                        DropdownMenuItem(
                            text = { Text("${name(pkg)} · ${TouchPreset.of(preset)?.short ?: preset}") },
                            onClick = { menu = false; TouchProfiles.applyFor(ctx, pkg) },
                        )
                    }
                }
            }
        }
    }
}
