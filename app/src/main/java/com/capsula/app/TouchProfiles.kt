package com.capsula.app

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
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

/** O que está valendo nos fones agora, para mostrar na cápsula. */
data class TouchStatus(
    /** Perfil nos fones (null = ainda não enviado / desconhecido). */
    val preset: TouchPreset? = null,
    /** App dono do perfil (null = perfil padrão). */
    val app: String? = null,
    /** Enviando para os fones agora. */
    val sending: Boolean = false,
    /** Último envio falhou. */
    val failed: Boolean = false,
)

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
    /** Apps que são telas inicias (launchers): contam como "saí do app". */
    private var homes: Set<String>? = null

    val status = MutableStateFlow(TouchStatus())

    /** App aberto agora, como os perfis enxergam. */
    val currentApp: String? get() = foreground

    private fun target(pkg: String?): TouchPreset? {
        val c = Prefs.config.value
        if (c.touchApps.isEmpty()) return null
        return TouchPreset.of(pkg?.let { c.touchApps[it] }) ?: TouchPreset.of(c.touchDefault) ?: TouchPreset.NOISE
    }

    /** O app tem perfil próprio? */
    fun hasProfile(pkg: String?) = pkg != null && Prefs.config.value.touchApps.containsKey(pkg)

    /**
     * Janelas passageiras (avisos do sistema, diálogos, painéis da Samsung, teclados) também
     * disparam "app aberto". Elas faziam os toques voltarem ao padrão sem você sair do app.
     * Só conta como troca de app quem tem ícone na gaveta ou é a tela inicial.
     */
    private fun isRealApp(ctx: Context, pkg: String): Boolean {
        val pm = ctx.packageManager
        if (homes == null) {
            homes = try {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .map { it.activityInfo.packageName }.toSet()
            } catch (_: Exception) {
                emptySet()
            }
        }
        if (pkg in homes.orEmpty()) return true
        return try {
            pm.getLaunchIntentForPackage(pkg) != null
        } catch (_: Exception) {
            true
        }
    }

    /** Novo app em primeiro plano. Espera um pouco: ao trocar de app o sistema passa por outros. */
    fun onApp(ctx: Context, pkg: String?) {
        app = ctx.applicationContext
        if (pkg != null && !isRealApp(ctx, pkg)) return
        foreground = pkg
        schedule(1200)
    }

    /** Ajustes mudaram: aplica de novo. */
    fun onConfigChanged() {
        if (app != null) schedule(600)
    }

    /** Reenvia o perfil do app aberto agora (botão na cápsula), mesmo que pareça já aplicado. */
    fun applyNow(ctx: Context) {
        app = ctx.applicationContext
        applied = null
        schedule(0, announce = true)
    }

    /**
     * Usa o perfil de um app escolhido na hora (ou o padrão, com null), como se ele estivesse
     * aberto. Vale até a próxima troca de app.
     */
    fun applyFor(ctx: Context, pkg: String?) {
        app = ctx.applicationContext
        foreground = pkg
        applied = null
        schedule(0, announce = true)
    }

    fun onBudsConnected(ctx: Context) {
        app = ctx.applicationContext
        applied = null
        schedule(0)
    }

    fun onBudsDisconnected() {
        applied = null
        status.value = TouchStatus()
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

    private fun schedule(delayMs: Long, announce: Boolean = false) {
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            val ctx = app ?: return@Runnable
            val pkg = foreground
            val t = target(pkg) ?: run {
                BudsBattery.stopListening()
                return@Runnable
            }
            val owner = if (hasProfile(pkg)) pkg else null
            if (!BudsBattery.budsConnected()) return@Runnable
            if (t == applied) {
                status.value = status.value.copy(app = owner)
                listenFor(ctx, t)
                return@Runnable
            }
            val changed = applied != null && applied != t
            applied = t // evita mandar de novo enquanto envia
            status.value = TouchStatus(t, owner, sending = true)
            BudsBattery.setTouch(ctx, t.left, t.right, t.touchesOn) { ok ->
                if (!ok && applied == t) applied = null
                status.value = TouchStatus(if (ok) t else null, owner, sending = false, failed = !ok)
                if (ok) {
                    listenFor(ctx, t)
                    // avisa na cápsula quando o fone muda de comportamento
                    if (changed || announce) {
                        val name = owner?.let { AppInfo.load(ctx, it).second } ?: "Padrão"
                        Sys.post("ANC", "Fone: ${t.short}", name, 0xFF64D2FF)
                    }
                }
            }
        }
        pending = r
        handler.postDelayed(r, delayMs)
    }
}
