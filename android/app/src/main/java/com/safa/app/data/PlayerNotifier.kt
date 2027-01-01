package com.safa.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.safa.app.MainActivity
import com.safa.app.R
import com.safa.app.ui.PlayerEngine
import com.safa.app.ui.PlayerHolder

/**
 * ناقل أوامر المشغّل للإشعار الثابت: الإشعار بيبعت إجراءات (تشغيل/إيقاف/التالي/
 * السابق/إيقاف) لـ [MediaActionReceiver]، والمستقبِل بيمررها للمحرك الحي.
 */
object PlayerBus {
    const val ACTION_PLAY_PAUSE = "com.safa.app.action.PLAY_PAUSE"
    const val ACTION_NEXT = "com.safa.app.action.NEXT"
    const val ACTION_PREVIOUS = "com.safa.app.action.PREVIOUS"
    const val ACTION_STOP = "com.safa.app.action.STOP"
    const val ACTION_SHUFFLE = "com.safa.app.action.SHUFFLE_TOGGLE"
    const val ACTION_REPEAT = "com.safa.app.action.REPEAT_TOGGLE"

    @Volatile
    var engine: PlayerEngine? = null

    /**
     * نفس مسار الأوامر بيخدم أزرار الإشعار والويدجت ولوحة شاشة القفل.
     * لو التطبيق بدأ من broadcast من غير الواجهة، بننشئ المحرك بدل ما الأزرار
     * تتجاهل اللمسة.
     */
    fun dispatch(context: Context, action: String?) {
        val engine = engine ?: PlayerHolder.engine ?: PlayerHolder.init(context)
        when (action) {
            ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            ACTION_NEXT -> engine.next()
            ACTION_PREVIOUS -> engine.previous()
            ACTION_STOP -> {
                // الإيقاف الكامل بيمنع أحداث المحرك المتأخرة من إعادة الإشعار
                engine.stopPlayback()
            }
            ACTION_SHUFFLE -> engine.setShuffle(!engine.state.value.shuffle)
            ACTION_REPEAT -> engine.cycleRepeat()
        }
    }
}

class MediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PlayerBus.dispatch(context.applicationContext, intent.action)
    }
}

/**
 * باني إشعار المشغّل الثابت — يُنشر من [PlaybackService] كإشعار أمامي
 * (mediaPlayback) عشان مايختفيش أبداً طول ما فيه أغنية، حتى والتطبيق مقفول.
 * فيه غلاف الألبوم وأزرار تحكم حقيقية (سابق/تشغيل-إيقاف/التالي/إيقاف).
 */
object PlayerNotifier {
    private const val CHANNEL_ID = "soundaso_playback"

    const val NOTIFICATION_ID = 4201

    /** آخر غلاف اتحمّل (لإعادة استخدامه في تحديثات الإشعار السريعة). */
    @Volatile
    var cachedArt: Bitmap? = null

    @Volatile
    var cachedArtKey: String? = null

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_playback),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notif_channel_playback_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    /** بناء إشعار المشغّل بالحالة الحالية (يُنشر عبر الخدمة الأمامية). */
    fun build(
        context: Context,
        title: String,
        artist: String,
        playing: Boolean,
        artwork: Bitmap?,
        sessionToken: MediaSessionCompat.Token? = null
    ): Notification {
        ensureChannel(context)

        fun actionIntent(code: Int, action: String): PendingIntent {
            val intent = Intent(context, MediaActionReceiver::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, 7, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_safa)
            .setContentTitle(title.ifBlank { "Sound ASO" })
            .setContentText(if (artist.isBlank()) context.getString(R.string.notif_now_playing) else artist)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                R.drawable.ic_stat_prev, "السابق",
                actionIntent(1, PlayerBus.ACTION_PREVIOUS)
            )
            .addAction(
                if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play,
                if (playing) "إيقاف مؤقت" else "تشغيل",
                actionIntent(2, PlayerBus.ACTION_PLAY_PAUSE)
            )
            .addAction(
                R.drawable.ic_stat_next, "التالي",
                actionIntent(3, PlayerBus.ACTION_NEXT)
            )
            .addAction(
                R.drawable.ic_stat_stop, "إيقاف",
                actionIntent(4, PlayerBus.ACTION_STOP)
            )

        if (artwork != null) {
            builder.setLargeIcon(artwork)
        }

        // MediaStyle هو الفرق بين إشعار عادي ولوحة مشغّل حقيقية: الغلاف،
        // العنوان والفنان، وأزرار سابق/تشغيل/التالي ظاهرة في الأشرطة الضيقة
        // وشاشة القفل. زر الإيقاف يفضل ظاهر في النسخة الموسّعة.
        val mediaStyle = MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        if (sessionToken != null) {
            mediaStyle.setMediaSession(sessionToken)
        }
        builder.setStyle(mediaStyle)

        return builder.build()
    }
}
