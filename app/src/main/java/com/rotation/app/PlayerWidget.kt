package com.rotation.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** The Rotation home-screen player: cover, title, previous / play-pause / next, and up to four playlists. */
class PlayerWidget : AppWidgetProvider() {

    companion object {
        private const val PREFS = "rotation_widget"
        private val CHIPS = intArrayOf(R.id.pl0, R.id.pl1, R.id.pl2, R.id.pl3)
        private val io = Executors.newSingleThreadExecutor()

        private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private fun artFile(ctx: Context) = File(ctx.filesDir, "widget_art.jpg")

        /** Called by the player whenever the song or play state changes. */
        fun saveNowPlaying(ctx: Context, title: String, artist: String, playing: Boolean, art: Bitmap?, artUrl: String) {
            val p = prefs(ctx)
            val e = p.edit().putString("title", title).putString("artist", artist).putBoolean("playing", playing)
            val oldKey = p.getString("artKey", "")
            val key = if (art != null) "bmp:" + art.generationId + ":" + title else artUrl
            if (key != oldKey) {
                e.putString("artKey", key)
                if (art != null) {
                    io.execute {
                        try { artFile(ctx).outputStream().use { art.compress(Bitmap.CompressFormat.JPEG, 85, it) } } catch (x: Exception) { }
                        refresh(ctx)
                    }
                } else if (artUrl.startsWith("https://i.ytimg.com/")) {
                    io.execute {
                        try {
                            val c = URL(artUrl).openConnection() as HttpURLConnection
                            c.connectTimeout = 8000; c.readTimeout = 8000
                            c.inputStream.use { inp -> artFile(ctx).outputStream().use { inp.copyTo(it) } }
                            PlaybackService.externalArt(artUrl, BitmapFactory.decodeFile(artFile(ctx).path))
                        } catch (x: Exception) {
                            artFile(ctx).delete()
                        }
                        refresh(ctx)
                    }
                } else {
                    artFile(ctx).delete()
                }
            }
            e.apply()
            refresh(ctx)
        }

        fun setPlaying(ctx: Context, playing: Boolean) {
            prefs(ctx).edit().putBoolean("playing", playing).apply()
            refresh(ctx)
        }

        fun savePlaylists(ctx: Context, json: String) {
            prefs(ctx).edit().putString("pls", json).apply()
            refresh(ctx)
        }

        fun refresh(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, m, ids)
        }

        /** While Rotation is open, buttons work without opening it; when it's closed they open it and start playing. */
        private fun cmd(ctx: Context, cmd: String, code: Int): PendingIntent =
            if (MainActivity.instance != null) {
                PendingIntent.getBroadcast(
                    ctx, code,
                    Intent(ctx, WidgetCmdReceiver::class.java).setData(Uri.parse("rotation://cmd/$code")).putExtra("cmd", cmd),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                val launch = if (cmd == "play") "resume" else cmd
                PendingIntent.getActivity(
                    ctx, 100 + code,
                    Intent(ctx, MainActivity::class.java).setData(Uri.parse("rotation://open/$code"))
                        .putExtra("cmd", launch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

        private fun render(ctx: Context, m: AppWidgetManager, ids: IntArray) {
            val p = prefs(ctx)
            val playing = p.getBoolean("playing", false) && MainActivity.instance != null
            val v = RemoteViews(ctx.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.w_title, p.getString("title", null) ?: "Nothing playing")
            v.setTextViewText(R.id.w_artist, p.getString("artist", null)?.takeIf { it.isNotEmpty() } ?: "Tap a playlist to start")
            v.setTextViewText(R.id.w_label, if (playing) "NOW PLAYING" else "ROTATION")
            val f = artFile(ctx)
            val bmp = if (f.exists()) try {
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = 2 })
            } catch (e: Exception) { null } else null
            if (bmp != null) v.setImageViewBitmap(R.id.w_art, bmp) else v.setImageViewResource(R.id.w_art, R.drawable.art_default)
            v.setImageViewResource(R.id.w_play_ic, if (playing) R.drawable.ic_pause else R.drawable.ic_play)

            v.setOnClickPendingIntent(R.id.w_prev, cmd(ctx, "prev", 1))
            v.setOnClickPendingIntent(R.id.w_play, cmd(ctx, if (playing) "pause" else "play", 2))
            v.setOnClickPendingIntent(R.id.w_next, cmd(ctx, "next", 3))
            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val pls = try { JSONArray(p.getString("pls", "[]")) } catch (e: Exception) { JSONArray() }
            v.setViewVisibility(R.id.w_pls, if (pls.length() > 0) View.VISIBLE else View.GONE)
            for (i in CHIPS.indices) {
                val o = pls.optJSONObject(i)
                if (o == null) {
                    v.setViewVisibility(CHIPS[i], View.GONE)
                } else {
                    v.setViewVisibility(CHIPS[i], View.VISIBLE)
                    v.setTextViewText(CHIPS[i], o.optString("name"))
                    v.setOnClickPendingIntent(CHIPS[i], cmd(ctx, "pl:" + o.optString("id"), 10 + i))
                }
            }
            for (id in ids) m.updateAppWidget(id, v)
        }
    }

    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = render(ctx, m, ids)
}

/** Widget buttons while Rotation is running. */
class WidgetCmdReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val c = intent.getStringExtra("cmd") ?: return
        val act = MainActivity.instance
        if (act == null) {
            PlayerWidget.refresh(ctx)
            return
        }
        act.sendCommand(c)
        if (c == "play") PlayerWidget.setPlaying(ctx, true)
        if (c == "pause") PlayerWidget.setPlaying(ctx, false)
    }
}
