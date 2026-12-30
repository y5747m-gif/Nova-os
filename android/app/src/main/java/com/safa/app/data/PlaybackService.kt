package com.safa.app.data

import android.app.Service
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Size
import androidx.core.content.ContextCompat
import com.safa.app.ui.PlayerHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * خدمة التشغيل الأمامية (Foreground Service من نوع mediaPlayback).
 *
 * دي اللي بتخلي إشعار المشغّل «مثبّت» بجد: طول ما فيه أغنية شغالة العملية
 * محمية من قتل النظام (ومن مُوفّرات البطارية) فالإشعار والتشغيل بيكملوا
 * حتى والتطبيق مقفول أو الشاشة مطفية — زي المشغّلات المدفوعة بالظبط.
 *
 * المحرك (PlayerEngine) بيكلّم [update] مع كل تغيير حالة، و[stop] لما
 * القائمة تخلص أو المستخدم يدوس «إيقاف» في الإشعار.
 */
class PlaybackService : Service() {

    companion object {
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_PLAYING = "extra_playing"
        private const val EXTRA_TRACK_ID = "extra_track_id"
        private const val EXTRA_ALBUM_ID = "extra_album_id"

        @Volatile
        private var running = false

        fun isRunning(): Boolean = running

        /**
         * يحدّث حالة الخدمة (تبدأها لو لسه مش شغالة). آمنة لأي وقت:
         * أي فشل (قيود بدء من الخلفية) بيتلحق بهدوء — المحرك هيحاول تاني
         * مع التغيير الجاي، والتطبيق في المقدمة بيضمن البدء.
         */
        fun update(context: Context, track: MusicTrack, playing: Boolean) {
            val intent = Intent(context, PlaybackService::class.java).apply {
                putExtra(EXTRA_TITLE, track.title)
                putExtra(EXTRA_ARTIST, track.artist)
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_TRACK_ID, track.id)
                putExtra(EXTRA_ALBUM_ID, track.albumId)
            }
            try {
                if (!running) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // قيود النظام على بدء خدمة من الخلفية — بنحاول تاني مع أول تحديث جاي
            }
        }

        /** يوقف الإشعار والخدمة (نهاية القائمة أو طلب المستخدم). */
        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, PlaybackService::class.java))
            } catch (_: Exception) { /* لا شيء */ }
            running = false
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastTitle: String = ""
    private var lastArtist: String = ""
    private var lastPlaying: Boolean = true
    private var lastTrackId: Long = -1L
    private var lastArtKey: String? = null
    @Volatile private var destroyed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        running = true
        val title = intent?.getStringExtra(EXTRA_TITLE)
        if (title == null) {
            // إعادة تشغيل لاصقة من النظام من غير بيانات — نرجع لحالة المحرك الحالية
            val engine = PlayerBus.engine ?: PlayerHolder.engine
            val track = engine?.currentTrack()
            if (track == null || engine == null) {
                stopSelf()
                return START_NOT_STICKY
            }
            lastTitle = track.title
            lastArtist = track.artist
            lastPlaying = engine.player.isPlaying
            lastTrackId = track.id
            postForeground(track.albumId)
            maybeLoadArtwork(track.id, track.albumId)
            return START_STICKY
        }

        lastTitle = title
        lastArtist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
        lastPlaying = intent.getBooleanExtra(EXTRA_PLAYING, true)
        lastTrackId = intent.getLongExtra(EXTRA_TRACK_ID, -1L)
        val albumId = intent.getLongExtra(EXTRA_ALBUM_ID, -1L)

        postForeground(albumId)
        maybeLoadArtwork(lastTrackId, albumId)
        return START_STICKY
    }

    /** ينشر الإشعار الحالي كإشعار أمامي (مع الغلاف المحفوظ لو متطابق). */
    private fun postForeground(albumId: Long) {
        val key = lastTrackId.toString()
        val artwork = PlayerNotifier.cachedArt.takeIf { PlayerNotifier.cachedArtKey == key }
        val notification = PlayerNotifier.build(
            context = this,
            title = lastTitle,
            artist = lastArtist,
            playing = lastPlaying,
            artwork = artwork
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PlayerNotifier.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(PlayerNotifier.NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            try {
                startForeground(PlayerNotifier.NOTIFICATION_ID, notification)
            } catch (_: Exception) { /* الإشعارات مقفولة من النظام */ }
        }
        // albumId مش مستخدم هنا مباشرة — الغلاف بيتحمّل في maybeLoadArtwork
        albumId.hashCode()
    }

    /** تحميل غلاف الألبوم في الخلفية مرة واحدة لكل أغنية ثم إعادة النشر. */
    private fun maybeLoadArtwork(trackId: Long, albumId: Long) {
        val key = trackId.toString()
        if (trackId < 0 || key == lastArtKey) return
        lastArtKey = key
        scope.launch {
            val bmp = loadAlbumArt(albumId)
            if (bmp != null && !destroyed) {
                PlayerNotifier.cachedArt = bmp
                PlayerNotifier.cachedArtKey = key
                if (lastTrackId == trackId) {
                    withContext(Dispatchers.Main) {
                        if (!destroyed) postForeground(albumId)
                    }
                }
            }
        }
    }

    /** غلاف الألبوم من MediaStore بحجم إشعار (~512px) — سريع ومخزّن من النظام. */
    private fun loadAlbumArt(albumId: Long): Bitmap? {
        if (albumId <= 0) return null
        val uri: Uri = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"), albumId
        )
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentResolver.loadThumbnail(uri, Size(512, 512), null)
            } else {
                contentResolver.openInputStream(uri)?.use { input ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeStream(input, null, opts)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // المستخدم مسح التطبيق من المستخدَمة الأخيرة — التشغيل بيكمّل عادي
        // (السلوك المتوقع في أي مشغّل موسيقى محترف). لا نعمل شيء هنا.
        @Suppress("UNUSED_EXPRESSION")
        SystemClock.uptimeMillis()
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        scope.cancel()
        super.onDestroy()
    }
}
