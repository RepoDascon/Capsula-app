package com.capsula.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper

/**
 * Rolar a tela com os toques do fone em apps escolhidos (Reels, TikTok, Shorts…).
 *
 * Com um desses apps aberto, a Cápsula assume os botões de mídia:
 * toque duplo (próxima) → desliza para cima, toque triplo (anterior) → desliza para baixo,
 * toque simples (tocar/pausar) → toca no meio da tela. Ao sair do app, tudo volta ao normal.
 *
 * O Android entrega os botões do fone ao app que tocou som por último e tem uma sessão de
 * mídia; por isso, enquanto ativa, a Cápsula toca silêncio (não pede foco de áudio, então o
 * som do vídeo continua normal). Precisa do modo Acessibilidade para fazer os gestos.
 */
object ScrollControl {
    private val handler = Handler(Looper.getMainLooper())
    private var svc: AccessibilityService? = null
    private var session: MediaSession? = null
    private var silence: AudioTrack? = null

    /** A rolagem está segurando os toques do fone agora? */
    val active get() = session != null

    val known = listOf(
        "com.instagram.android" to "Instagram",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "com.google.android.youtube" to "YouTube",
        "com.kwai.video" to "Kwai",
        "com.facebook.katana" to "Facebook",
    )

    /** Decide se fica ativo, conforme o app aberto, a tela e os ajustes. */
    fun update(service: AccessibilityService?, pkg: String?) {
        val want = service != null && pkg != null && pkg in Prefs.config.value.scrollApps && Sys.screenOn.value
        if (want) start(service!!) else stop()
    }

    private fun start(service: AccessibilityService) {
        svc = service
        if (session != null) {
            // outro vídeo pode ter pegado os botões: toca o silêncio de novo para retomá-los
            restartSilence()
            return
        }
        try {
            session = MediaSession(service, "capsula-rolagem").apply {
                setCallback(callback, handler)
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(
                            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        )
                        .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                        .build()
                )
                isActive = true
            }
            restartSilence()
        } catch (_: Exception) {
            stop()
        }
    }

    fun stop() {
        try { silence?.stop() } catch (_: Exception) {}
        try { silence?.release() } catch (_: Exception) {}
        silence = null
        try { session?.release() } catch (_: Exception) {}
        session = null
        svc = null
    }

    private fun restartSilence() {
        try {
            silence?.let {
                it.stop()
                it.release()
            }
            val rate = 8000
            val buf = ShortArray(rate) // 1 s de silêncio, repetido
            silence = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(buf.size * 2)
                .build().apply {
                    write(buf, 0, buf.size)
                    setLoopPoints(0, buf.size, -1)
                    play()
                }
        } catch (_: Exception) {
            silence = null
        }
    }

    private val callback = object : MediaSession.Callback() {
        override fun onSkipToNext() = swipe(up = true)
        override fun onSkipToPrevious() = swipe(up = false)
        override fun onPlay() = tapCenter()
        override fun onPause() = tapCenter()
    }

    /**
     * Gesto pedido pelo PC (dock): true = próximo vídeo, false = anterior, null = tocar no meio.
     * Funciona em qualquer app aberto, desde que a Cápsula esteja no modo Acessibilidade.
     */
    fun gesture(service: AccessibilityService?, up: Boolean?) {
        val s = service ?: return
        if (up == null) tapCenter(s) else swipe(up, s)
    }

    /**
     * Toques duplos pedidos pelo PC: "like" no meio da tela (curtir no Reels/TikTok/Shorts),
     * "fwd"/"back" no lado direito/esquerdo do vídeo (avançar/voltar 10 s no YouTube).
     */
    fun doubleTap(service: AccessibilityService?, where: String) {
        val s = service ?: return
        val m = s.resources.displayMetrics
        val w = m.widthPixels.toFloat()
        val h = m.heightPixels.toFloat()
        val x = when (where) { "fwd" -> w * 0.82f; "back" -> w * 0.18f; else -> w / 2f }
        val y = when {
            where == "like" -> h / 2f
            w > h -> h / 2f // vídeo em tela cheia (deitado)
            else -> 24 * m.density + w * 9f / 32f // vídeo no topo da tela (em pé)
        }
        val p1 = Path().apply { moveTo(x, y) }
        val p2 = Path().apply { moveTo(x, y) }
        try {
            s.dispatchGesture(
                GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(p1, 0, 40))
                    .addStroke(GestureDescription.StrokeDescription(p2, 130, 40))
                    .build(),
                null, null,
            )
        } catch (_: Exception) {
        }
    }

    /** Desliza no meio da tela: para cima = próximo vídeo. */
    private fun swipe(up: Boolean, given: AccessibilityService? = null) {
        val s = given ?: svc ?: return
        val m = s.resources.displayMetrics
        val x = m.widthPixels / 2f
        val a = m.heightPixels * 0.72f
        val b = m.heightPixels * 0.28f
        val path = Path().apply {
            moveTo(x, if (up) a else b)
            lineTo(x, if (up) b else a)
        }
        dispatch(s, path, 220)
    }

    private fun tapCenter(given: AccessibilityService? = null) {
        val s = given ?: svc ?: return
        val m = s.resources.displayMetrics
        val path = Path().apply { moveTo(m.widthPixels / 2f, m.heightPixels / 2f) }
        dispatch(s, path, 40)
    }

    private fun dispatch(s: AccessibilityService, path: Path, ms: Long) {
        try {
            s.dispatchGesture(
                GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(),
                null, null,
            )
        } catch (_: Exception) {
        }
    }
}
