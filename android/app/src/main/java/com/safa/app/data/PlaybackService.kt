package com.safa.app.data

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.content.ContextCompat
import com.safa.app.MainActivity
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
 * القائمة تخلص أو المستخدم يدوس «إيقاف» في الإشعار. الخدمة بتشيل كمان
 * MediaSessionCompat عشان لوحة التحكم تظهر على شاشة القفل وأزرار النظام.
 */
class PlaybackService : Service() {

    companion object {
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_ARTIST = "extra_artist"
        private const val EXTRA_ALBUM = "extra_album"
        private const val EXTRA_PLAYING = "extra_playing"
        private const val EXTRA_TRACK_ID = "extra_track_id"
        private const val EXTRA_ALBUM_ID = "extra_album_id"
        private const val EXTRA_DURATION_MS = "extra_duration_ms"
        private const val EXTRA_POSITION_MS = "extra_position_ms"
        private const val EXTRA_URI = "extra_uri"

        @Volatile
        private var running = false

        fun isRunning(): Boolean = running

        /**
         * يحدّث حالة الخدمة (تبدأها لو لسه مش شغالة). آمنة لأي وقت:
         * أي فشل (قيود بدء من الخلفية) بيتلحق بهدوء — المحرك هيحاول تاني
         * مع التغيير الجاي، والتطبيق في المقدمة بيضمن البدء.
         */
        fun update(context: Context, track: MusicTrack, playing: Boolean) {
            val engine = PlayerBus.engine ?: PlayerHolder.engine
            val position = engine?.state?.value
                ?.takeIf { it.currentTrackId == track.id }
                ?.positionMs ?: 0L
            val intent = Intent(context, PlaybackService::class.java).apply {
                putExtra(EXTRA_TITLE, track.title)
                putExtra(EXTRA_ARTIST, track.artist)
                putExtra(EXTRA_ALBUM, track.album)
                putExtra(EXTRA_PLAYING, playing)
                putExtra(EXTRA_TRACK_ID, track.id)
                putExtra(EXTRA_ALBUM_ID, track.albumId)
                putExtra(EXTRA_DURATION_MS, track.durationMs)
                putExtra(EXTRA_POSITION_MS, position)
                putExtra(EXTRA_URI, track.uri.toString())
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
    private lateinit var mediaSession: MediaSessionCompat
    private var lastTitle: String = ""
    private var lastArtist: String = ""
    private var lastAlbum: String = ""
    private var lastPlaying: Boolean = true
    private var lastTrackId: Long = -1L
    private var lastAlbumId: Long = -1L
    private var lastDurationMs: Long = 0L
    private var lastPositionMs: Long = 0L
    private var lastUri: String? = null
    private var lastArtKey: String? = null
    /** الأغنية الحالية كاملة — عشان تحميل الغلاف يقدر يستخدم نفس مصدر الواجهة (ArtworkLoader). */
    private var lastTrack: MusicTrack? = null
    @Volatile private var destroyed = false
    /** Wake lock جزئي أثناء التشغيل: يمنع النظام يجمّد المعالج فيمنع القطع. */
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        // قفل استيقاظ جزئي — بيتفعّل بس وقت التشغيل ويتحرر أول ما نقف،
        // عشان القوائم تكرر وتوصل لآخر أغنية من غير ما النظام يقطع الصوت.
        wakeLock = try {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SoundASO:playback").apply {
                setReferenceCounted(false)
            }
        } catch (_: Exception) {
            null
        }
        mediaSession = MediaSessionCompat(this, "SoundASO_Playback").apply {
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            val openIntent = Intent(this@PlaybackService, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            setSessionActivity(
                PendingIntent.getActivity(
                    this@PlaybackService,
                    7,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    playerEngine().play()
                }

                override fun onPause() {
                    playerEngine().pause()
                }

                override fun onSkipToNext() {
                    playerEngine().next()
                }

                override fun onSkipToPrevious() {
                    playerEngine().previous()
                }

                override fun onSeekTo(position: Long) {
                    val engine = playerEngine()
                    engine.seekTo(position)
                    lastPositionMs = position.coerceAtLeast(0L)
                    updateMediaSession(currentArtwork())
                }

                override fun onStop() {
                    PlayerBus.dispatch(this@PlaybackService, PlayerBus.ACTION_STOP)
                }
            })
            isActive = true
        }
    }

    private fun playerEngine() =
        PlayerBus.engine ?: PlayerHolder.engine ?: PlayerHolder.init(this)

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
            applyTrack(track, engine.player.isPlaying)
            updateWakeLock(engine.player.isPlaying)
            postForeground()
            maybeLoadArtwork(track)
            return START_STICKY
        }

