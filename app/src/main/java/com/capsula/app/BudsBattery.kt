package com.capsula.app

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Bateria de cada fone e do estojo nos Galaxy Buds (FE, Buds2, Buds2 Pro, Buds3…).
 *
 * Usa o canal serial próprio da Samsung (RFCOMM), conforme documentado pelo projeto aberto
 * GalaxyBudsClient (github.com/timschneeb/GalaxyBudsClient). A cápsula conecta por poucos
 * segundos, lê a mensagem de status que os fones enviam e desconecta, para não atrapalhar
 * o app Galaxy Wearable.
 *
 * Formato da mensagem: 0xFD | tamanho (2 bytes, little-endian, 10 bits) | id | dados | CRC16 (2) | 0xDD
 * - id 97 (EXTENDED_STATUS_UPDATED): dados[2]=esquerdo, [3]=direito, [6]=posição, [7]=estojo
 * - id 96 (STATUS_UPDATED):          dados[1]=esquerdo, [2]=direito, [5]=posição, [6]=estojo, [7]=carregando
 * - id 97 também traz, em dados[12], o modo de ruído: 0 desligado, 1 cancelamento, 2 ambiente
 * - id 119 (NOISE_CONTROLS_UPDATE):  dados[0]=modo de ruído
 * - id 120 (NOISE_CONTROLS):         enviado pela cápsula para trocar o modo
 * CRC: CRC16-XMODEM do id + dados, enviado com o byte baixo primeiro.
 */
data class BudsLevels(
    val left: Int,
    val right: Int,
    /** -1 quando o estojo não informa (fones fora dele). */
    val case: Int,
    /** 0 desconectado, 1 no ouvido, 2 fora do ouvido, 3 no estojo. */
    val placeLeft: Int,
    val placeRight: Int,
    val time: Long,
    /** Modo de ruído: 0 desligado, 1 cancelamento, 2 ambiente, -1 desconhecido. */
    val noise: Int = -1,
)

object BudsBattery {
    private val SPP_NEW: UUID = UUID.fromString("2e73a4ad-332d-41fc-90e2-16bef06523f2")
    private const val SOM = 0xFD
    private const val EOM = 0xDD
    private const val STATUS = 96
    private const val EXT_STATUS = 97
    private const val NOISE_UPDATE = 119
    private const val NOISE_SET = 120
    private const val MANAGER_INFO = 136
    private const val LOCK_TOUCHPAD = 144
    private const val SET_TOUCHPAD_OPTION = 146
    /** Os fones avisam que o "toque e segure" com a ação personalizada foi usado. */
    private const val TOUCH_OTHER = 147

    const val NOISE_OFF = 0
    const val NOISE_ANC = 1
    const val NOISE_AMBIENT = 2

    fun noiseLabel(mode: Int) = when (mode) {
        NOISE_ANC -> "Cancelamento de ruído"
        NOISE_AMBIENT -> "Som ambiente"
        else -> "Controle de ruído desligado"
    }

    /** Endereço Bluetooth → níveis. */
    val levels = MutableStateFlow<Map<String, BudsLevels>>(emptyMap())
    /** Resultado da última comunicação com os fones (aparece no quadro de Status). */
    val status = MutableStateFlow("Ainda não conectou aos fones")

