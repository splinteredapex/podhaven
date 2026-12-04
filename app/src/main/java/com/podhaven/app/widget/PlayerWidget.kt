package com.podhaven.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.podhaven.app.MainActivity
import com.podhaven.app.PodhavenApp
import com.podhaven.app.R
import com.podhaven.app.playback.PlaybackService
import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch

class PlayerWidget : AppWidgetProvider() {

    companion object {
        private const val ACTION_TOGGLE = "com.podhaven.app.widget.TOGGLE"
        private const val ACTION_BACK = "com.podhaven.app.widget.BACK"
        private const val ACTION_FWD = "com.podhaven.app.widget.FWD"

        private var last = Snapshot(null, null, null, false)
        private var lastArt: Pair<String, Bitmap>? = null

        private data class Snapshot(val title: String?, val show: String?, val art: String?, val playing: Boolean)

        fun update(context: Context, title: String?, show: String?, artUri: String?, playing: Boolean) {
            last = Snapshot(title, show, artUri, playing)
            push(context)
            if (artUri != null && lastArt?.first != artUri) {
                val app = context.applicationContext as PodhavenApp
                app.appScope.launch {
                    val req = ImageRequest.Builder(context).data(artUri).size(160).allowHardware(false).build()
                    val bmp = runCatching { context.imageLoader.execute(req).image?.toBitmap() }.getOrNull()
                    if (bmp != null) { lastArt = artUri to bmp; push(context) }
                }
            }
        }

        private fun push(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            mgr.updateAppWidget(ids, views(context))
        }

        private fun views(context: Context) = RemoteViews(context.packageName, R.layout.widget_player).apply {
            val s = last
            setTextViewText(R.id.widget_title, s.title ?: context.getString(R.string.nothing_playing))
            setTextViewText(R.id.widget_show, s.show ?: "")
            setImageViewResource(R.id.widget_play, if (s.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
            val art = lastArt?.takeIf { it.first == s.art }?.second
            if (art != null) setImageViewBitmap(R.id.widget_art, art)
            else setImageViewResource(R.id.widget_art, R.drawable.ic_launcher_foreground)
            setOnClickPendingIntent(R.id.widget_play, action(context, ACTION_TOGGLE, 1))
            setOnClickPendingIntent(R.id.widget_back, action(context, ACTION_BACK, 2))
            setOnClickPendingIntent(R.id.widget_fwd, action(context, ACTION_FWD, 3))
            setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
        }

        private fun action(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, PlayerWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, views(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in setOf(ACTION_TOGGLE, ACTION_BACK, ACTION_FWD)) return
        val pending = goAsync()
        val app = context.applicationContext as PodhavenApp
        app.appScope.launch(Dispatchers.Main) {
            try {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val c = MediaController.Builder(context, token).buildAsync().await()
                when (action) {
                    ACTION_TOGGLE -> if (c.playWhenReady) c.pause() else {
                        if (c.mediaItemCount == 0) {
                            val last = app.db.episodes().recent().firstOrNull { !it.episode.played }
                                ?: app.db.queue().list().firstOrNull()
                            if (last != null) c.setMediaItem(MediaItem.Builder().setMediaId(last.episode.id.toString()).build())
                        }
                        if (c.playbackState == Player.STATE_IDLE) c.prepare()
                        c.play()
                    }
                    ACTION_BACK -> c.seekBack()
                    ACTION_FWD -> c.seekForward()
                }
                delay(300)
                c.release()
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }
    }
}
