package com.capsula.alwayson

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Atualização dentro do app: confere a última versão publicada no GitHub, baixa o APK
 * e abre o instalador do Android com ele (as configurações são mantidas, pois a assinatura é a mesma).
 */
object Updater {
    private const val API = "https://api.github.com/repos/RepoDascon/Capsula-app/releases/latest"
    private const val PREFIX = "AlwaysOn-"

    data class Release(val version: Int, val url: String, val size: Long)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val progress: Float) : State
        /** Baixado: falta o usuário confirmar no instalador (ou permitir a instalação). */
        data class Ready(val version: Int) : State
        data class Failed(val message: String) : State
    }

    val state = MutableStateFlow<State>(State.Idle)
    private var lastCheck = 0L
    private val main = Handler(Looper.getMainLooper())

    fun currentVersion(ctx: Context): Long = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
    } catch (_: Exception) {
        0
    }

    private fun set(s: State) = main.post { state.value = s }

    private fun apkFile(ctx: Context) = File(File(ctx.cacheDir, "updates").apply { mkdirs() }, "update.apk")

    /** O Android permite que este app instale atualizações? */
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Leva à tela "Instalar apps desconhecidos" deste app. */
    fun openInstallPermission(ctx: Context) {
        try {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    /** Confere se há versão nova (no máximo a cada 30 min, a menos que [force]). */
    fun check(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val s = state.value
        if (s is State.Checking || s is State.Downloading || s is State.Ready) return
        if (!force && now - lastCheck < 30 * 60_000 && s !is State.Idle && s !is State.Failed) return
        lastCheck = now
        val current = currentVersion(ctx)
        set(State.Checking)
        thread(name = "update-check") {
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                val body = c.inputStream.bufferedReader().readText()
                c.disconnect()
                val o = JSONObject(body)
                val version = o.optString("tag_name").removePrefix("build-").toIntOrNull() ?: 0
                val assets = o.optJSONArray("assets")
                var release: Release? = null
                if (assets != null) for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    val name = a.optString("name")
                    if (name.startsWith(PREFIX) && name.endsWith(".apk")) {
                        release = Release(version, a.optString("browser_download_url"), a.optLong("size"))
                    }
                }
                set(if (release != null && version > current) State.Available(release) else State.UpToDate)
            } catch (e: Exception) {
                set(State.Failed("Sem conexão com o GitHub"))
            }
        }
    }

    /** Baixa e abre o instalador. */
    fun install(ctx: Context, r: Release) {
        val app = ctx.applicationContext
        set(State.Downloading(0f))
        thread(name = "update-download") {
            try {
                val file = apkFile(app)
                file.delete()
                var url = URL(r.url)
                var c: HttpURLConnection
                // o GitHub redireciona o download para outro endereço
                var hops = 0
                while (true) {
                    c = url.openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 10000
                    c.readTimeout = 20000
                    val code = c.responseCode
                    if (code in 300..399 && hops++ < 5) {
                        url = URL(url, c.getHeaderField("Location"))
                        c.disconnect()
                        continue
                    }
                    if (code != 200) throw IllegalStateException("HTTP $code")
                    break
                }
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.size
                c.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPost = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (total > 0 && now - lastPost > 150) {
                                lastPost = now
                                set(State.Downloading((done.toFloat() / total).coerceIn(0f, 1f)))
                            }
                        }
                    }
                }
                c.disconnect()
                set(State.Ready(r.version))
                main.post { openInstaller(app) }
            } catch (e: Exception) {
                set(State.Failed("Falhou ao baixar: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    /** Abre o instalador do Android com o APK baixado (ou a permissão, se faltar). */
    fun openInstaller(ctx: Context) {
        val file = apkFile(ctx)
        if (!file.exists()) {
            set(State.Failed("Arquivo da atualização não encontrado; baixe de novo"))
            return
        }
        if (!canInstall(ctx)) {
            openInstallPermission(ctx)
            return
        }
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            set(State.Failed("Não consegui abrir o instalador: ${e.message ?: e.javaClass.simpleName}"))
        }
    }
}

/** Cartão de atualização para a tela de configurações. */
@Composable
fun UpdateCardContent() {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    LaunchedEffect(Unit) { Updater.check(ctx) }
    // ao voltar da tela de permissão, reavalia
    var allowed by remember { mutableStateOf(Updater.canInstall(ctx)) }
    LifecycleResumeEffect(Unit) {
        allowed = Updater.canInstall(ctx)
        onPauseOrDispose { }
    }
    val current = Updater.currentVersion(ctx)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val s = st) {
            is Updater.State.Available -> {
                Text("Nova versão disponível: ${s.release.version} (você tem a $current)")
                Button({ Updater.install(ctx, s.release) }, Modifier.fillMaxWidth()) { Text("Baixar e instalar") }
            }
            is Updater.State.Downloading -> {
                Text("Baixando… ${(s.progress * 100).toInt()}%")
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().height(6.dp))
            }
            is Updater.State.Ready -> {
                Text("Versão ${s.version} baixada.")
                if (!Updater.canInstall(ctx)) {
                    Text(
                        "Falta permitir que este app instale atualizações: ative \"Permitir desta fonte\" e volte aqui.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button({ Updater.openInstallPermission(ctx) }, Modifier.fillMaxWidth()) { Text("Permitir instalar atualizações") }
                }
                Button({ Updater.openInstaller(ctx) }, Modifier.fillMaxWidth()) { Text("Instalar agora") }
            }
            Updater.State.Checking -> Text("Procurando atualização…")
            Updater.State.UpToDate -> Text("✅ Você está na versão mais recente ($current).")
            is Updater.State.Failed -> Text("⚠️ ${s.message}")
            Updater.State.Idle -> Text("Versão $current")
        }
        if (st !is Updater.State.Downloading) {
            Row {
                OutlinedButton({ Updater.check(ctx, force = true) }) { Text("Procurar atualização") }
            }
        }
        if (!allowed && st !is Updater.State.Ready) {
            Text(
                "Dica: na primeira atualização o Android pede para permitir que este app instale apps.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
