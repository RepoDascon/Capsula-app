package com.capsula.app

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Controle da música pelo PC (dock flutuante do Windows), só na rede Wi-Fi de casa.
 *
 * - Descoberta: o PC manda "CAPSULA_DISCOVER" por broadcast UDP na porta [DISCOVERY_PORT];
 *   a Cápsula responde "CAPSULA|<nome do celular>|<porta>".
 * - HTTP simples na porta [PORT], sempre com ?k=<código de pareamento>:
 *   /state?v=N  estado atual (espera até 20 s por uma mudança se N já é a versão atual)
 *   /art        capa em JPEG
 *   /cmd?c=toggle|next|prev|seek|vol|mute|volup|voldown|torch|torchLevel|noise|bright|lock|shot|scrollNext|scrollPrev|scrollTap[&ms= ou &v=]
 * Nada sai da rede local; sem o código certo, nada é respondido.
 */
object PcLink {
    const val PORT = 47810
    const val DISCOVERY_PORT = 47811

    /** Último contato do PC (para mostrar "conectado" nos ajustes). */
    val lastSeen = MutableStateFlow(0L)

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var pool = Executors.newFixedThreadPool(6)
    private var app: Context? = null
    @Volatile private var running = false

    // estado servido (protegido por lock)
    private val lock = Object()
    private var version = 1L
    private var stateJson = "{}"
    private var artJpeg: ByteArray? = null
    private var artVersion = 0L
    private var lastArt: Bitmap? = null

    fun newCode(): String = (100000..999999).random().toString()

    /** Liga ou desliga conforme os ajustes (chamado pela cápsula). */
    fun update(ctx: Context) {
        val c = Prefs.config.value
        if (c.pcLink && c.pcCode.isNotBlank()) start(ctx) else stop()
    }

    private fun start(ctx: Context) {
        if (running) return
        running = true
        app = ctx.applicationContext
        if ((pool as java.util.concurrent.ThreadPoolExecutor).isShutdown) pool = Executors.newFixedThreadPool(6)
        // acompanha a música
        scope.launch { MediaHub.info.collectLatest { publish(it) } }
        // controles do painel (lanterna, fones) também atualizam o PC
        scope.launch { Torch.on.collect { republishSoon() } }
        scope.launch { Torch.level.collect { republishSoon() } }
        scope.launch { BudsBattery.levels.collect { republishSoon() } }
        scope.launch { MediaHub.queueVersion.collect { republishSoon() } }
        try {
            ctx.contentResolver.registerContentObserver(
                android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), false, brightObserver,
            )
        } catch (_: Exception) {
        }
        // volume mudou (botões, outro app): avisa o PC
        try {
            androidx.core.content.ContextCompat.registerReceiver(
                ctx.applicationContext, volumeReceiver,
                android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (_: Exception) {
        }
        thread(name = "pc-http") { serveHttp() }
        thread(name = "pc-udp") { serveDiscovery() }
    }

    fun stop() {
        if (!running) return
        running = false
        scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }
        try { app?.unregisterReceiver(volumeReceiver) } catch (_: Exception) {}
        try { app?.contentResolver?.unregisterContentObserver(brightObserver) } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        try { udp?.close() } catch (_: Exception) {}
        server = null
        udp = null
        synchronized(lock) { (lock as Object).notifyAll() }
    }

