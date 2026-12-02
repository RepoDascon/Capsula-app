package com.capsula.alwayson

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Atualização dentro do app: confere a última versão publicada no GitHub, baixa o APK
 * e abre a instalação do Android (que mantém as configurações, pois a assinatura é a mesma).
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
        data object Installing : State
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

    /** Confere se há versão nova (no máximo a cada 30 min, a menos que [force]). */
    fun check(ctx: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val s = state.value
        if (s is State.Checking || s is State.Downloading || s is State.Installing) return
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

    /** Baixa e abre a instalação. */
    fun install(ctx: Context, r: Release) {
        val app = ctx.applicationContext
        set(State.Downloading(0f))
        thread(name = "update-download") {
            try {
                val dir = File(app.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val file = File(dir, "update.apk")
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
                set(State.Installing)
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("update", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val pi = PendingIntent.getBroadcast(
                        app, id, Intent(app, InstallReceiver::class.java),
                        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    session.commit(pi.intentSender)
                }
            } catch (e: Exception) {
                set(State.Failed("Falhou ao baixar: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    fun onInstallResult(ok: Boolean, message: String?) {
        set(if (ok) State.UpToDate else State.Failed(message ?: "Instalação cancelada"))
    }
}

/** Recebe o resultado da instalação e abre a confirmação do Android quando ela é pedida. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    try {
                        context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) {
                        Updater.onInstallResult(false, "Não consegui abrir a instalação")
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.onInstallResult(true, null)
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Updater.onInstallResult(false, "Instalação não concluída" + (msg?.let { ": $it" } ?: ""))
                Toast.makeText(context, "Atualização não instalada", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/** Cartão de atualização para a tela de configurações. */
@Composable
fun UpdateCardContent() {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    LaunchedEffect(Unit) { Updater.check(ctx) }
    val current = Updater.currentVersion(ctx)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val s = st) {
            is Updater.State.Available -> {
                Text("Nova versão disponível: ${s.release.version} (você tem a $current)")
                Button({ Updater.install(ctx, s.release) }, Modifier.fillMaxWidth()) { Text("Atualizar agora") }
                Text(
                    "Na primeira vez o Android pede para permitir que este app instale atualizações.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            is Updater.State.Downloading -> {
                Text("Baixando… ${(s.progress * 100).toInt()}%")
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth().height(6.dp))
            }
            Updater.State.Installing -> Text("Abrindo a instalação…")
            Updater.State.Checking -> Text("Procurando atualização…")
            Updater.State.UpToDate -> Text("✅ Você está na versão mais recente ($current).")
            is Updater.State.Failed -> Text("⚠️ ${s.message}")
            Updater.State.Idle -> Text("Versão $current")
        }
        if (st !is Updater.State.Downloading && st !is Updater.State.Installing) {
            Row {
                OutlinedButton({ Updater.check(ctx, force = true) }) { Text("Procurar atualização") }
            }
        }
    }
}
