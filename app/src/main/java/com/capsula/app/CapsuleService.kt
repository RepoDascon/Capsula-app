package com.capsula.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import android.view.RoundedCorner
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Dono de ciclo de vida para usar Compose fora de uma Activity. */
/**
 * Quando a janela muda de tamanho, a borda esquerda muda de lugar e o Android anima esse
 * "movimento" sozinho (a cápsula deslizava vindo da esquerda depois de fechar). Isto desliga
 * essa animação automática: no Android 14+ pela API oficial, antes disso pelo ajuste interno.
 */
private fun disableMoveAnimation(p: WindowManager.LayoutParams) {
    if (Build.VERSION.SDK_INT >= 34) {
        try {
            p.setCanPlayMoveAnimation(false)
            return
        } catch (_: Throwable) {
        }
    }
    try {
        val cls = WindowManager.LayoutParams::class.java
        val flag = try {
            cls.getField("PRIVATE_FLAG_NO_MOVE_ANIMATION").getInt(null)
        } catch (_: Throwable) {
            0x40
        }
        val field = cls.getField("privateFlags")
        field.setInt(p, field.getInt(p) or flag)
    } catch (_: Throwable) {
    }
}

internal class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null as Bundle?)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun stop() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

/** Fecha o painel quando o usuário toca fora da cápsula ou aperta "voltar" (no modo de digitação). */
private class TouchFrame(ctx: Context, val onOutside: () -> Unit) : FrameLayout(ctx) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) {
            onOutside()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) onOutside()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

class CapsuleService : AccessibilityService() {

    companion object {
        var instance: CapsuleService? = null
            private set
    }