    private fun setStatus(msg: String) {
        val t = java.text.SimpleDateFormat("HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date())
        handler.post { status.value = "$t — $msg" }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val busy = HashSet<String>()
    private val lastFetch = HashMap<String, Long>()
    private val periodic = HashMap<String, Runnable>()

    /** O aparelho anuncia o canal serial novo da Samsung? */
    fun isGalaxyBuds(dev: BluetoothDevice): Boolean = try {
        dev.uuids?.any { it.uuid == SPP_NEW } == true ||
            (dev.name ?: "").contains("Buds", ignoreCase = true)
    } catch (_: SecurityException) {
        false
    }

    /** Chamado quando os fones conectam: lê agora e a cada 10 minutos (só com a tela ligada). */
    fun onConnected(ctx: Context, dev: BluetoothDevice) {
        if (!isGalaxyBuds(dev)) return
        // perfil de toques do app aberto agora (depois da primeira leitura)
        handler.postDelayed({ TouchProfiles.onBudsConnected(ctx) }, 5000)
        if (!Prefs.config.value.budsDetail) return
        val addr = dev.address
        fetch(ctx, addr, delayMs = 1500)
        periodic[addr]?.let { handler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                // com a tela apagada ninguém está olhando: não abre o canal Bluetooth à toa
                if (Sys.screenOn.value) fetch(ctx, addr)
                handler.postDelayed(this, 10 * 60_000L)
            }
        }
        periodic[addr] = r
        handler.postDelayed(r, 10 * 60_000L)
    }

    fun onDisconnected(addr: String) {
        stopListening()
        TouchProfiles.onBudsDisconnected()
        periodic.remove(addr)?.let { handler.removeCallbacks(it) }
        levels.value = levels.value - addr
    }

    /** Atualiza todos os Buds conectados (ex.: ao abrir o painel), no máximo 1 vez por minuto. */
    fun refreshAll(ctx: Context) {
        if (!Prefs.config.value.budsDetail) return
        BtHub.devices.value.filter { it.kind == "HEAD" }.forEach { d ->
            if (SystemClock.elapsedRealtime() - (lastFetch[d.address] ?: 0L) > 60_000) fetch(ctx, d.address)
        }
    }

    fun fetch(ctx: Context, addr: String, delayMs: Long = 0) {
        if (!BtHub.hasPermission(ctx)) return
        // com o canal aberto pela escuta, os fones já mandam o status sozinhos
        if (listenSocket != null && listenAddr == addr) return
        synchronized(busy) {
            if (addr in busy) return
            busy += addr
        }
        lastFetch[addr] = SystemClock.elapsedRealtime()
        val app = ctx.applicationContext
        thread(name = "buds-battery") {
            try {
                if (delayMs > 0) Thread.sleep(delayMs)
                val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return@thread
                val dev = adapter.getRemoteDevice(addr)
                if (!isGalaxyBuds(dev)) return@thread
                setStatus("Conectando aos fones…")
                val lv = read(dev)
                if (lv != null) {
                    handler.post {
                        // a mensagem curta de status não traz o modo de ruído: mantém o que já se sabia
                        val old = levels.value[addr]
                        val merged = if (lv.noise < 0 && old != null) lv.copy(noise = old.noise) else lv
                        levels.value = levels.value + (addr to merged)
                    }
                    setStatus("OK: E ${lv.left}% · D ${lv.right}%" + if (lv.case >= 0) " · estojo ${lv.case}%" else "")
                } else {
                    setStatus("Conectou, mas os fones não enviaram o status")
                }
            } catch (e: Throwable) {
                // sem acesso ao canal (ex.: ocupado pelo Galaxy Wearable): fica só o número único
                setStatus("Não conectou (${e.javaClass.simpleName}: ${e.message ?: "sem detalhes"}). O Galaxy Wearable pode estar usando o canal.")
            } finally {
                synchronized(busy) { busy -= addr }
            }
        }
    }

    /** Endereço dos Galaxy Buds conectados (o primeiro), ou null. */
    fun currentAddress(): String? =
        levels.value.keys.firstOrNull { it != "teste" }
            ?: BtHub.devices.value.firstOrNull { it.kind == "HEAD" && it.name.contains("Buds", ignoreCase = true) }?.address
            ?: BtHub.devices.value.firstOrNull { it.kind == "HEAD" }?.address

    /** Há Galaxy Buds conectados? (pelo nome, sem depender da leitura do canal) */
    fun budsConnected(): Boolean =
        BtHub.devices.value.any { it.kind == "HEAD" && it.name.contains("Buds", ignoreCase = true) }

    /** Troca o modo de ruído. Atualiza a tela na hora e confirma pelo canal da Samsung. */
    fun setNoise(ctx: Context, mode: Int) {
        val addr = currentAddress() ?: return
        val cur = levels.value[addr] ?: BudsLevels(-1, -1, -1, 0, 0, System.currentTimeMillis())
        levels.value = levels.value + (addr to cur.copy(noise = mode))
        send(ctx, addr, listOf(frame(NOISE_SET, byteArrayOf(mode.toByte()))), "Modo de ruído enviado: ${noiseLabel(mode)}", "trocar o modo de ruído")
    }

    /**
     * Configura os toques dos fones: ação do "toque e segure" nos dois lados
     * (1 assistente, 2 ruído, 3 volume, 4 Spotify) e se os toques ficam ligados.
     */
    fun setTouch(ctx: Context, left: Int, right: Int, touchesOn: Boolean, onDone: (Boolean) -> Unit = {}) {
        val addr = currentAddress() ?: return onDone(false)
        val on: Byte = if (touchesOn) 1 else 0
        send(
            ctx, addr,
            listOf(
                // [ligado, toque, duplo, triplo, segurar, duplo na ligação, segurar na ligação]
                frame(LOCK_TOUCHPAD, byteArrayOf(on, 1, 1, 1, 1, 1, 1)),
                frame(SET_TOUCHPAD_OPTION, byteArrayOf(left.toByte(), right.toByte())),
            ),
            "Toques enviados (segurar=$left/$right, ligados=$touchesOn)", null, onDone,
        )
    }

    // ---------- escuta contínua (para a ação personalizada do toque e segure) ----------

    @Volatile private var listenSocket: android.bluetooth.BluetoothSocket? = null
    @Volatile private var listenAddr: String? = null
    @Volatile private var listenWanted = false
    private var onHold: (() -> Unit)? = null

    val listening get() = listenSocket != null

    /**
     * Mantém o canal com os fones aberto para receber o aviso do "toque e segure" personalizado.
     * Só fica aberto enquanto um app com essa ação está na tela. Enquanto isso, as leituras de
     * bateria e os comandos passam por este mesmo canal.
     */
    fun startListening(ctx: Context, hold: () -> Unit) {
        onHold = hold
        if (listenWanted) return
        val addr = currentAddress() ?: return
        listenWanted = true
        val app = ctx.applicationContext
        thread(name = "buds-listen") {
            var fails = 0
            while (listenWanted && fails < 4) {
                var tries = 0
                while (synchronized(busy) { addr in busy } && tries++ < 40) Thread.sleep(250)
                synchronized(busy) { busy += addr }
                try {
                    val dev = app.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(addr) ?: break
                    val socket = open(dev)
                    listenSocket = socket
                    listenAddr = addr
                    synchronized(busy) { busy -= addr }
                    socket.outputStream.write(frame(MANAGER_INFO, byteArrayOf(1, 1, Build.VERSION.SDK_INT.coerceAtMost(127).toByte())))
                    socket.outputStream.flush()
                    setStatus("Ouvindo o toque e segure dos fones")
                    fails = 0
                    val buf = ArrayList<Int>()
                    val chunk = ByteArray(512)
                    while (listenWanted) {
                        val n = socket.inputStream.read(chunk)
                        if (n <= 0) break
                        for (i in 0 until n) buf += chunk[i].toInt() and 0xFF
                        handleFrames(addr, buf)
                    }
                } catch (_: Throwable) {
                    fails++
                } finally {
                    synchronized(busy) { busy -= addr }
                    try { listenSocket?.close() } catch (_: Exception) {}
                    listenSocket = null
                    listenAddr = null
                }
                if (listenWanted) Thread.sleep(1500L * fails)
            }
            listenWanted = false
        }
    }

    fun stopListening() {
        listenWanted = false
        try { listenSocket?.close() } catch (_: Exception) {}
    }

    /** Trata as mensagens que chegam pelo canal aberto (toque, bateria, modo de ruído). */
    private fun handleFrames(addr: String, buf: MutableList<Int>) {
        while (true) {
            val start = buf.indexOf(SOM)
            if (start < 0) { buf.clear(); return }
            if (start > 0) repeat(start) { buf.removeAt(0) }
            if (buf.size < 4) return
            val size = (buf[1] or (buf[2] shl 8)) and 0x3FF
            val total = 1 + 2 + size + 1
            if (size < 3 || size > 1000) { buf.removeAt(0); continue }
            if (buf.size < total) return
            if (buf[total - 1] != EOM) { buf.removeAt(0); continue }
            val id = buf[3]
            val payload = buf.subList(4, 4 + size - 3).toList()
            repeat(total) { buf.removeAt(0) }
            when {
                id == TOUCH_OTHER -> handler.post { onHold?.invoke() }
                id == NOISE_UPDATE && payload.isNotEmpty() -> handler.post {
                    levels.value[addr]?.let { levels.value = levels.value + (addr to it.copy(noise = payload[0])) }
                }
                id == EXT_STATUS && payload.size >= 8 -> levelsOf(payload[2], payload[3], payload[6], payload[7])?.let { lv ->
                    handler.post {
                        val old = levels.value[addr]
                        val n = if (payload.size >= 13 && payload[12] in 0..3) payload[12] else old?.noise ?: -1
                        levels.value = levels.value + (addr to lv.copy(noise = n))
                    }
                }
                id == STATUS && payload.size >= 7 -> levelsOf(payload[1], payload[2], payload[5], payload[6])?.let { lv ->
                    handler.post {
                        val old = levels.value[addr]
                        levels.value = levels.value + (addr to lv.copy(noise = old?.noise ?: -1))
                    }
                }
            }
        }
    }

    /** Abre o canal com os fones, envia os comandos e solta (uma conexão por vez). */
    private fun send(ctx: Context, addr: String, frames: List<ByteArray>, okMsg: String, failWhat: String?, onDone: (Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        val open = listenSocket
        if (open != null && listenAddr == addr) {
            // o canal já está aberto (escuta do toque e segure): envia por ele
            thread(name = "buds-cmd") {
                val ok = try {
                    synchronized(open) { frames.forEach { open.outputStream.write(it); open.outputStream.flush(); Thread.sleep(150) } }
                    setStatus(okMsg)
                    true
                } catch (_: Throwable) {
                    false
                }
                handler.post { onDone(ok) }
            }
            return
        }
        thread(name = "buds-cmd") {
            // espera uma leitura em andamento terminar (o canal aceita uma conexão por vez)
            var tries = 0
            while (synchronized(busy) { addr in busy } && tries++ < 40) Thread.sleep(250)
            synchronized(busy) { busy += addr }
            var ok = false
            try {
                val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter ?: return@thread
                val dev = adapter.getRemoteDevice(addr)
                val socket = open(dev)
                val watchdog = Runnable { try { socket.close() } catch (_: Exception) {} }
                handler.postDelayed(watchdog, 8000)
                try {
                    frames.forEach {
                        socket.outputStream.write(it)
                        socket.outputStream.flush()
                        Thread.sleep(150)
                    }
                    Thread.sleep(500) // dá tempo de os fones aplicarem antes de soltar o canal
                } finally {
                    handler.removeCallbacks(watchdog)
                    try { socket.close() } catch (_: Exception) {}
                }
                ok = true
                setStatus(okMsg)
            } catch (e: Throwable) {
                setStatus("Falhou ao enviar comando (${e.javaClass.simpleName})")
                if (failWhat != null) {
                    handler.post { Sys.post("INFO", "Não consegui falar com os fones", "Feche o Galaxy Wearable e tente de novo") }
                }
            } finally {
                synchronized(busy) { busy -= addr }
                val r = ok
                handler.post { onDone(r) }
            }
        }
    }

    /** Próximo modo do ciclo: desligado → cancelamento → ambiente → desligado. */
    fun cycleNoise(ctx: Context) {
        val addr = currentAddress() ?: run {
            Sys.post("INFO", "Galaxy Buds não conectados")
            return
        }
        val cur = levels.value[addr]?.noise ?: -1
        val next = when (cur) {
            NOISE_OFF -> NOISE_ANC
            NOISE_ANC -> NOISE_AMBIENT
            else -> NOISE_OFF
        }
        setNoise(ctx, next)
        Sys.post(if (next == NOISE_OFF) "NOISE_OFF" else if (next == NOISE_ANC) "ANC" else "AMBIENT", noiseLabel(next))
    }

    fun frame(id: Int, payload: ByteArray): ByteArray {
        val size = payload.size + 3 // id + dados + CRC
        val body = byteArrayOf(id.toByte()) + payload
        val crc = crc16(body)
        return byteArrayOf(SOM.toByte(), (size and 0xFF).toByte(), ((size shr 8) and 0x03).toByte()) +
            body + byteArrayOf((crc and 0xFF).toByte(), ((crc shr 8) and 0xFF).toByte(), EOM.toByte())
    }

    /** CRC16-XMODEM (polinômio 0x1021, início 0). */
    fun crc16(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1
                crc = crc and 0xFFFF
            }
        }
        return crc
    }

