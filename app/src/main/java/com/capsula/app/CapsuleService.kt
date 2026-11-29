package com.capsula.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Dono de ciclo de vida para usar Compose fora de uma Activity. */
private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner {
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

/** Fecha o painel quando o usuário toca fora da cápsula. */
private class TouchFrame(ctx: Context, val onOutside: () -> Unit) : FrameLayout(ctx) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) {
            onOutside()
            return true
        }
        return super.dispatchTouchEvent(ev)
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
    }

    private var firstBattery = true
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val was = Bus.battery.value.charging
            Bus.battery.value = BatteryInfo(level * 100 / scale, plugged)
            if (!firstBattery && plugged && !was) Bus.chargeEvent.value = System.currentTimeMillis()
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
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)

        owner.start()
        val frame = TouchFrame(this) { Bus.expanded.value = false }
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        frame.addView(ComposeView(this).apply { setContent { CapsuleRoot(this@CapsuleService) } })
        root = frame
        val c = Prefs.config.value
        resize(c.width.toFloat(), c.height.toFloat())

        scope.launch { Prefs.config.collect { applyConfig(it) } }
    }

    private fun applyConfig(c: Config) {
        val r = root ?: return
        val d = resources.displayMetrics.density
        params.x = (c.offsetX * d).roundToInt()
        params.y = (c.offsetY * d).roundToInt()
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val show = c.enabled && !(c.hideLandscape && landscape)
        try {
            when {
                show && !added -> { wm.addView(r, params); added = true }
                !show && added -> { wm.removeView(r); added = false; Bus.expanded.value = false }
                added -> wm.updateViewLayout(r, params)
            }
        } catch (_: Exception) {
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyConfig(Prefs.config.value)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        scope.cancel()
        BtHub.stop(this)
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

    fun openNotif(n: NotifEvent) {
        collapse()
        val pi = n.intent
        if (pi != null && sendPendingIntent(this, pi)) return
        launchApp(n.pkg)
    }
}