    private lateinit var wm: WindowManager
    private var root: TouchFrame? = null
    private var added = false
    private var content: View? = null
    private var fullscreen = false
    /** Só confiamos na detecção se a janela já viu a barra de status visível alguma vez. */
    private var sawStatusBar = false
    private var foreground: String? = null
    private var imePackages: Set<String> = emptySet()
    private val gameCache = HashMap<String, Boolean>()
    private val env = MutableStateFlow(0)
    private val owner = OverlayOwner()
    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "Capsula"
        windowAnimations = 0
        disableMoveAnimation(this)
    }

    private val batteryPoll = object : Runnable {
        override fun run() {
            readBatteryNow()
            handler.postDelayed(this, 60_000)
        }
    }

    private fun readBatteryNow() {
        try {
            val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                batteryReceiver.onReceive(this, sticky)
                return
            }
        } catch (_: Exception) {
        }
        // plano B: só o nível, pelo BatteryManager
        try {
            val bm = getSystemService(BatteryManager::class.java)
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (pct in 0..100) Bus.battery.value = Bus.battery.value.copy(level = pct, charging = bm.isCharging)
        } catch (_: Exception) {
        }
    }

    private var firstBattery = true
    private var hotAlerted = false
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (level < 0) return
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val old = Bus.battery.value
            val pct = level * 100 / scale
            val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            Bus.battery.value = BatteryInfo(pct, plugged, temp)
            // aviso de bateria quente (uma vez, até esfriar)
            if (temp >= 42f && !hotAlerted && Prefs.config.value.tempAlert) {
                hotAlerted = true
                Sys.post("HOT", "Bateria quente", "%.1f °C — deixe o celular esfriar".format(temp).replace('.', ','), 0xFFFF453A)
            } else if (temp < 39f) {
                hotAlerted = false
            }
            if (!firstBattery) {
                if (plugged && !old.charging) {
                    AlwaysOn.onPlugged()
                    Bus.chargeEvent.value = System.currentTimeMillis()
                    Automations.fire(c, Trigger.CHARGE_ON)
                }
                if (!plugged && old.charging) Automations.fire(c, Trigger.CHARGE_OFF)
                if (plugged && pct >= 100 && old.level in 1..99 && Prefs.config.value.fullChargeAlert) {
                    Sys.post("FULL", "Bateria cheia", "Pode desconectar o carregador", 0xFF32D74B)
                }
            }
            firstBattery = false
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Prefs.init(this)
        wm = getSystemService(WindowManager::class.java)
        Torch.init(this)
        MediaHub.attach(this)
        BtHub.start(this)
        Clock.init(this)
        Sys.start(this)
        imePackages = try {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        } catch (_: Exception) {
            emptySet()
        }
        try {
            ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        } catch (_: Exception) {
        }
        // Lê a bateria diretamente agora e a cada minuto (alguns aparelhos não entregam o aviso à cápsula)
        handler.post(batteryPoll)

        owner.start()
        val frame = TouchFrame(this) { Bus.expanded.value = false }
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        val cv = ComposeView(this).apply { setContent { CapsuleRoot(this@CapsuleService) } }
        frame.addView(cv)
        content = cv
        // Detecta tela cheia: quando o app em primeiro plano esconde a barra de status.
        frame.setOnApplyWindowInsetsListener { v, insets ->
            val visible = insets.isVisible(WindowInsets.Type.statusBars())
            if (visible) sawStatusBar = true
            Bus.fullscreenSupported.value = sawStatusBar
            val fs = sawStatusBar && !visible
            if (fs != fullscreen) {
                fullscreen = fs
                env.value++
            }
            v.onApplyWindowInsets(insets)
        }
        root = frame
        val c = Prefs.config.value
        resize(c.width.toFloat(), c.height.toFloat())

        // Iluminação nas bordas quando chega notificação
        scope.launch {
            Bus.notif.collect { n ->
                if (n != null && Prefs.config.value.edgeLighting && !Bus.hidden.value &&
                    System.currentTimeMillis() - n.time < 3000
                ) flashEdge(albumColor(n.icon) ?: Color(0xFF0A84FF))
            }
        }
        // Ativa/desativa a captura das teclas de volume conforme a opção
        scope.launch {
            Prefs.config.collect { c -> setKeyFilter(c.volumeHud) }
        }

        scope.launch { Prefs.config.collect { applyExtras(it) } }
        // esconde a cápsula enquanto o Always On estiver aberto
        scope.launch { AlwaysOn.active.collect { env.value++ } }

        scope.launch {
            combine(Prefs.config, env, Clock.ringing) { c, _, ringing -> c to ringing }
                .collect { (c, ringing) -> applyConfig(c, ringing) }
        }
    }

    private fun isGame(pkg: String): Boolean = gameCache.getOrPut(pkg) {
        try {
            packageManager.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_GAME
        } catch (_: Exception) {
            false
        }
    }

    /** Motivo para esconder a cápsula agora, ou null se ela deve aparecer. */
    private fun hideReason(c: Config): String? {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val pkg = foreground
        val name = { p: String -> AppInfo.load(this, p).second }
        return when {
            AlwaysOn.active.value -> "Always On aberto"
            c.hideLandscape && landscape -> "celular deitado"
            c.hideFullscreen && fullscreen && !Bus.expanded.value -> "tela cheia"
            pkg != null && pkg in c.hideApps -> "app na lista (${name(pkg)})"
            pkg != null && c.hideGames && isGame(pkg) -> "jogo (${name(pkg)})"
            else -> null
        }
    }

    private fun applyConfig(c: Config, ringing: Boolean) {
        val r = root ?: return
        val d = resources.displayMetrics.density
        params.x = (c.offsetX * d).roundToInt()
        params.y = (c.offsetY * d).roundToInt()
        try {
            if (!c.enabled) {
                Bus.hideReason.value = "desativada"
                if (added) { wm.removeView(r); added = false }
                Bus.expanded.value = false
                return
            }
            // O alarme do timer aparece mesmo quando a cápsula estaria escondida.
            val reason = if (ringing) null else hideReason(c)
            val hide = reason != null
            Bus.hidden.value = hide
            Bus.hideReason.value = reason
            if (hide) Bus.expanded.value = false
            content?.visibility = if (hide) View.INVISIBLE else View.VISIBLE
            params.flags = if (hide) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (!added) { wm.addView(r, params); added = true } else wm.updateViewLayout(r, params)
        } catch (_: Exception) {
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        env.value++
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // ignora a barra de status, o teclado e o próprio app
        if (pkg == "com.android.systemui" || pkg in imePackages) return
        if (pkg == packageName && event.className?.toString()?.endsWith("QuickNoteActivity") == true) return
        if (pkg != foreground) {
            val old = foreground
            foreground = pkg
            env.value++
            if (old != null) Automations.fire(this, Trigger.APP_CLOSE, old)
            Automations.fire(this, Trigger.APP_OPEN, pkg)
        }
    }
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        scope.cancel()
        BtHub.stop(this)
        handler.removeCallbacks(batteryPoll)
        Sys.stop(this)
        removeEdge()
        removeExtras()
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        if (added) try { wm.removeView(root) } catch (_: Exception) {}
        added = false
        owner.stop()
        super.onDestroy()
    }

    /**
     * Define o tamanho da janela (em dp). Inclui uma folga nas laterais e embaixo
     * para o leve "quique" da animação não ser cortado.
     */
    fun resize(wDp: Float, hDp: Float) {
        val d = resources.displayMetrics.density
        val w = ((wDp + 24f) * d).roundToInt()
        val h = ((hDp + 16f) * d).roundToInt()
        if (w == params.width && h == params.height) return
        params.width = w
        params.height = h
        if (added) try { wm.updateViewLayout(root, params) } catch (_: Exception) {}
    }

    // ---------- barra de volume na cápsula ----------

    private fun setKeyFilter(on: Boolean) {
        try {
            val info = serviceInfo ?: return
            val want = if (on) info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            else info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
            if (want != info.flags) {
                info.flags = want
                serviceInfo = info
            }
        } catch (_: Exception) {
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val c = Prefs.config.value
        if (!c.volumeHud || Bus.hidden.value) return false
        val up = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
        if (!up && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val am = getSystemService(AudioManager::class.java)
        // em ligação ou tocando, deixa o Android cuidar do volume
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION ||
            am.mode == AudioManager.MODE_RINGTONE
        ) return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            val stream = if (am.isMusicActive) AudioManager.STREAM_MUSIC else AudioManager.STREAM_RING
            val flags = if (stream == AudioManager.STREAM_RING) AudioManager.FLAG_ALLOW_RINGER_MODES else 0
            try {
                am.adjustStreamVolume(stream, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, flags)
            } catch (_: Exception) {
            }
            Sys.volume.value = VolumeEvent(
                System.currentTimeMillis(), stream,
                am.getStreamVolume(stream), am.getStreamMaxVolume(stream), am.ringerMode,
            )
        }
        return true
    }

    // ---------- nota rápida ----------

    /** Abre a janelinha de nota rápida (com teclado) por cima do app atual. */
    fun openQuickNote() {
        collapse()
        try {
            startActivity(
                Intent(this, QuickNoteActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } catch (_: Exception) {
        }
    }

    // ---------- cápsulas extras ----------

    private val extraRoots = arrayOfNulls<FrameLayout>(2)
    private val extraParams = Array(2) {
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "CapsulaExtra$it"
            windowAnimations = 0
            disableMoveAnimation(this)
        }
    }

    /** Cria, posiciona ou remove as cápsulas extras conforme as configurações. */
    private fun applyExtras(c: Config) {
        val d = resources.displayMetrics.density
        listOf(c.extra1 to c.extra1X, c.extra2 to c.extra2X).forEachIndexed { i, (type, x) ->
            val want = c.enabled && type != "NONE"
            val root = extraRoots[i]
            try {
                if (!want) {
                    if (root != null) {
                        wm.removeView(root)
                        extraRoots[i] = null
                    }
                    return@forEachIndexed
                }
                val p = extraParams[i]
                p.x = (x * d).roundToInt()
                p.y = (c.offsetY * d).roundToInt()
                if (root == null) {
                    val frame = FrameLayout(this)
                    frame.setViewTreeLifecycleOwner(owner)
                    frame.setViewTreeSavedStateRegistryOwner(owner)
                    frame.addView(ComposeView(this).apply { setContent { ExtraCapsule(i) } })
                    wm.addView(frame, p)
                    extraRoots[i] = frame
                } else {
                    wm.updateViewLayout(root, p)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun removeExtras() {
        extraRoots.forEachIndexed { i, r ->
            if (r != null) try { wm.removeView(r) } catch (_: Exception) {}
            extraRoots[i] = null
        }
    }

    // ---------- iluminação nas bordas ----------

    private var edgeRoot: FrameLayout? = null
    private val edgeState = mutableStateOf<Pair<Color, Long>?>(null)

    private fun cornerRadiusDp(): Float {
        val d = resources.displayMetrics.density
        return try {
            if (Build.VERSION.SDK_INT >= 31) {
                val rc = wm.currentWindowMetrics.windowInsets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                if (rc != null && rc.radius > 0) rc.radius / d else 40f
            } else 40f
        } catch (_: Exception) {
            40f
        }
    }

    fun flashEdge(color: Color) {
        if (edgeRoot == null) {
            val frame = FrameLayout(this)
            frame.setViewTreeLifecycleOwner(owner)
            frame.setViewTreeSavedStateRegistryOwner(owner)
            val radius = cornerRadiusDp()
            frame.addView(ComposeView(this).apply {
                setContent {
                    val st = edgeState.value
                    if (st != null) EdgeGlow(st.first, radius, st.second) { removeEdge() }
                }
            })
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                title = "CapsulaEdge"
            }
            try {
                wm.addView(frame, p)
                edgeRoot = frame
            } catch (_: Exception) {
                return
            }
        }
        edgeState.value = color to System.currentTimeMillis()
    }

    private fun removeEdge() {
        val r = edgeRoot ?: return
        edgeRoot = null
        edgeState.value = null
        try { wm.removeView(r) } catch (_: Exception) {}
    }

    private fun collapse() { Bus.expanded.value = false }

    private fun global(action: Int, delay: Long = 0) {
        collapse()
        handler.postDelayed({ performGlobalAction(action) }, delay)
    }

    fun run(action: Action, app: String) {
        when (action) {
            Action.NONE -> Unit
            Action.EXPAND -> {
                if (!Bus.expanded.value) Bus.page.value = if (MediaHub.info.value != null) 0 else 1
                Bus.expanded.value = !Bus.expanded.value
            }
            Action.CODES -> { Bus.page.value = 3; Bus.expanded.value = true }
            Action.TIMER -> { Bus.page.value = 4; Bus.expanded.value = true }
            Action.STOPWATCH -> Clock.swToggle()
            Action.QUICK_NOTE -> openQuickNote()
            Action.NOISE -> BudsBattery.cycleNoise(this)
            Action.DISMISS -> Unit // tratado na própria cápsula
            Action.MEDIA_PLAY_PAUSE -> MediaHub.playPause()
            Action.MEDIA_NEXT -> MediaHub.next()
            Action.MEDIA_PREV -> MediaHub.prev()
            Action.FLASHLIGHT -> Torch.toggle(this)
            Action.SCREENSHOT -> global(GLOBAL_ACTION_TAKE_SCREENSHOT, 400)
            Action.NOTIFICATIONS -> global(GLOBAL_ACTION_NOTIFICATIONS)
            Action.QUICK_SETTINGS -> global(GLOBAL_ACTION_QUICK_SETTINGS)
            Action.LOCK -> global(GLOBAL_ACTION_LOCK_SCREEN)
            Action.HOME -> global(GLOBAL_ACTION_HOME)
            Action.BACK -> global(GLOBAL_ACTION_BACK)
            Action.RECENTS -> global(GLOBAL_ACTION_RECENTS)
            Action.OPEN_APP -> launchApp(app)
        }
    }

    fun launchApp(pkg: String) {
        if (pkg.isBlank()) return
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return
        collapse()
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun openIntent(pi: android.app.PendingIntent?, pkg: String) {
        collapse()
        if (pi != null && sendPendingIntent(this, pi)) return
        launchApp(pkg)
    }

    fun openNotif(n: NotifEvent) {
        collapse()
        val pi = n.intent
        if (pi != null && sendPendingIntent(this, pi)) return
        launchApp(n.pkg)
    }
}
