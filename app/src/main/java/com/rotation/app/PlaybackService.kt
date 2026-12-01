package com.rotation.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.util.Base64
import org.json.JSONObject

/**
 * Keeps Rotation alive while music plays from the phone, and shows the player in the notification
 * shade and on the lock screen with previous / play-pause / next.
 */
class PlaybackService : Service() {

    companion object {
        private const val CHANNEL = "playback"
        private const val NOTIF_ID = 7
        private const val ACTION_CMD = "com.rotation.app.CMD"

        private var title = "Rotation"
        private var artist = ""
        private var playing = false
        private var art: Bitmap? = null
        private var artKey = ""

        @Volatile
        private var running: PlaybackService? = null

        /** json: {"title","artist","playing", "art"?: data URL} */
        fun update(ctx: Context, json: String) {
            try {
                val o = JSONObject(json)
                title = o.optString("title", "Rotation")
                artist = o.optString("artist", "")
                playing = o.optBoolean("playing", false)
                val a = o.optString("art", "")
                val artUrl = o.optString("artUrl", "")
                if (a.isNotEmpty() && a != artKey) {
                    artKey = a
                    art = try {
                        val bytes = Base64.decode(a.substringAfter(","), Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (e: Exception) {
                        null
                    }
                } else if (a.isEmpty() && o.has("art")) {
                    artKey = ""
                    art = null
                }
                PlayerWidget.saveNowPlaying(ctx, title, artist, playing, if (a.isNotEmpty()) art else null, artUrl)
                if (a.isEmpty()) { artKey = ""; curUrl = artUrl; art = if (artUrl.isNotEmpty() && artUrl == extUrl) extBmp else null }
            } catch (e: Exception) {
                return
            }
            val svc = running
            if (svc != null) {
                svc.refresh()
            } else {
                val i = Intent(ctx, PlaybackService::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
                } catch (e: Exception) {
                }
            }
        }

        /** Cover art the widget downloaded for a YouTube song, so the lock screen shows it too. */
        private var curUrl = ""
        private var extUrl = ""
        private var extBmp: Bitmap? = null

        fun externalArt(url: String, bmp: Bitmap?) {
            if (bmp == null) return
            extUrl = url; extBmp = bmp
            if (artKey.isNotEmpty() || url != curUrl) return
            art = bmp
            running?.let { it.refreshSafely() }
        }

        fun stop(ctx: Context) {
            PlayerWidget.setPlaying(ctx, false)
            running?.let {
                it.stopForeground(Service.STOP_FOREGROUND_REMOVE)
                it.stopSelf()
            }
        }
    }

    private lateinit var session: MediaSession
    private var defaultArt: Bitmap? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Now playing", NotificationManager.IMPORTANCE_LOW)
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }
        defaultArt = BitmapFactory.decodeResource(resources, R.drawable.art_default)
        session = MediaSession(this, "Rotation")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = send("play")
            override fun onPause() = send("pause")
            override fun onSkipToNext() = send("next")
            override fun onSkipToPrevious() = send("prev")
            override fun onStop() = send("pause")
        })
        session.isActive = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CMD) {
            intent?.getStringExtra("cmd")?.let { send(it) }
        }
        refresh()
        return START_NOT_STICKY
    }

    private fun send(cmd: String) {
        val act = MainActivity.instance
        if (act != null) {
            act.sendCommand(cmd)
            // Show the change straight away; the web app confirms it a moment later.
            if (cmd == "play") playing = true
            if (cmd == "pause") playing = false
            PlayerWidget.setPlaying(this, playing)
            refresh()
        } else {
            stop(this)
        }
    }

    private fun cmdIntent(cmd: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, PlaybackService::class.java).setAction(ACTION_CMD).putExtra("cmd", cmd),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun refresh() {
        val cover = art ?: defaultArt
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Rotation")
                .apply { if (cover != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover) }
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f
                )
                .build()
        )

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun action(icon: Int, label: String, cmd: String, code: Int) =
            Notification.Action.Builder(Icon.createWithResource(this, icon), label, cmdIntent(cmd, code)).build()

        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val n = builder
            .setSmallIcon(R.drawable.ic_note)
            .setContentTitle(title)
            .setContentText(artist)
            .setLargeIcon(cover)
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(0xFFC9A96A.toInt())
            .addAction(action(R.drawable.ic_prev, "Previous", "prev", 1))
            .addAction(
                if (playing) action(R.drawable.ic_pause, "Pause", "pause", 2)
                else action(R.drawable.ic_play, "Play", "play", 3)
            )
            .addAction(action(R.drawable.ic_next, "Next", "next", 4))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()

        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, n)
            }
        } catch (e: Exception) {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, n)
        }
    }

    fun refreshSafely() {
        android.os.Handler(mainLooper).post { try { refresh() } catch (e: Exception) { } }
    }

    override fun onDestroy() {
        running = null
        session.isActive = false
        session.release()
        super.onDestroy()
    }
}
