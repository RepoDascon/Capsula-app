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

    /**
     * Carregador conectado: se a tela estiver apagada ou na tela de bloqueio, abre já
     * (sem esperar a animação de carga da Samsung terminar e a tela apagar).
     * Com o celular desbloqueado e em uso, não interrompe.
     */
    fun onChargerConnected(ctx: Context) {
        val c = Prefs.config.value
        if (!c.enabled || active.value) return
        val screenOn = try {
            ctx.getSystemService(android.os.PowerManager::class.java).isInteractive
        } catch (_: Exception) {
            true
        }
        val locked = try {
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        } catch (_: Exception) {
            false
        }
        if (!screenOn || locked) show(ctx, fast = true)
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastLaunch = 0L

    /**
     * Abre o Always On. A própria tela dele acende o display direto nela (sem passar pela
     * tela de bloqueio), e só uma abertura acontece a cada poucos segundos — evita piscadas.
     * [manual] = aberto pelo botão "Ver agora" (não exige carregador).
     */
    fun show(ctx: Context, manual: Boolean = false, fast: Boolean = false) {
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
        // espera um instante para o Android terminar de apagar a tela antes de acender de novo
        when {
            manual -> launch()
            fast -> handler.postDelayed(launch, 150)
            else -> handler.postDelayed(launch, 250)
        }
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
        applyRotation()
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

    /** Gira pelo sensor mesmo com a rotação automática do celular desligada (se a opção estiver ativa). */
    private fun applyRotation() {
        requestedOrientation = if (Prefs.config.value.autoRotate) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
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
        applyRotation()
        AlwaysOn.active.value = true
    }

    private var visible = false
    private val closer = android.os.Handler(android.os.Looper.getMainLooper())
    private val closeIfHidden = Runnable { if (!visible && !isFinishing) finish() }

    override fun onStart() {
        super.onStart()
        visible = true
        closer.removeCallbacks(closeIfHidden)
    }

    override fun onStop() {
        super.onStop()
        visible = false
        AlwaysOn.onClosed()
        // apagou a tela ou saiu: fecha de vez depois de um instante, para nada continuar
        // rodando escondido (relógio, ambilight, leitura do som). O instante evita fechar
        // numa troca rápida do Android ao acender a tela; ao girar a tela, só é recriada.
        if (!isChangingConfigurations) closer.postDelayed(closeIfHidden, 3000)
    }

    override fun onDestroy() {
        closer.removeCallbacks(closeIfHidden)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