    /** Endereço do celular na rede Wi-Fi (para digitar no PC, se a busca automática falhar). */
    fun localAddress(ctx: Context): String? = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val net = cm.activeNetwork
        val caps = cm.getNetworkCapabilities(net)
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) null
        else cm.getLinkProperties(net)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress
    } catch (_: Exception) {
        null
    }

    // ---------- estado ----------

    private val volumeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: android.content.Intent?) {
            if (i?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) != AudioManager.STREAM_MUSIC) return
            handler.removeCallbacks(republish)
            handler.postDelayed(republish, 150)
        }
    }
    private val republish = Runnable { publish(MediaHub.info.value) }

    /** Algo fora daqui mudou: manda o estado de novo. */
    fun changed() {
        if (running) handler.post { republishSoon() }
    }

    private fun republishSoon() {
        handler.removeCallbacks(republish)
        handler.postDelayed(republish, 150)
    }

    private val brightObserver = object : android.database.ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = republishSoon()
    }

    private fun publish(m: MediaInfo?) {
        val ctx = app
        val artChanged = m?.art !== lastArt
        if (artChanged) {
            lastArt = m?.art
            val jpeg = m?.art?.let { bmp ->
                try {
                    val big = maxOf(bmp.width, bmp.height)
                    val scaled = if (big > 300) Bitmap.createScaledBitmap(bmp, bmp.width * 300 / big, bmp.height * 300 / big, true) else bmp
                    ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                } catch (_: Exception) {
                    null
                }
            }
            synchronized(lock) {
                artJpeg = jpeg
                artVersion++
            }
        }
        val o = JSONObject()
        if (m != null) {
            o.put("title", m.title)
            o.put("artist", m.artist)
            o.put("app", ctx?.let { AppInfo.load(it, m.pkg).second } ?: m.pkg)
            o.put("playing", m.playing)
            o.put("pos", MediaHub.position())
            o.put("dur", m.duration)
        }
        o.put("has", m != null)
        // fila: o PC busca a lista em /queue quando "qv" muda
        o.put("qv", MediaHub.queueVersion.value * 1000 + (m?.title?.hashCode()?.toLong()?.and(0x3FF) ?: 0))
        o.put("queue", if (m != null) MediaHub.upcoming(1).size else 0)
        try {
            val am = ctx?.getSystemService(AudioManager::class.java)
            if (am != null) {
                o.put("vol", am.getStreamVolume(AudioManager.STREAM_MUSIC))
                o.put("volMax", am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            }
        } catch (_: Exception) {
        }
        o.put("device", Build.MODEL)
        // controles do painel da Cápsula
        o.put("torch", Torch.on.value)
        o.put("torchLevel", Torch.level.value)
        o.put("torchMax", Torch.maxLevel.value)
        val budsAddr = BudsBattery.currentAddress()
        o.put("noise", budsAddr?.let { BudsBattery.levels.value[it]?.noise } ?: if (BudsBattery.budsConnected()) -2 else -1)
        o.put("bright", try {
            if (ctx != null && android.provider.Settings.System.canWrite(ctx))
                android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
            else -1
        } catch (_: Exception) {
            -1
        })
        o.put("canShot", CapsuleService.instance != null)
        o.put("canLock", ctx != null && ScreenLock.available(ctx))
        // rolar vídeos precisa da Acessibilidade (para deslizar a tela)
        o.put("canScroll", CapsuleService.instance != null)
        synchronized(lock) {
            o.put("art", if (artJpeg != null) artVersion else 0)
            version++
            o.put("v", version)
            stateJson = o.toString()
            (lock as Object).notifyAll()
        }
    }

    // ---------- descoberta ----------

    private fun serveDiscovery() {
        try {
            val s = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(DISCOVERY_PORT))
            }
            udp = s
            val buf = ByteArray(256)
            while (running) {
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                val msg = String(p.data, 0, p.length)
                if (msg.startsWith("CAPSULA_DISCOVER")) {
                    val reply = "CAPSULA|${Build.MODEL}|$PORT".toByteArray()
                    s.send(DatagramPacket(reply, reply.size, p.address, p.port))
                }
            }
        } catch (_: Exception) {
        }
    }

    // ---------- HTTP ----------

    private fun serveHttp() {
        try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(PORT))
            server = ss
            while (running) {
                val sock = ss.accept()
                try {
                    pool.execute { handle(sock) }
                } catch (_: Exception) {
                    try { sock.close() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
            if (sb.length > 4096) return null
        }
    }

    private fun handle(sock: Socket) {
        sock.use { s ->
            try {
                s.soTimeout = 30_000
                val input = s.getInputStream()
                val out = s.getOutputStream()
                val line = readLine(input) ?: return
                // descarta os cabeçalhos
                while (true) {
                    val h = readLine(input) ?: break
                    if (h.isEmpty()) break
                }
                val parts = line.split(" ")
                if (parts.size < 2) return
                val path = parts[1].substringBefore('?')
                val query = parts[1].substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
                    URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
                }
                val code = Prefs.config.value.pcCode
                if (code.isBlank() || query["k"] != code) {
                    respond(out, 403, "text/plain", "codigo invalido".toByteArray())
                    return
                }
                lastSeen.value = System.currentTimeMillis()
                when (path) {
                    "/hello" -> respond(out, 200, "application/json", """{"ok":true,"device":"${Build.MODEL}"}""".toByteArray())
                    "/state" -> {
                        val want = query["v"]?.toLongOrNull() ?: -1
                        val json = synchronized(lock) {
                            val until = SystemClock.elapsedRealtime() + 20_000
                            while (running && want == version) {
                                val left = until - SystemClock.elapsedRealtime()
                                if (left <= 0) break
                                (lock as Object).wait(left)
                            }
                            stateJson
                        }
                        respond(out, 200, "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
                    }
                    "/art" -> {
                        val jpg = synchronized(lock) { artJpeg }
                        if (jpg == null) respond(out, 404, "text/plain", ByteArray(0))
                        else respond(out, 200, "image/jpeg", jpg)
                    }
                    "/queue" -> {
                        val arr = org.json.JSONArray()
                        val items = java.util.concurrent.FutureTask { MediaHub.upcoming() }.also { handler.post(it) }
                            .let { try { it.get(2, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) { emptyList() } }
                        items.forEach { (id, t, a) -> arr.put(JSONObject().put("id", id).put("title", t).put("artist", a)) }
                        respond(out, 200, "application/json; charset=utf-8", arr.toString().toByteArray(Charsets.UTF_8))
                    }
                    "/cmd" -> {
                        val c = query["c"].orEmpty()
                        val ms = query["ms"]?.toLongOrNull() ?: query["v"]?.toLongOrNull()
                        handler.post { command(c, ms) }
                        respond(out, 200, "application/json", """{"ok":true}""".toByteArray())
                    }
                    else -> respond(out, 404, "text/plain", ByteArray(0))
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun command(c: String, ms: Long?) {
        val ctx = app ?: return
        when (c) {
            "toggle" -> MediaHub.playPause()
            "next" -> MediaHub.next()
            "prev" -> MediaHub.prev()
            "seek" -> if (ms != null) MediaHub.seekTo(ms)
            "vol" -> try {
                val am = ctx.getSystemService(AudioManager::class.java)
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, (ms ?: 0).toInt().coerceIn(0, max), 0)
            } catch (_: Exception) {
            }
            "torch" -> CapsuleHost.instance?.run(Action.FLASHLIGHT, "")
            "torchLevel" -> if (ms != null) Torch.setLevel(ctx, ms.toInt())
            "noise" -> if (ms != null) BudsBattery.setNoise(ctx, ms.toInt())
            "bright" -> try {
                val cr = ctx.contentResolver
                android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, (ms ?: 128).toInt().coerceIn(1, 255))
            } catch (_: Exception) {
            }
            "lock" -> ScreenLock.lock(ctx)
            "shot" -> CapsuleHost.instance?.run(Action.SCREENSHOT, "")
            "queue" -> if (ms != null) MediaHub.skipToQueue(ms)
            "like" -> ScrollControl.doubleTap(CapsuleService.instance, "like")
            "seekFwd" -> ScrollControl.doubleTap(CapsuleService.instance, "fwd")
            "seekBack" -> ScrollControl.doubleTap(CapsuleService.instance, "back")
            "navBack", "navHome", "navRecents", "navNotifs", "navQuick" -> CapsuleService.instance?.performGlobalAction(
                when (c) {
                    "navBack" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                    "navHome" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                    "navRecents" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
                    "navNotifs" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                    else -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                }
            )
            "scrollNext" -> ScrollControl.gesture(CapsuleService.instance, up = true)
            "scrollPrev" -> ScrollControl.gesture(CapsuleService.instance, up = false)
            "scrollTap" -> ScrollControl.gesture(CapsuleService.instance, up = null)
            "mute" -> try {
                ctx.getSystemService(AudioManager::class.java)
                    .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0)
            } catch (_: Exception) {
            }
            "volup", "voldown" -> try {
                ctx.getSystemService(AudioManager::class.java).adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    if (c == "volup") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI,
                )
            } catch (_: Exception) {
            }
        }
        // a posição muda ao pular/buscar e o volume ao ajustar: manda o estado de novo
        handler.removeCallbacks(republish)
        handler.postDelayed(republish, if (c.startsWith("vol") || c == "mute") 150 else 700)
    }

    private fun respond(out: OutputStream, code: Int, type: String, body: ByteArray, extra: String? = null) {
        val status = when (code) { 200 -> "OK"; 204 -> "No Content"; 403 -> "Forbidden"; else -> "Not Found" }
        val head = "HTTP/1.1 $code $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            (if (extra != null) "$extra\r\n" else "") +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray())
        out.write(body)
        out.flush()
    }
}
