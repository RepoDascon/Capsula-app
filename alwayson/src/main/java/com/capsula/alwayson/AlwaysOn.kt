package com.capsula.alwayson

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * "Always On" próprio do Cápsula, estilo StandBy: aparece quando a tela é apagada
 * com o celular carregando, e some ao desbloquear ou tirar do carregador.
 */
object AlwaysOn {
    /** A tela do Always On está aberta. */
    val active = MutableStateFlow(false)

    /** O usuário apagou o Always On pelo botão de ligar: não reabre até desbloquear ou reconectar. */
    private var suppressed = false
    private var lastClosed = 0L

    fun onClosed() {
        active.value = false
        lastClosed = System.currentTimeMillis()
    }

    /** O usuário fechou com toque duplo: não reabre até desbloquear ou reconectar. */
    fun dismissByUser() {
        suppressed = true
    }

    /** Chamado quando a tela apaga. */
    fun onScreenOff(ctx: Context) {
        if (active.value || System.currentTimeMillis() - lastClosed < 2000) {
            // estava aberto e a tela apagou: o usuário quer a tela desligada de verdade
            suppressed = true
            return
        }
        val c = Prefs.config.value
        if (!c.enabled || suppressed || !DeviceState.battery.value.charging) return
        show(ctx)
    }

    fun onUnlocked() {
        suppressed = false
    }

    fun onPlugged() {
        suppressed = false
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastLaunch = 0L

    /**
     * Abre o Always On. A própria tela dele acende o display direto nela (sem passar pela
     * tela de bloqueio), e só uma abertura acontece a cada poucos segundos — evita piscadas.
     * [manual] = aberto pelo botão "Ver agora" (não exige carregador).
     */
    fun show(ctx: Context, manual: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!manual && now - lastLaunch < 5000) return
        lastLaunch = now
        val app = ctx.applicationContext
        val launch = {
            try {
                app.startActivity(
                    Intent(app, AlwaysOnActivity::class.java)
                        .putExtra("manual", manual)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                )
            } catch (_: Exception) {
            }
        }
        // espera o Android terminar de apagar a tela antes de acender de novo
        if (manual) launch() else handler.postDelayed(launch, 500)
    }
}

class AlwaysOnActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setBrightness(Prefs.config.value.brightness / 100f)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContent {
            val scheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(this) else darkColorScheme()
            MaterialTheme(colorScheme = scheme) {
                AlwaysOnScreen(
                    manual = intent.getBooleanExtra("manual", false),
                    onExit = { byUser ->
                        if (byUser) AlwaysOn.dismissByUser()
                        finish()
                    },
                    onUnlock = { unlock() },
                    onBrighten = { on -> setBrightness(if (on) 0.35f else Prefs.config.value.brightness / 100f) },
                )
            }
        }
    }

    private fun setBrightness(v: Float) {
        window.attributes = window.attributes.apply { screenBrightness = v.coerceIn(0.01f, 1f) }
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = finish()
            })
        } else {
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        AlwaysOn.active.value = true
    }

    override fun onStop() {
        super.onStop()
        AlwaysOn.onClosed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

@Composable
private fun AlwaysOnScreen(manual: Boolean, onExit: (byUser: Boolean) -> Unit, onUnlock: () -> Unit, onBrighten: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val cfg by Prefs.config.collectAsState()
    val batt by DeviceState.battery.collectAsState()
    val media by MediaHub.info.collectAsState()
    val locked by DeviceState.locked.collectAsState()
    val nextAlarm by DeviceState.nextAlarm.collectAsState()
    val accent = MaterialTheme.colorScheme.primary

    // fecha sozinho ao tirar do carregador ou desbloquear
    var wasLocked by remember { mutableStateOf(locked) }
    var wasCharging by remember { mutableStateOf(batt.charging) }
    LaunchedEffect(batt.charging, locked) {
        if (wasCharging && !batt.charging && !manual) onExit(false)
        if (wasLocked && !locked) onExit(false)
        wasLocked = locked
        wasCharging = batt.charging
    }

    // relógio
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val br = Locale("pt", "BR")
    val time = remember(now / 1000, cfg.seconds) {
        SimpleDateFormat(if (cfg.seconds) "HH:mm:ss" else "HH:mm", br).format(Date(now))
    }
    val date = remember(now / 3_600_000) {
        SimpleDateFormat("EEEE, d 'de' MMMM", br).format(Date(now)).replaceFirstChar { it.uppercase() }
    }

    // proteção contra marcas na tela: o conteúdo muda um pouco de lugar a cada minuto
    var shiftX by remember { mutableStateOf(0) }
    var shiftY by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            shiftX = Random.nextInt(-14, 15)
            shiftY = Random.nextInt(-14, 15)
        }
    }
    val ox by animateDpAsState(shiftX.dp, tween(2000), label = "ox")
    val oy by animateDpAsState(shiftY.dp, tween(2000), label = "oy")

    // toque acende um pouco por alguns segundos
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
        val landscape = maxWidth > maxHeight
        val clockSize = if (landscape) 96.sp else 84.sp
        val dim = if (bright) 1f else 0.85f

        val clock: @Composable () -> Unit = {
            Column(horizontalAlignment = if (landscape) Alignment.Start else Alignment.CenterHorizontally) {
                Text(
                    time,
                    color = accent.copy(alpha = dim),
                    fontSize = clockSize,
                    fontWeight = FontWeight.Light,
                    style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                )
                Text(date, color = Color.White.copy(alpha = 0.7f * dim), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bolt, null, Modifier.size(20.dp), tint = Green.copy(alpha = dim))
                    Spacer(Modifier.width(4.dp))
                    val details = remember(now / 30_000) { Power.details(ctx) }
                    val parts = listOfNotNull(
                        if (batt.level >= 0) "${batt.level}%" else null,
                        details.second?.let { "cheio em ${fmtMinutes(it)}" },
                        details.first?.let { "%.0f W".format(it) },
                    )
                    Text(parts.joinToString(" • "), color = Color.White.copy(alpha = 0.75f * dim), style = MaterialTheme.typography.bodyLarge)
                }
                if (nextAlarm > now && nextAlarm - now <= 24 * 3_600_000L) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Alarm, null, Modifier.size(18.dp), tint = Orange.copy(alpha = dim))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            SimpleDateFormat("HH:mm", br).format(Date(nextAlarm)),
                            color = Color.White.copy(alpha = 0.7f * dim),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }

        val player: @Composable () -> Unit = {
            val m = media
            if (m != null && cfg.media) AodPlayer(m, dim)
        }

        Box(Modifier.fillMaxSize().offset(ox, oy).padding(32.dp)) {
            if (landscape) {
                Row(
                    Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    clock()
                    Box(Modifier.widthIn(max = 360.dp)) { player() }
                }
            } else {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    clock()
                    Spacer(Modifier.height(48.dp))
                    player()
                }
            }
        }

        AnimatedVisibility(
            visible = hint,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            enter = fadeIn(),
            exit = fadeOut(tween(800)),
        ) {
            Text(
                "Deslize para cima para desbloquear • toque duas vezes para sair",
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun AodPlayer(m: MediaInfo, dim: Float) {
    val fg = Color.White.copy(alpha = dim)
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            val img = remember(m.art) { m.art?.asImageBitmap() }
            if (img != null) {
                Image(
                    img, null,
                    Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop,
                    alpha = dim,
                )
            } else {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.MusicNote, null, tint = fg) }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(m.artist, color = fg.copy(alpha = 0.65f * dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { (pos.toFloat() / m.duration).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = MaterialTheme.colorScheme.primary.copy(alpha = dim),
                trackColor = Color.White.copy(alpha = 0.12f),
                drawStopIndicator = {},
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            IconButton({ MediaHub.prev() }) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(34.dp), tint = fg) }
            IconButton({ MediaHub.playPause() }, Modifier.size(64.dp)) {
                Icon(if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play/Pause", Modifier.size(48.dp), tint = fg)
            }
            IconButton({ MediaHub.next() }) { Icon(Icons.Filled.SkipNext, "Próxima", Modifier.size(34.dp), tint = fg) }
        }
    }
}

