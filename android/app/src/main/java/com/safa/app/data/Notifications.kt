package com.safa.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.safa.app.MainActivity
import com.safa.app.R

/**
 * إشعارات صَفا — أهمها: «خلصنا فصل الأغنية» عند انتهاء الفصل في الخلفية.
 */
object Notifications {
    private const val CHANNEL_ID = "safa_done"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_done),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notif_channel_done_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    /** إشعار اكتمال الفصل (يفتح التطبيق عند الضغط). */
    fun notifyDone(context: Context, title: String) {
        ensureChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, title.hashCode(), openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_safa)
            .setContentTitle(context.getString(R.string.notif_done_title))
            .setContentText("$title — ${context.getString(R.string.notif_done_text)}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "$title\n${context.getString(R.string.notif_done_text)}"
            ))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(title.hashCode(), notification)
        } catch (_: SecurityException) {
            // إذن الإشعارات غير ممنوح (Android 13+) — نكتفي بظهور النتيجة داخل التطبيق
        }
    }
}
