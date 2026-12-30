package com.safa.app.data

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.safa.app.MainActivity
import com.safa.app.R
import com.safa.app.ui.PlayerHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ويدجت الشاشة الرئيسية لمشغّل Sound ASO — غلاف + عنوان + أزرار تحكم.
 * بيتحدّث تلقائياً مع كل تغيير أغنية/حالة من المحرك (نفس هوك الإشعار).
 * ميزة موجودة في المشغّلات المدفوعة — هنا مجانية وبدون حساب.
 */
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAll(context)
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** آخر حالة اتنشرت في الويدجت — عشان ما نعيدش النشر على الفاضي. */
        @Volatile
        private var lastKey: String? = null

        /** يحدّث كل نسخ الويدجت المثبتة على الشاشة الرئيسية بالحالة الحالية. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, PlayerWidget::class.java)
            )
            if (ids.isEmpty()) return

            val engine = PlayerBus.engine ?: PlayerHolder.engine
            val track = engine?.currentTrack()
            val playing = engine?.player?.isPlaying ?: false
            val key = "${track?.id ?: -1}:$playing"

            val views = buildViews(context, engine?.let { track?.title } ?: "Sound ASO",
                engine?.let { track?.artist } ?: "مشغل موسيقى • صَفا", playing)
            manager.updateAppWidget(ids, views)

            // تحميل الغلاف في الخلفية ثم إعادة النشر مرة واحدة (لو لسه نفس الأغنية)
            if (track != null && "$key:art" != lastKey) {
                lastKey = "$key:art"
                val trackId = track.id
                scope.launch {
                    val bmp = try {
                        MusicLibrary.thumbnail(context.applicationContext, track, 256)
                    } catch (_: Exception) {
                        null
                    }
                    if (bmp != null) {
                        val stillCurrent = (PlayerBus.engine ?: PlayerHolder.engine)
                            ?.currentTrack()?.id == trackId
                        if (stillCurrent) {
                            withContext(Dispatchers.Main) {
                                val v = buildViews(
                                    context,
                                    track.title.ifBlank { "Sound ASO" },
                                    track.artist,
                                    (PlayerBus.engine ?: PlayerHolder.engine)?.player?.isPlaying ?: false
                                )
                                v.setImageViewBitmap(R.id.widget_art, bmp)
                                try {
                                    manager.updateAppWidget(ids, v)
                                } catch (_: Exception) { /* الويدجت اتشال */ }
                            }
                        }
                    }
                }
            } else if (track == null) {
                lastKey = key
            }
        }

        private fun buildViews(
            context: Context,
            title: String,
            artist: String,
            playing: Boolean
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            views.setTextViewText(R.id.widget_title, title.ifBlank { "Sound ASO" })
            views.setTextViewText(
                R.id.widget_artist,
                artist.ifBlank { "مشغل موسيقى • صَفا" }
            )
            views.setImageViewResource(
                R.id.widget_play,
                if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play
            )

            fun broadcast(code: Int, action: String): PendingIntent {
                val intent = Intent(context, MediaActionReceiver::class.java).setAction(action)
                return PendingIntent.getBroadcast(
                    context, code, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            views.setOnClickPendingIntent(R.id.widget_prev, broadcast(11, PlayerBus.ACTION_PREVIOUS))
            views.setOnClickPendingIntent(R.id.widget_play, broadcast(12, PlayerBus.ACTION_PLAY_PAUSE))
            views.setOnClickPendingIntent(R.id.widget_next, broadcast(13, PlayerBus.ACTION_NEXT))

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context, 21, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)
            views.setOnClickPendingIntent(R.id.widget_art, openPending)
            views.setOnClickPendingIntent(R.id.widget_title, openPending)
            views.setOnClickPendingIntent(R.id.widget_artist, openPending)
            return views
        }
    }
}
