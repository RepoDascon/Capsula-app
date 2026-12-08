package com.capsula.app

import android.content.Context
import android.os.Handler
import android.os.Looper

/** O que o "toque e segure" dos Galaxy Buds faz (valores do protocolo dos fones). */
enum class TouchPreset(val label: String, val short: String, val left: Int, val right: Int, val touchesOn: Boolean) {
    NOISE("Segurar troca o modo de ruído", "Modo de ruído", 2, 2, true),
    VOLUME("Segurar muda o volume (esq. abaixa, dir. aumenta)", "Volume", 3, 3, true),
    ASSIST("Segurar chama o assistente", "Assistente", 1, 1, true),
    SPOTIFY("Segurar abre o Spotify", "Spotify", 4, 4, true),
    /** Ação personalizada dos fones (5 esquerdo, 6 direito): a Cápsula escuta e desliga a tela. */
    SCREEN_OFF("Segurar desliga a tela do celular", "Desligar a tela", 5, 6, true),
    OFF("Toques desligados", "Desligados", 2, 2, false),
    ;

    companion object {
        fun of(k: String?) = entries.firstOrNull { it.name == k }
    }
}

/**
 * Perfis de toque por app: ao abrir um app com perfil, configura os fones; ao sair, volta ao
 * padrão. Só age quando existe pelo menos um app com perfil (senão não mexe nos fones).
 */
object TouchProfiles {
    private val handler = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var foreground: String? = null
    /** Perfil que os fones têm agora (null = desconhecido). */
    private var applied: TouchPreset? = null
    private var pending: Runnable? = null

    private fun target(pkg: String?): TouchPreset? {
        val c = Prefs.config.value
        if (c.touchApps.isEmpty()) return null
        return TouchPreset.of(pkg?.let { c.touchApps[it] }) ?: TouchPreset.of(c.touchDefault) ?: TouchPreset.NOISE
    }

    /** Novo app em primeiro plano. Espera um pouco: ao trocar de app o sistema passa por outros. */
    fun onApp(ctx: Context, pkg: String?) {
        app = ctx.applicationContext
        foreground = pkg
        schedule(1200)
    }

    /** Ajustes mudaram: aplica de novo. */
    fun onConfigChanged() {
        if (app != null) schedule(600)
    }

    fun onBudsConnected(ctx: Context) {
        app = ctx.applicationContext
        applied = null
        schedule(0)
    }

    fun onBudsDisconnected() {
        applied = null
        pending?.let { handler.removeCallbacks(it) }
    }

    /** Tela apagou: para de escutar os fones; acendeu: confere de novo. */
    fun onScreen(on: Boolean) {
        if (!on) BudsBattery.stopListening() else if (app != null) schedule(500)
    }

    /** Só mantém o canal aberto enquanto o app da tela usa "desligar a tela". */
    private fun listenFor(ctx: Context, t: TouchPreset) {
        if (t == TouchPreset.SCREEN_OFF && Sys.screenOn.value) {
            BudsBattery.startListening(ctx) { ScreenLock.lock(ctx) }
        } else {
            BudsBattery.stopListening()
        }
    }

    private fun schedule(delayMs: Long) {
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            val ctx = app ?: return@Runnable
            val t = target(foreground) ?: run {
                BudsBattery.stopListening()
                return@Runnable
            }
            if (!BudsBattery.budsConnected()) return@Runnable
            if (t == applied) {
                listenFor(ctx, t)
                return@Runnable
            }
            applied = t // evita mandar de novo enquanto envia
            BudsBattery.setTouch(ctx, t.left, t.right, t.touchesOn) { ok ->
                if (!ok && applied == t) applied = null
                if (ok) listenFor(ctx, t)
            }
        }
        pending = r
        handler.postDelayed(r, delayMs)
    }
}