        lastTitle = title
        lastArtist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
        lastAlbum = intent.getStringExtra(EXTRA_ALBUM) ?: ""
        lastPlaying = intent.getBooleanExtra(EXTRA_PLAYING, true)
        lastTrackId = intent.getLongExtra(EXTRA_TRACK_ID, -1L)
        lastAlbumId = intent.getLongExtra(EXTRA_ALBUM_ID, -1L)
        lastDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L)
        lastPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, 0L).coerceAtLeast(0L)
        lastUri = intent.getStringExtra(EXTRA_URI)
        lastTrack = MusicTrack(
            id = lastTrackId,
            title = lastTitle,
            artist = lastArtist,
            album = lastAlbum,
            albumId = lastAlbumId,
            durationMs = lastDurationMs,
            uri = Uri.parse(lastUri ?: ""),
        )

        postForeground()
        lastTrack?.let { maybeLoadArtwork(it) }
        return START_STICKY
    }

    private fun applyTrack(track: MusicTrack, playing: Boolean) {
        lastTitle = track.title
        lastArtist = track.artist
        lastAlbum = track.album
        lastPlaying = playing
        lastTrackId = track.id
        lastAlbumId = track.albumId
        lastDurationMs = track.durationMs
        lastUri = track.uri.toString()
        lastTrack = track
        lastPositionMs = (PlayerBus.engine ?: PlayerHolder.engine)?.state?.value
            ?.takeIf { it.currentTrackId == track.id }
            ?.positionMs ?: 0L
        updateWakeLock(playing)
    }

    /** يمسك/يفلت قفل الاستيقاظ حسب حالة التشغيل الحقيقية. */
    private fun updateWakeLock(playing: Boolean) {
        val lock = wakeLock ?: return
        try {
            if (playing && !lock.isHeld) {
                lock.acquire(2 * 60 * 60 * 1000L) // سقف أمان ساعتين
            } else if (!playing && lock.isHeld) {
                lock.release()
            }
        } catch (_: Exception) {
            // بعض الأجهزة ترفض القفل — التشغيل يفضل شغال عادي.
        }
    }

    /** آخر غلاف محفوظ للخدمة الحالية، لو لسه بيمثل نفس الأغنية. */
    private fun currentArtwork(): Bitmap? {
        val key = lastTrackId.toString()
        return PlayerNotifier.cachedArt.takeIf { PlayerNotifier.cachedArtKey == key }
    }

    /** ينشر الإشعار الحالي كإشعار أمامي (مع الغلاف المحفوظ لو متطابق). */
    private fun postForeground() {
        updateWakeLock(lastPlaying)
        val artwork = currentArtwork()
        updateMediaSession(artwork)
        val notification = PlayerNotifier.build(
            context = this,
            title = lastTitle,
            artist = lastArtist,
            playing = lastPlaying,
            artwork = artwork,
            sessionToken = if (::mediaSession.isInitialized) mediaSession.sessionToken else null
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
    }

    /**
     * بيغذي MediaSession بالعنوان والفنان والغلاف والمدة وحالة التشغيل.
     * ده بيخلّي شاشة القفل وأزرار البلوتوث تعرف الأغنية اللي بتشتغل فعلياً.
     */
    private fun updateMediaSession(artwork: Bitmap?) {
        if (!::mediaSession.isInitialized) return
        val engineState = (PlayerBus.engine ?: PlayerHolder.engine)?.state?.value
        val currentState = engineState?.takeIf { it.currentTrackId == lastTrackId }
        val position = currentState?.positionMs?.coerceAtLeast(0L) ?: lastPositionMs
        val duration = currentState?.durationMs?.takeIf { it > 0L } ?: lastDurationMs
        lastPositionMs = position

        val metadataBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, lastTitle)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, lastArtist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, lastAlbum)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, duration)
            // رابط غلاف الألبوم الحقيقي (مش ملف الصوت) عشان شاشة القفل تقدر تحمّله
            .putString(
                MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI,
                ArtworkLoader.artworkUri(lastAlbumId)?.toString().orEmpty()
            )
        if (artwork != null) {
            // نحط الغلاف في الحقلين: أندرويد 13+ شاشة القفل بتقرأ METADATA_KEY_ART
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, artwork)
            metadataBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ART, artwork)
        }

        val actions = PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SEEK_TO
        val playbackState = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(
                if (lastPlaying) PlaybackStateCompat.STATE_PLAYING
                else PlaybackStateCompat.STATE_PAUSED,
                position,
                1f,
                SystemClock.elapsedRealtime()
            )
            .build()

        try {
            mediaSession.setMetadata(metadataBuilder.build())
            mediaSession.setPlaybackState(playbackState)
        } catch (_: Exception) {
            // جلسة النظام اختيارية؛ إشعار المشغّل يفضل شغال حتى لو النظام رفضها
        }
    }

    /**
     * تحميل غلاف الأغنية في الخلفية مرة واحدة لكل أغنية ثم إعادة النشر.
     * بيستخدم [ArtworkLoader] (نفس مصدر المشغّل والويدجت): الغلاف المدمج في الملف
     * ثم غلاف الألبوم — فالإشعار وشاشة القفل بيعرضوا نفس الصورة.
     */
    private fun maybeLoadArtwork(track: MusicTrack) {
        val key = track.id.toString()
        if (track.id < 0 || key == lastArtKey) return
        lastArtKey = key
        scope.launch {
            val bmp = try {
                ArtworkLoader.load(this@PlaybackService, track, 512)
            } catch (_: Exception) {
                null
            }
            if (bmp != null && !destroyed) {
                PlayerNotifier.cachedArt = bmp
                PlayerNotifier.cachedArtKey = key
                if (lastTrackId == track.id) {
                    withContext(Dispatchers.Main) {
                        if (!destroyed) postForeground()
                    }
                }
            }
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
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
        scope.cancel()
        if (::mediaSession.isInitialized) {
            mediaSession.isActive = false
            mediaSession.release()
        }
        super.onDestroy()
    }
}