    /** Abre o canal: primeiro do jeito normal, depois sem criptografia extra (alguns aparelhos exigem). */
    private fun open(dev: BluetoothDevice): android.bluetooth.BluetoothSocket {
        try {
            val s = dev.createRfcommSocketToServiceRecord(SPP_NEW)
            try {
                s.connect()
                return s
            } catch (e: Exception) {
                try { s.close() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
        }
        val s2 = dev.createInsecureRfcommSocketToServiceRecord(SPP_NEW)
        s2.connect()
        return s2
    }

    private fun read(dev: BluetoothDevice): BudsLevels? {
        val socket = open(dev)
        // garante que a conexão nunca fique presa
        val watchdog = Runnable { try { socket.close() } catch (_: Exception) {} }
        handler.postDelayed(watchdog, 9000)
        try {
            val input = socket.inputStream
            // apresentação do app gerenciador (o Galaxy Wearable envia o mesmo): [1, tipo Samsung, versão do Android]
            try {
                socket.outputStream.write(frame(MANAGER_INFO, byteArrayOf(1, 1, Build.VERSION.SDK_INT.coerceAtMost(127).toByte())))
                socket.outputStream.flush()
            } catch (_: Exception) {
            }
            val buf = ArrayList<Int>()
            val chunk = ByteArray(512)
            val until = SystemClock.elapsedRealtime() + 6000
            var best: BudsLevels? = null
            while (SystemClock.elapsedRealtime() < until) {
                val n = try {
                    input.read(chunk)
                } catch (_: java.io.IOException) {
                    -1 // tempo esgotado: conectou, mas os fones não responderam
                }
                if (n <= 0) break
                for (i in 0 until n) buf += chunk[i].toInt() and 0xFF
                val found = parse(buf)
                if (found != null) {
                    best = found
                    break
                }
            }
            return best
        } finally {
            handler.removeCallbacks(watchdog)
            try { socket.close() } catch (_: Exception) {}
        }
    }

    /** Procura uma mensagem de status completa no buffer. Remove do buffer o que já foi lido. */
    fun parse(buf: MutableList<Int>): BudsLevels? {
        var i = 0
        while (i < buf.size) {
            if (buf[i] != SOM) { i++; continue }
            if (i + 3 >= buf.size) break
            val header = buf[i + 1] or (buf[i + 2] shl 8)
            val size = header and 0x3FF            // id + dados + CRC
            val total = 1 + 2 + size + 1
            if (size < 3 || size > 1000) { i++; continue }
            if (i + total > buf.size) break        // mensagem ainda incompleta
            if (buf[i + total - 1] != EOM) { i++; continue }
            val id = buf[i + 3]
            val payload = buf.subList(i + 4, i + 4 + size - 3).toList()
            val lv = when {
                id == EXT_STATUS && payload.size >= 8 -> levelsOf(payload[2], payload[3], payload[6], payload[7])
                    ?.copy(noise = if (payload.size >= 13 && payload[12] in 0..3) payload[12] else -1)
                id == STATUS && payload.size >= 7 -> levelsOf(payload[1], payload[2], payload[5], payload[6])
                else -> null
            }
            if (id == NOISE_UPDATE && payload.isNotEmpty()) {
                val mode = payload[0]
                handler.post {
                    val m = levels.value.mapValues { (_, v) -> v.copy(noise = mode) }
                    levels.value = m
                }
            }
            i += total
            if (lv != null) {
                repeat(i) { buf.removeAt(0) }
                return lv
            }
        }
        if (i > 0) repeat(minOf(i, buf.size)) { buf.removeAt(0) }
        return null
    }

    private fun levelsOf(l: Int, r: Int, placement: Int, case: Int): BudsLevels? {
        if (l > 100 || r > 100) return null
        val pl = (placement shr 4) and 0x0F
        val pr = placement and 0x0F
        val anyInCase = pl == 3 || pr == 3
        return BudsLevels(
            left = if (pl == 0 && l == 0) -1 else l,
            right = if (pr == 0 && r == 0) -1 else r,
            case = if (case in 1..100 || (anyInCase && case == 0)) case else -1,
            placeLeft = pl,
            placeRight = pr,
            time = System.currentTimeMillis(),
        )
    }
}
