package com.capsula.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent

enum class Trigger(val label: String, val needsApp: Boolean = false) {
    HEAD_ON("Conectar o fone"),
    HEAD_OFF("Desconectar o fone"),
    CHARGE_ON("Conectar o carregador"),
    CHARGE_OFF("Desconectar o carregador"),
    APP_OPEN("Abrir um app", true),
    APP_CLOSE("Sair de um app", true);

    companion object {
        fun of(n: String) = entries.firstOrNull { it.name == n } ?: HEAD_ON
    }
}

enum class RuleAction(val label: String, val needsApp: Boolean = false) {
    OPEN_APP("Abrir um app", true),
    MEDIA_PLAY("Tocar música"),
    MEDIA_PAUSE("Pausar música"),
    DND_ON("Ligar Não perturbe"),
    DND_OFF("Desligar Não perturbe"),
    RING_VIBRATE("Modo vibrar"),
    RING_NORMAL("Modo som"),
    RING_SILENT("Modo silencioso"),
    TORCH("Ligar/desligar lanterna");

    companion object {
        fun of(n: String) = entries.firstOrNull { it.name == n } ?: OPEN_APP
    }
}

object Automations {

    fun describe(r: Rule, ctx: Context): String {
        val t = Trigger.of(r.trigger)
        val a = RuleAction.of(r.action)
        val tApp = if (t.needsApp) " (${AppInfo.load(ctx, r.triggerApp).second})" else ""
        val aApp = if (a.needsApp) " (${AppInfo.load(ctx, r.actionApp).second})" else ""
        return "Ao ${t.label.lowercase()}$tApp → ${a.label.lowercase()}$aApp"
    }

    fun fire(ctx: Context, trigger: Trigger, pkg: String? = null) {
        Prefs.config.value.rules
            .filter { it.enabled && it.trigger == trigger.name && (!trigger.needsApp || it.triggerApp == pkg) }
            .forEach { run(ctx, it) }
    }

    private fun run(ctx: Context, r: Rule) {
        val am = ctx.getSystemService(AudioManager::class.java)
        try {
            when (RuleAction.of(r.action)) {
                RuleAction.OPEN_APP -> {
                    val svc = CapsuleService.instance
                    if (svc != null) svc.launchApp(r.actionApp)
                    else ctx.packageManager.getLaunchIntentForPackage(r.actionApp)?.let {
                        ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                RuleAction.MEDIA_PLAY -> mediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
                RuleAction.MEDIA_PAUSE -> mediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
                RuleAction.DND_ON -> NotifListener.setDnd(true)
                RuleAction.DND_OFF -> NotifListener.setDnd(false)
                RuleAction.RING_VIBRATE -> am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                RuleAction.RING_NORMAL -> am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                RuleAction.RING_SILENT -> am.ringerMode = AudioManager.RINGER_MODE_SILENT
                RuleAction.TORCH -> Torch.toggle(ctx)
            }
        } catch (_: Exception) {
            // ex.: modo silencioso exige permissão de Não perturbe em alguns aparelhos
        }
    }

    /** Tecla de mídia: funciona mesmo se nenhum player estiver aberto (retoma o último). */
    private fun mediaKey(am: AudioManager, code: Int) {
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}
