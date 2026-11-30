package com.capsula.app

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow

/** kind: "HEAD" (fone/caixa), "WATCH" (relógio/pulseira) ou "OTHER". level: 0–100, ou -1 se desconhecido. */
data class BtDevice(val address: String, val name: String, val level: Int, val kind: String)

data class BtEvent(val time: Long, val device: BtDevice, val low: Boolean)

/** Acompanha aparelhos Bluetooth conectados e a bateria deles. */
object BtHub {
    val devices = MutableStateFlow<List<BtDevice>>(emptyList())
    val event = MutableStateFlow<BtEvent?>(null)

    // Constantes do Android que não são públicas no SDK, mas são enviadas normalmente.
    private const val ACTION_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"

    private val handler = Handler(Looper.getMainLooper())
    private var registered = false

    fun hasPermission(ctx: Context) = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val dev = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    // Galaxy Buds: começa a ler esquerdo/direito/estojo já, para chegar junto com o aviso
                    if (describe(dev, -1).kind == "HEAD") BudsBattery.onConnected(ctx, dev)
                    // a bateria costuma chegar 1–3 s depois da conexão
                    handler.postDelayed({
                        val d = describe(dev, readLevel(dev))
                        upsert(d)
                        if (d.kind == "HEAD") {
                            emit(d, low = false)
                            Automations.fire(ctx, Trigger.HEAD_ON)
                        }
                    }, 2500)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val was = devices.value.firstOrNull { it.address == dev.address }
                    BudsBattery.onDisconnected(dev.address)
                    devices.value = devices.value.filterNot { it.address == dev.address }
                    if ((was?.kind ?: describe(dev, -1).kind) == "HEAD") Automations.fire(ctx, Trigger.HEAD_OFF)
                }
                ACTION_BATTERY -> {
                    val level = intent.getIntExtra(EXTRA_BATTERY, -1)
                    val old = devices.value.firstOrNull { it.address == dev.address }
                    val d = (old ?: describe(dev, level)).copy(level = level)
                    upsert(d)
                    val before = old?.level ?: -1
                    val crossed = level in 0..20 && (before > 20 || (before > 10 && level <= 10))
                    if (crossed && Prefs.config.value.lowBatteryAlert) emit(d, low = true)
                }
            }
        }
    }

    fun start(ctx: Context) {
        if (!hasPermission(ctx)) return
        if (!registered) {
            val f = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(ACTION_BATTERY)
            }
            try {
                ContextCompat.registerReceiver(ctx.applicationContext, receiver, f, ContextCompat.RECEIVER_EXPORTED)
                registered = true
            } catch (_: Exception) {
            }
        }
        refresh(ctx)
    }

    fun stop(ctx: Context) {
        if (registered) try { ctx.applicationContext.unregisterReceiver(receiver) } catch (_: Exception) {}
        registered = false
    }

    /** Lê os aparelhos de áudio já conectados (ex.: fone conectado antes do app abrir). */
    fun refresh(ctx: Context) {
        if (!hasPermission(ctx)) return
        val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        for (profile in listOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)) {
            try {
                adapter.getProfileProxy(ctx.applicationContext, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        try {
                            proxy.connectedDevices.forEach {
                                val d = describe(it, readLevel(it))
                                upsert(d)
                                if (d.kind == "HEAD") BudsBattery.onConnected(ctx, it)
                            }
                        } catch (_: SecurityException) {
                        }
                        adapter.closeProfileProxy(p, proxy)
                    }
                    override fun onServiceDisconnected(p: Int) {}
                }, profile)
            } catch (_: Exception) {
            }
        }
    }

    private fun emit(d: BtDevice, low: Boolean) {
        if (!Prefs.config.value.showDevices) return
        event.value = BtEvent(System.currentTimeMillis(), d, low)
    }

    private fun upsert(d: BtDevice) {
        val list = devices.value
        devices.value = if (list.any { it.address == d.address }) {
            list.map { if (it.address == d.address) d else it }
        } else list + d
    }

    private fun describe(dev: BluetoothDevice, level: Int): BtDevice {
        val name = try {
            dev.alias ?: dev.name ?: "Bluetooth"
        } catch (_: SecurityException) {
            "Bluetooth"
        }
        val kind = when (dev.bluetoothClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> "HEAD"
            BluetoothClass.Device.Major.WEARABLE -> "WATCH"
            else -> "OTHER"
        }
        return BtDevice(dev.address, name, level, kind)
    }

    /** Mesmo número que aparece nas configurações de Bluetooth do Android. */
    private fun readLevel(dev: BluetoothDevice): Int = try {
        dev.javaClass.getMethod("getBatteryLevel").invoke(dev) as Int
    } catch (_: Throwable) {
        -1
    }
}
