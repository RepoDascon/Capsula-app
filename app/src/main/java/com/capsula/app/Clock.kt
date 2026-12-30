package com.capsula.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.flow.MutableStateFlow

/** Recebe o alarme do sistema quando o timer termina (funciona com a tela desligada). */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Clock.init(context)
        Clock.onFinish()
    }
}

/** Timer (contagem regressiva) e cronômetro. Tempos em SystemClock.elapsedRealtime(). */
object Clock {
    // timer
    val timerEnd = MutableStateFlow(0L)          // quando termina; 0 = não está correndo
    val timerPaused = MutableStateFlow(0L)       // ms restantes se pausado; 0 = não pausado
    val timerTotal = MutableStateFlow(5 * 60_000L)
    val ringing = MutableStateFlow(false)
    /** O que está tocando: "Timer" ou o nome e a hora do alarme. */
    val ringLabel = MutableStateFlow("Timer")
    /** Id do alarme da Cápsula que está tocando (-1 = é o timer). */
    val ringAlarmId = MutableStateFlow(-1)

    // Pomodoro: 0 = desligado, 1 = foco, 2 = pausa
    val pomoPhase = MutableStateFlow(0)
    val pomoCycle = MutableStateFlow(0)
    const val FOCUS_MS = 25 * 60_000L
    const val BREAK_MS = 5 * 60_000L
    const val LONG_BREAK_MS = 15 * 60_000L

    // cronômetro
    val swStart = MutableStateFlow(0L)           // quando começou a contar; 0 = parado
    val swAcc = MutableStateFlow(0L)             // tempo acumulado antes da última pausa

    private val handler = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var ringtone: Ringtone? = null
    private val fire = Runnable { onFinish() }
    private val autoStop = Runnable { stopAlarm() }

    fun init(ctx: Context) {
        if (app == null) app = ctx.applicationContext
    }

    private fun now() = SystemClock.elapsedRealtime()

    // ---------- timer ----------

    fun timerActive() = timerEnd.value > 0 || timerPaused.value > 0
    fun timerRunning() = timerEnd.value > 0

    fun timerRemaining(): Long = when {
        timerEnd.value > 0 -> (timerEnd.value - now()).coerceAtLeast(0)
        timerPaused.value > 0 -> timerPaused.value
        else -> timerTotal.value
    }

    fun setTotal(ms: Long) {
        if (!timerActive()) timerTotal.value = ms.coerceIn(1_000L, 24 * 3_600_000L)
    }

    fun startTimer(ms: Long = timerRemaining()) {
        if (ms <= 0) return
        stopAlarm()
        val end = now() + ms
        timerEnd.value = end
        timerPaused.value = 0
        handler.removeCallbacks(fire)
        handler.postDelayed(fire, ms)
        schedule(end)
    }

    fun pauseTimer() {
        if (!timerRunning()) return
        timerPaused.value = timerRemaining().coerceAtLeast(1)
        timerEnd.value = 0
        cancelSchedule()
    }

    fun resetTimer() {
        timerEnd.value = 0
        timerPaused.value = 0
        pomoPhase.value = 0
        pomoCycle.value = 0
        cancelSchedule()
    }

    fun startPomodoro() {
        resetTimer()
        pomoPhase.value = 1
        pomoCycle.value = 1
        startTimer(FOCUS_MS)
    }

    /** Fim de uma etapa do Pomodoro: aviso curto e começa a próxima etapa sozinho. */
    private fun nextPomodoroPhase() {
        val ctx = app
        if (pomoPhase.value == 1) {
            val long = pomoCycle.value % 4 == 0
            pomoPhase.value = 2
            Sys.post("POMO_BREAK", if (long) "Pausa longa" else "Hora da pausa", if (long) "15 minutos" else "5 minutos", 0xFF32D74B)
            startTimer(if (long) LONG_BREAK_MS else BREAK_MS)
        } else {
            pomoPhase.value = 1
            pomoCycle.value += 1
            Sys.post("POMO_FOCUS", "Volte ao foco", "Ciclo ${pomoCycle.value}", 0xFFFF6347)
            startTimer(FOCUS_MS)
        }
        if (ctx == null) return
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(ctx, uri)?.play()
        } catch (_: Exception) {
        }
        try {
            vibrator(ctx)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1))
        } catch (_: Exception) {
        }
    }

    fun addTime(ms: Long) {
        when {
            timerRunning() -> startTimer(timerRemaining() + ms)
            timerPaused.value > 0 -> timerPaused.value = (timerPaused.value + ms).coerceAtLeast(1_000)
            else -> setTotal(timerTotal.value + ms)
        }
    }

    fun onFinish() {
        if (timerEnd.value == 0L) return
        if (timerEnd.value - now() > 2000) return // aviso atrasado de um timer anterior
        timerEnd.value = 0
        timerPaused.value = 0
        cancelSchedule()
        if (pomoPhase.value != 0) {
            nextPomodoroPhase()
            return
        }
        ring("Timer", -1, 60_000)
    }

    /** Toca um alarme da Cápsula (som de alarme em repetição até parar ou adiar). */
    fun ringAlarm(id: Int, label: String) {
        stopAlarm()
        ring(label, id, 5 * 60_000)
    }

    private fun ring(label: String, alarmId: Int, maxMs: Long) {
        ringLabel.value = label
        ringAlarmId.value = alarmId
        ringing.value = true
        val ctx = app ?: return
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ringtone = RingtoneManager.getRingtone(ctx, uri)?.apply {
                audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                isLooping = true
                play()
            }
        } catch (_: Exception) {
        }
        try {
            vibrator(ctx)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))
        } catch (_: Exception) {
        }
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, maxMs)
    }

    fun stopAlarm() {
        if (!ringing.value) return
        ringing.value = false
        ringAlarmId.value = -1
        handler.removeCallbacks(autoStop)
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        app?.let { try { vibrator(it)?.cancel() } catch (_: Exception) {} }
    }

    private fun vibrator(ctx: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    private fun pending(ctx: Context) = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, TimerReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(end: Long) {
        val ctx = app ?: return
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, pi)
        }
    }

    private fun cancelSchedule() {
        handler.removeCallbacks(fire)
        val ctx = app ?: return
        try { ctx.getSystemService(AlarmManager::class.java)?.cancel(pending(ctx)) } catch (_: Exception) {}
    }

    // ---------- cronômetro ----------

    fun swRunning() = swStart.value > 0
    fun swActive() = swRunning() || swAcc.value > 0
    fun swElapsed(): Long = swAcc.value + if (swRunning()) now() - swStart.value else 0

    fun swToggle() {
        if (swRunning()) {
            swAcc.value += now() - swStart.value
            swStart.value = 0
        } else {
            swStart.value = now()
        }
    }

    fun swReset() {
        swStart.value = 0
        swAcc.value = 0
    }
}

fun fmtClock(ms: Long): String {
    val s = (ms + 999) / 1000
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun fmtStopwatch(ms: Long): String {
    val cs = (ms / 10) % 100
    val s = ms / 1000
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, (s / 60) % 60, s % 60)
    else "%02d:%02d,%02d".format(s / 60, s % 60, cs)
}
