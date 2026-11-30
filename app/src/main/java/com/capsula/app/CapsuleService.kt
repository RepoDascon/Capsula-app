package com.capsula.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Modo completo: a cápsula hospedada pelo serviço de Acessibilidade. */
class CapsuleService : AccessibilityService() {

    companion object {
        var instance: CapsuleService? = null
            private set
    }

    private var host: CapsuleHost? = null
    private val scope = MainScope()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Prefs.init(this)
        // se o modo sobreposição estava rodando, a Acessibilidade assume
        OverlayService.stop(this)
        host = CapsuleHost(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) { performGlobalAction(it) }
            .also { it.start() }
        // Ativa/desativa a captura das teclas de volume conforme a opção
        scope.launch { Prefs.config.collect { c -> setKeyFilter(c.volumeHud) } }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        host?.onForeground(pkg, event.className?.toString())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host?.configChanged()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        // Acessibilidade desligada: se o usuário escolheu o modo sobreposição, ele assume
        OverlayService.startIfWanted(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (instance === this) instance = null
        host?.destroy()
        host = null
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

}
