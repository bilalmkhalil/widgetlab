package com.widgetlab.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.widgetlab.app.engine.data.MusicData
import com.widgetlab.app.engine.data.MusicProvider

/**
 * Debug builds only: a music player with nothing to hear, for trying the Music widget where there
 * is none (APKSim). It is a real media session with three songs, and answers the widget's buttons.
 * `--es do start` opens it and `--es do stop` closes it; `--es do toggle` and
 * `--es do next` are presses from outside the widget; `--es out buds|phones|phone` is what it is heard on.
 * With `--es do start`, `--ei length 7200` is how long the first song is, in seconds, 0 for a stream
 * without an end, and `--ei from 3590` where it begins.
 */
class PretendPlayerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        MusicProvider.pretendAccess = true
        intent.getStringExtra("out")?.let {
            MusicProvider.pretendOut = it
            MusicProvider.onMove?.invoke(app)
            return
        }
        if (intent.getStringExtra("do") == "stop") {
            session?.release()
            session = null
            MusicProvider.pretend = null
            MusicProvider.onMove?.invoke(app)
            return
        }
        // From elsewhere, as with the earbuds or the live alert.
        session?.controller?.let { c ->
            when (intent.getStringExtra("do")) {
                "toggle" -> if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
                "next" -> c.transportControls.skipToNext()
            }
        }
        if (session != null) return
        val s = MediaSession(app, "pretend player")
        session = s
        val songs = listOf(MusicData.SAMPLE.let { it.copy(length = intent.getIntExtra("length", it.length)) }, MusicData.SAMPLE_2, MusicData.SAMPLE_3)
        var at = 0
        var position = 0L
        var from = intent.getIntExtra("from", 0) * 1000L
        fun state(playing: Boolean) {
            Log.i("PretendPlayer", "${if (playing) "plays" else "pauses"} ${songs[at].title} from ${position / 1000} s, ${SystemClock.elapsedRealtime() / 1000} s after the phone began")
            s.setPlaybackState(
                PlaybackState.Builder()
                    .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position, if (playing) 1f else 0f, SystemClock.elapsedRealtime())
                    .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO)
                    .build(),
            )
        }
        fun name(cover: Boolean, length: Boolean = true) {
            val art = Base64.decode(songs[at].cover, 0).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            s.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, songs[at].title + if (at == 1) " (From the Original Motion Picture)" else "")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, songs[at].artist)
                    // A stream says none: said to be 0 long, Android would keep it at its start.
                    .apply { if (songs[at].length > 0) putLong(MediaMetadata.METADATA_KEY_DURATION, (if (length) songs[at].length else songs[at].length - 7) * 1000L) }
                    .apply { if (cover) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art) }
                    .build(),
            )
        }
        val later = Handler(Looper.getMainLooper())
        /** As slow as the phone's own player: it stops, names the next song after [SLOW], brings its cover later still, and is heard only [HEARD] after the name. */
        fun song(i: Int, wait: Long = SLOW) {
            later.removeCallbacksAndMessages(null)
            later.postDelayed({
                at = (i + songs.size) % songs.size
                position = from
                from = 0L
                state(false)
                name(cover = false, length = false)
                state(true)
                later.postDelayed({ name(cover = false) }, 120)
                later.postDelayed({ name(cover = true) }, 250)
                later.postDelayed({ if (s.controller.playbackState?.state == PlaybackState.STATE_PLAYING) state(true) }, HEARD)
            }, wait)
        }
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { Log.i("PretendPlayer", "asked play"); state(true) }
            override fun onPause() {
                Log.i("PretendPlayer", "asked play")
                val p = s.controller.playbackState
                if (p != null) position = p.position + (SystemClock.elapsedRealtime() - p.lastPositionUpdateTime)
                state(false)
            }
            override fun onSkipToNext() { Log.i("PretendPlayer", "asked next"); song(at + 1) }
            override fun onSkipToPrevious() { Log.i("PretendPlayer", "asked prev"); song(at - 1) }
            override fun onSeekTo(pos: Long) {
                position = pos
                Log.i("PretendPlayer", "asked to_${pos * 100 / 1000 / songs[at].length}%")
                state(s.controller.playbackState?.state == PlaybackState.STATE_PLAYING)
            }
        })
        s.isActive = true
        song(0, wait = 0L)
        MusicProvider.pretend = s.controller
    }

    companion object {
        private var session: MediaSession? = null
        private const val SLOW = 800L
        private const val HEARD = 1_300L
    }
}
