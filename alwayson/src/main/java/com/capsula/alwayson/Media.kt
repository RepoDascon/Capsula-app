package com.capsula.alwayson

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow

data class MediaInfo(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val duration: Long,
)

/**
 * Só existe para o Android liberar o acesso ao player de música (o app não lê as notificações).
 */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        MediaHub.attach(this)
    }
}

/** Player de música ativo (Spotify, YouTube Music…). */
object MediaHub {
    val info = MutableStateFlow<MediaInfo?>(null)

    private var mgr: MediaSessionManager? = null
    private var component: ComponentName? = null
    private var current: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (state?.state == PlaybackState.STATE_PLAYING) publish() else refresh()
        }
        override fun onSessionDestroyed() = refresh()
    }

    fun attach(ctx: Context) {
        handler.post {
            try {
                val c = ComponentName(ctx, MediaListener::class.java)
                val m = ctx.getSystemService(MediaSessionManager::class.java)
                if (mgr == null) {
                    m.addOnActiveSessionsChangedListener(sessionsListener, c, handler)
                    mgr = m
                    component = c
                }
                pick(m.getActiveSessions(c))
            } catch (_: SecurityException) {
                // "Acesso a notificações" ainda não concedido
            }
        }
    }

    private fun refresh() {
        val m = mgr ?: return
        val c = component ?: return
        try {
            pick(m.getActiveSessions(c))
        } catch (_: SecurityException) {
        }
    }

    private fun pick(list: List<MediaController>?) {
        val l = list.orEmpty()
        val best = l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: l.firstOrNull()
        if (best?.sessionToken != current?.sessionToken) {
            current?.unregisterCallback(callback)
            current = best
            best?.registerCallback(callback, handler)
        }
        publish()
    }

    private fun publish() {
        val c = current
        val md = c?.metadata
        if (c == null || md == null) {
            info.value = null
            return
        }
        info.value = MediaInfo(
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            playing = c.playbackState?.state == PlaybackState.STATE_PLAYING,
            duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
        )
    }

    fun position(): Long {
        val st = current?.playbackState ?: return 0
        if (st.state != PlaybackState.STATE_PLAYING) return st.position
        val delta = SystemClock.elapsedRealtime() - st.lastPositionUpdateTime
        return st.position + (delta * st.playbackSpeed).toLong()
    }

    fun playPause() {
        val c = current ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
        else c.transportControls.play()
    }

    fun next() { current?.transportControls?.skipToNext() }
    fun prev() { current?.transportControls?.skipToPrevious() }
}
