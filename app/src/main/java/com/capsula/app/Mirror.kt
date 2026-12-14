package com.capsula.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.view.WindowManager
import java.io.ByteArrayOutputStream

/**
 * Espelhar a tela do celular na dock do PC (só ver). O Android pede confirmação no celular
 * a cada vez e mostra o aviso de tela sendo compartilhada. Para sozinho se o PC parar de pedir.
 * Apps que protegem a tela (bancos, por exemplo) aparecem pretos.
 */
object Mirror {
    /** pending = esperando a confirmação no celular. */
    @Volatile var running = false
    @Volatile var pending = false
    private val lock = Object()
    private var frame: ByteArray? = null
    private var frameNo = 0L
    @Volatile var lastRequest = 0L

    fun start(ctx: Context) {
        lastRequest = SystemClock.elapsedRealtime()
        if (running || pending) return
        pending = true
        try {
            ctx.startActivity(
                Intent(ctx, MirrorPermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        } catch (_: Exception) {
            pending = false
        }
    }

    fun stop(ctx: Context) {
        pending = false
        if (running) ctx.stopService(Intent(ctx, MirrorService::class.java))
    }

    internal fun publish(jpeg: ByteArray) {
        synchronized(lock) {
            frame = jpeg
            frameNo++
            (lock as Object).notifyAll()
        }
    }

    internal fun ended() {
        running = false
        pending = false
        PcLink.changed()
        synchronized(lock) {
            frame = null
            (lock as Object).notifyAll()
        }
    }

    /** Espera um quadro mais novo que [after] (até 3 s). */
    fun next(after: Long): Pair<Long, ByteArray>? {
        lastRequest = SystemClock.elapsedRealtime()
        synchronized(lock) {
            val until = SystemClock.elapsedRealtime() + 3000
            while (frameNo <= after && (running || pending)) {
                val left = until - SystemClock.elapsedRealtime()
                if (left <= 0) break
                (lock as Object).wait(left)
            }
            val f = frame ?: return null
            return if (frameNo > after) frameNo to f else null
        }
    }
}

/** Tela invisível que só mostra a confirmação do Android para compartilhar a tela. */
class MirrorPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(MediaProjectionManager::class.java)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), 1)
        } catch (_: Exception) {
            Mirror.pending = false
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && data != null) {
            val i = Intent(this, MirrorService::class.java).putExtra("code", resultCode).putExtra("data", data)
            startForegroundService(i)
        } else {
            Mirror.pending = false
            PcLink.changed()
        }
        finish()
    }
}

class MirrorService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var bg: Handler? = null
    private var w = 0
    private var h = 0
    private var lastFrame = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra("code", 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra("data")
        if (data == null || projection != null) return START_NOT_STICKY
        startForegroundCompat()
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val p = mpm.getMediaProjection(code, data) ?: run { stopSelf(); return START_NOT_STICKY }
            projection = p
            thread = HandlerThread("mirror").also { it.start() }
            bg = Handler(thread!!.looper)
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopSelf()
                }
            }, bg)
            createDisplay()
            Mirror.running = true
            Mirror.pending = false
            PcLink.changed()
            bg?.postDelayed(watch, 1000)
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Tamanho do quadro: largura ~540 px, mantendo a proporção da tela atual. */
    private fun targetSize(): Pair<Int, Int> {
        val b = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val sw = b.width()
        val sh = b.height()
        val scale = 540f / minOf(sw, sh)
        return ((sw * scale).toInt() / 2 * 2) to ((sh * scale).toInt() / 2 * 2)
    }

    private fun createDisplay() {
        val (tw, th) = targetSize()
        w = tw
        h = th
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ onImage(it) }, bg)
        val old = reader
        reader = r
        val d = display
        if (d == null) {
            display = projection?.createVirtualDisplay(
                "capsula-mirror", w, h, resources.displayMetrics.densityDpi / 2,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, bg,
            )
        } else {
            d.resize(w, h, resources.displayMetrics.densityDpi / 2)
            d.surface = r.surface
        }
        old?.close()
    }

    private fun onImage(r: ImageReader) {
        val img = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrame < 110) return // ~9 quadros por segundo bastam e poupam bateria
            lastFrame = now
            val plane = img.planes[0]
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val padded = Bitmap.createBitmap(rowStride / pixelStride, img.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            val bmp = if (padded.width != img.width) Bitmap.createBitmap(padded, 0, 0, img.width, img.height) else padded
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 60, out)
            Mirror.publish(out.toByteArray())
        } catch (_: Exception) {
        } finally {
            img.close()
        }
    }

    /** Confere a rotação e se o PC ainda está assistindo. */
    private val watch = object : Runnable {
        override fun run() {
            if (SystemClock.elapsedRealtime() - Mirror.lastRequest > 10_000) {
                stopSelf()
                return
            }
            val (tw, th) = targetSize()
            if (tw != w || th != h) try { createDisplay() } catch (_: Exception) {}
            bg?.postDelayed(this, 1000)
        }
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("mirror", "Tela no PC", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 9, Intent(this, MirrorService::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(this, "mirror")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Tela aparecendo no PC")
            .setContentText("Toque para parar")
            .setContentIntent(stop)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(7, n)
    }

    override fun onDestroy() {
        bg?.removeCallbacks(watch)
        try { display?.release() } catch (_: Exception) {}
        try { reader?.close() } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        thread?.quitSafely()
        projection = null
        Mirror.ended()
        super.onDestroy()
    }
}
