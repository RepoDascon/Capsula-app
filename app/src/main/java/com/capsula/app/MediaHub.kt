package com.capsula.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow

data class MediaInfo(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val duration: Long,
    val pkg: String,
)

/** Acompanha o player de mídia ativo (Spotify, YouTube Music, etc.). */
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
                val c = ComponentName(ctx, NotifListener::class.java)
                val m = ctx.getSystemService(MediaSessionManager::class.java)
                if (mgr == null) {
                    m.addOnActiveSessionsChangedListener(sessionsListener, c, handler)
                    mgr = m
                    component = c
                }
                pick(m.getActiveSessions(c))
            } catch (_: SecurityException) {
                // acesso a notificações ainda não concedido
            }
        }
    }

    fun refresh() {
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
        val st = c.playbackState
        info.value = MediaInfo(
            title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "",
            artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            playing = st?.state == PlaybackState.STATE_PLAYING,
            duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
            pkg = c.packageName,
        )
        info.value?.let { Lyrics.request(it.title, it.artist, it.duration) }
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
    fun seekTo(ms: Long) { current?.transportControls?.seekTo(ms) }

    fun openApp(ctx: Context) {
        val c = current ?: return
        Bus.expanded.value = false
        val pi = c.sessionActivity
        if (pi != null && sendPendingIntent(ctx, pi)) return
        ctx.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
            try {
                ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }
}
