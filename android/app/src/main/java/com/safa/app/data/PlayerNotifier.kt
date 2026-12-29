package com.safa.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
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

    @Volatile
    var engine: PlayerEngine? = null
}

class MediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val engine = PlayerBus.engine ?: PlayerHolder.engine ?: return
        when (intent.action) {
            PlayerBus.ACTION_PLAY_PAUSE -> engine.togglePlayPause()
            PlayerBus.ACTION_NEXT -> engine.next()
            PlayerBus.ACTION_PREVIOUS -> engine.previous()
            PlayerBus.ACTION_STOP -> {
                engine.pause()
                PlayerNotifier.cancel(context)
            }
        }
    }
}

/**
 * إشعار المشغّل المستمر مع أزرار تحكم — زي أي مشغّل موسيقى محترف.
 */
object PlayerNotifier {
    private const val CHANNEL_ID = "soundaso_playback"
    private const val NOTIFICATION_ID = 4201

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

    /** تحديث/إظهار الإشعار بالحالة الحالية. */
    fun update(context: Context, title: String, artist: String, playing: Boolean) {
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
            .setOngoing(playing)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                R.drawable.ic_stat_safa, "السابق",
                actionIntent(1, PlayerBus.ACTION_PREVIOUS)
            )
            .addAction(
                R.drawable.ic_stat_safa,
                if (playing) "إيقاف مؤقت" else "تشغيل",
                actionIntent(2, PlayerBus.ACTION_PLAY_PAUSE)
            )
            .addAction(
                R.drawable.ic_stat_safa, "التالي",
                actionIntent(3, PlayerBus.ACTION_NEXT)
            )
            .addAction(
                R.drawable.ic_stat_safa, "إيقاف",
                actionIntent(4, PlayerBus.ACTION_STOP)
            )

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // إذن الإشعارات غير ممنوح — المشغّل يفضل شغال جوه التطبيق عادي
        }
    }

    fun cancel(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        } catch (_: Exception) {
            // لا شيء
        }
    }
}
