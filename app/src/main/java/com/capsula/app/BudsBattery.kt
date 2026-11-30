package com.capsula.app

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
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
)

object BudsBattery {
    private val SPP_NEW: UUID = UUID.fromString("2e73a4ad-332d-41fc-90e2-16bef06523f2")
    private const val SOM = 0xFD
    private const val EOM = 0xDD
    private const val STATUS = 96
    private const val EXT_STATUS = 97

    /** Endereço Bluetooth → níveis. */
    val levels = MutableStateFlow<Map<String, BudsLevels>>(emptyMap())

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

    /** Chamado quando os fones conectam: lê agora e a cada 10 minutos. */
    fun onConnected(ctx: Context, dev: BluetoothDevice) {
        if (!Prefs.config.value.budsDetail || !isGalaxyBuds(dev)) return
        val addr = dev.address
        fetch(ctx, addr, delayMs = 1500)
        periodic[addr]?.let { handler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                fetch(ctx, addr)
                handler.postDelayed(this, 10 * 60_000L)
            }
        }
        periodic[addr] = r
        handler.postDelayed(r, 10 * 60_000L)
    }

    fun onDisconnected(addr: String) {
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
                read(dev)?.let { lv -> handler.post { levels.value = levels.value + (addr to lv) } }
            } catch (_: Throwable) {
                // sem acesso ao canal (ex.: ocupado pelo Galaxy Wearable): fica só o número único
            } finally {
                synchronized(busy) { busy -= addr }
            }
        }
    }

    private fun read(dev: BluetoothDevice): BudsLevels? {
        val socket = dev.createRfcommSocketToServiceRecord(SPP_NEW)
        // garante que a conexão nunca fique presa
        val watchdog = Runnable { try { socket.close() } catch (_: Exception) {} }
        handler.postDelayed(watchdog, 9000)
        try {
            socket.connect()
            val input = socket.inputStream
            val buf = ArrayList<Int>()
            val chunk = ByteArray(512)
            val until = SystemClock.elapsedRealtime() + 6000
            var best: BudsLevels? = null
            while (SystemClock.elapsedRealtime() < until) {
                val n = input.read(chunk)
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
                id == STATUS && payload.size >= 7 -> levelsOf(payload[1], payload[2], payload[5], payload[6])
                else -> null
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
