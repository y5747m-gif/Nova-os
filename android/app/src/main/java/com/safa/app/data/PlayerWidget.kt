package com.safa.app.data

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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

        /** الغلاف محفوظ في الويدجت عشان تغيير تشغيل/إيقاف ما يمسحش الصورة. */
        @Volatile
        private var cachedArt: Bitmap? = null

        @Volatile
        private var cachedArtKey: String? = null

        /** منع تحميل نفس الغلاف أكثر من مرة في نفس الوقت. */
        @Volatile
        private var artRequestKey: String? = null

        /** يحدّث كل نسخ الويدجت المثبتة على الشاشة الرئيسية بالحالة الحالية. */
        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, PlayerWidget::class.java)
            )
            if (ids.isEmpty()) return

            val engine = PlayerBus.engine ?: PlayerHolder.engine
            val track = engine?.currentTrack()
            val playing = engine?.player?.isPlaying ?: false
            val artKey = track?.id?.toString()
            val artwork = if (artKey != null && artKey == cachedArtKey) cachedArt else null
            val views = buildViews(
                appContext,
                track?.title ?: "Sound ASO",
                track?.artist ?: "مشغّل موسيقى على جهازك",
                playing,
                artwork
            )
            try {
                manager.updateAppWidget(ids, views)
            } catch (_: Exception) { /* الويدجت اتشال من الشاشة */ }

            if (track == null || artKey == null) {
                cachedArt = null
                cachedArtKey = null
                artRequestKey = null
                return
            }
            if (artKey == artRequestKey) return

            // تحميل الغلاف في الخلفية ثم إعادة النشر مرة واحدة لو لسه نفس الأغنية.
            artRequestKey = artKey
            val trackId = track.id
            scope.launch {
                val bmp = try {
                    PlayerNotifier.cachedArt.takeIf { PlayerNotifier.cachedArtKey == artKey }
                        ?: ArtworkLoader.load(appContext, track, 256)?.let { ArtworkLoader.rounded(it, 28f) }
                } catch (_: Exception) {
                    null
                }
                if (bmp == null) {
                    if (artRequestKey == artKey) artRequestKey = null
                    return@launch
                }
                if (artRequestKey != artKey) return@launch
                cachedArt = bmp
                cachedArtKey = artKey
                // نشاركه مع إشعار المشغّل عشان ما نقرأ الغلاف مرتين.
                PlayerNotifier.cachedArt = bmp
                PlayerNotifier.cachedArtKey = artKey

                withContext(Dispatchers.Main) {
                    if (artRequestKey != artKey) return@withContext
                    val currentEngine = PlayerBus.engine ?: PlayerHolder.engine
                    val currentTrack = currentEngine?.currentTrack()
                    if (currentTrack != null && currentTrack.id == trackId) {
                        val currentPlaying = currentEngine?.player?.isPlaying ?: false
                        val currentViews = buildViews(
                            appContext,
                            currentTrack.title.ifBlank { "Sound ASO" },
                            currentTrack.artist,
                            currentPlaying,
                            bmp
                        )
                        try {
                            manager.updateAppWidget(ids, currentViews)
                        } catch (_: Exception) { /* الويدجت اتشال */ }
                    }
                }
            }
        }

        private fun buildViews(
            context: Context,
            title: String,
            artist: String,
            playing: Boolean,
            artwork: Bitmap? = null
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            views.setTextViewText(R.id.widget_title, title.ifBlank { "Sound ASO" })
            views.setTextViewText(
                R.id.widget_artist,
                artist.ifBlank { "مشغّل موسيقى على جهازك" }
            )
            if (artwork != null) {
                views.setImageViewBitmap(R.id.widget_art, artwork)
            } else {
                views.setImageViewResource(R.id.widget_art, R.drawable.ic_stat_safa)
            }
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
            views.setOnClickPendingIntent(R.id.widget_stop, broadcast(14, PlayerBus.ACTION_STOP))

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
