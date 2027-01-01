package com.safa.app.data

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.media3.common.Player
import com.safa.app.MainActivity
import com.safa.app.R
import com.safa.app.ui.PlayerHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ===========================================================================
// ويدجت الشاشة الرئيسية — من 2.4.0 بقى فيه تلات مقاسات يختار منها المستخدم:
//   • المشغّل الكامل (4×2): غلاف + عنوان + شريط تقدّم + تحكم + تكرار وعشوائي.
//   • المصغّر (2×1): غلاف + عنوان + تشغيل/التالي.
//   • الاستوديو (2×2): اختصارات سريعة (ريمكس · تشغيل · التالي · القوائم).
// وكلها بتتحدّث مع أي تغيير في المشغّل، وبتثبّت من جوه التطبيق بضغطة واحدة.
// ===========================================================================

/** نتيجة محاولة تثبيت ويدجت على الشاشة الرئيسية. */
enum class WidgetPinResult { PINNED, REQUESTED, UNSUPPORTED, FAILED }

/** تعريف ويدجت واحد متاح في التطبيق. */
data class WidgetKind(
    val provider: Class<out AppWidgetProvider>,
    val title: String,
    val subtitle: String,
    val sizeLabel: String
)

/**
 * منطق الويدجت المشترك: بناء الواجهة من حالة المشغّل، وتحديث كل النسخ،
 * وتثبيت ويدجت جديد على الشاشة الرئيسية (Android 8+).
 */
object Widgets {

    val kinds: List<WidgetKind> = listOf(
        WidgetKind(
            provider = PlayerWidget::class.java,
            title = "المشغّل الكامل",
            subtitle = "غلاف وشريط تقدّم وأزرار التكرار والعشوائي — كل التحكم من الشاشة الرئيسية.",
            sizeLabel = "4×2"
        ),
        WidgetKind(
            provider = CompactPlayerWidget::class.java,
            title = "المصغّر",
            subtitle = "أصغر ويدجت: غلاف واسم الأغنية وزر تشغيل وزر تالي.",
            sizeLabel = "2×1"
        ),
        WidgetKind(
            provider = StudioWidget::class.java,
            title = "الاستوديو السريع",
            subtitle = "أربع اختصارات: استوديو الريمكس، تشغيل/إيقاف، التالي، والقوائم.",
            sizeLabel = "2×2"
        )
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedArt: Bitmap? = null

    @Volatile
    private var cachedArtKey: String? = null

    @Volatile
    private var artRequestKey: String? = null

    // ----------------------------------------------------------------------
    // التثبيت من جوه التطبيق
    // ----------------------------------------------------------------------
    /** يطلب من الـLauncher تثبيت الويدجت (Android 8+ بيدعم الطلب ده). */
    fun pin(context: Context, kind: WidgetKind): WidgetPinResult {
        val manager = AppWidgetManager.getInstance(context)
        return try {
            if (!manager.isRequestPinAppWidgetSupported) {
                return WidgetPinResult.UNSUPPORTED
            }
            val requested = manager.requestPinAppWidget(
                ComponentName(context, kind.provider),
                null,
                null
            )
            if (requested) WidgetPinResult.REQUESTED else WidgetPinResult.UNSUPPORTED
        } catch (_: Exception) {
            WidgetPinResult.FAILED
        }
    }

    // ----------------------------------------------------------------------
    // التحديث
    // ----------------------------------------------------------------------
    /** يحدّث كل نسخ الويدجتات المثبتة بالحالة الحالية (تشغيل/تكرار/غلاف). */
    fun updateAll(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val engine = PlayerBus.engine ?: PlayerHolder.engine
        val state = engine?.state?.value
        val track = engine?.currentTrack()
        val playing = engine?.player?.isPlaying ?: false
        val position = engine?.player?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val duration = engine?.player?.duration?.takeIf { it > 0L }
            ?: track?.durationMs ?: 0L
        val artKey = track?.id?.toString()
        val artwork = if (artKey != null && artKey == cachedArtKey) cachedArt else null
        val shuffle = state?.shuffle ?: false
        val repeatMode = state?.repeatMode ?: Player.REPEAT_MODE_ALL

        val title = track?.title?.ifBlank { "Sound ASO" } ?: "Sound ASO"
        val artist = track?.artist?.ifBlank { "مشغّل موسيقى على جهازك" }
            ?: "مشغّل موسيقى على جهازك"
        val progress = if (duration > 0L) {
            ((position.toFloat() / duration.toFloat()) * 100f).toInt().coerceIn(0, 100)
        } else 0

        publish(
            app, manager, PlayerWidget::class.java, R.layout.widget_player
        ) { views ->
            applyArt(app, views, R.id.widget_art, artwork)
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_artist, artist)
            views.setImageViewResource(
                R.id.widget_play,
                if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play
            )
            views.setProgressBar(R.id.widget_progress, 100, progress, false)
            tint(
                views, R.id.widget_shuffle,
                if (shuffle) ACCENT else IDLE
            )
            tint(
                views, R.id.widget_repeat,
                if (repeatMode != Player.REPEAT_MODE_OFF) ACCENT else IDLE
            )
            views.setImageViewResource(
                R.id.widget_repeat,
                if (repeatMode == Player.REPEAT_MODE_ONE) {
                    R.drawable.ic_stat_repeat_one
                } else {
                    R.drawable.ic_stat_repeat
                }
            )
            bindFullControls(app, views)
        }

        publish(
            app, manager, CompactPlayerWidget::class.java, R.layout.widget_compact
        ) { views ->
            applyArt(app, views, R.id.widget_compact_art, artwork, compact = true)
            views.setTextViewText(R.id.widget_compact_title, title)
            views.setTextViewText(R.id.widget_compact_artist, artist)
            views.setImageViewResource(
                R.id.widget_compact_play,
                if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play
            )
            views.setOnClickPendingIntent(
                R.id.widget_compact_play,
                broadcast(app, 31, PlayerBus.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_compact_next,
                broadcast(app, 32, PlayerBus.ACTION_NEXT)
            )
            val open = openApp(app, 33)
            views.setOnClickPendingIntent(R.id.widget_compact_root, open)
            views.setOnClickPendingIntent(R.id.widget_compact_art, open)
            views.setOnClickPendingIntent(R.id.widget_compact_title, open)
        }

        publish(
            app, manager, StudioWidget::class.java, R.layout.widget_studio
        ) { views ->
            views.setTextViewText(
                R.id.widget_studio_title,
                if (playing) "بيُشغَّل: $title" else "الاستوديو جاهز"
            )
            views.setImageViewResource(
                R.id.widget_studio_play_icon,
                if (playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play
            )
            views.setOnClickPendingIntent(
                R.id.widget_studio_remix,
                openApp(app, 41, openRemix = true)
            )
            views.setOnClickPendingIntent(
                R.id.widget_studio_play,
                broadcast(app, 42, PlayerBus.ACTION_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_studio_next,
                broadcast(app, 43, PlayerBus.ACTION_NEXT)
            )
            views.setOnClickPendingIntent(
                R.id.widget_studio_playlists,
                openApp(app, 44, openPlaylists = true)
            )
        }

        // تحميل الغلاف في الخلفية ثم تحديث تاني — عشان الويدجت يبقى فيه صورة.
        if (track == null || artKey == null) {
            cachedArt = null
            cachedArtKey = null
            artRequestKey = null
            return
        }
        if (artKey == artRequestKey || artwork != null) return
        artRequestKey = artKey
        val trackId = track.id
        scope.launch {
            val bmp = try {
                PlayerNotifier.cachedArt.takeIf { PlayerNotifier.cachedArtKey == artKey }
                    ?: ArtworkLoader.load(app, track, 256)?.let { ArtworkLoader.rounded(it, 28f) }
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
            PlayerNotifier.cachedArt = bmp
            PlayerNotifier.cachedArtKey = artKey
            withContext(Dispatchers.Main) {
                val current = (PlayerBus.engine ?: PlayerHolder.engine)?.currentTrack()
                if (current?.id == trackId) updateAll(app)
            }
        }
    }

    private fun publish(
        context: Context,
        manager: AppWidgetManager,
        provider: Class<out AppWidgetProvider>,
        layout: Int,
        bind: (RemoteViews) -> Unit
    ) {
        val ids = try {
            manager.getAppWidgetIds(ComponentName(context, provider))
        } catch (_: Exception) {
            IntArray(0)
        }
        if (ids.isEmpty()) return
        val views = RemoteViews(context.packageName, layout)
        try {
            bind(views)
            manager.updateAppWidget(ids, views)
        } catch (_: Exception) {
            // ويدجت اتشال من الشاشة أو نسخة أندرويد غير متوافقة — ما نكسرش التطبيق
        }
    }

    private fun bindFullControls(context: Context, views: RemoteViews) {
        views.setOnClickPendingIntent(
            R.id.widget_prev, broadcast(context, 11, PlayerBus.ACTION_PREVIOUS)
        )
        views.setOnClickPendingIntent(
            R.id.widget_play, broadcast(context, 12, PlayerBus.ACTION_PLAY_PAUSE)
        )
        views.setOnClickPendingIntent(
            R.id.widget_next, broadcast(context, 13, PlayerBus.ACTION_NEXT)
        )
        views.setOnClickPendingIntent(
            R.id.widget_shuffle, broadcast(context, 14, PlayerBus.ACTION_SHUFFLE)
        )
        views.setOnClickPendingIntent(
            R.id.widget_repeat, broadcast(context, 15, PlayerBus.ACTION_REPEAT)
        )
        val open = openApp(context, 21)
        views.setOnClickPendingIntent(R.id.widget_root, open)
        views.setOnClickPendingIntent(R.id.widget_art, open)
        views.setOnClickPendingIntent(R.id.widget_title, open)
        views.setOnClickPendingIntent(R.id.widget_artist, open)
        views.setOnClickPendingIntent(R.id.widget_progress, open)
    }

    /** يحط الغلاف لو متاح، وإلا أيقونة التطبيق — من غير أي NullPointer. */
    private fun applyArt(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        art: Bitmap?,
        compact: Boolean = false
    ) {
        val bitmap = art ?: placeholder(context)
        if (bitmap != null) {
            views.setImageViewBitmap(viewId, bitmap)
        } else {
            views.setImageViewResource(viewId, R.drawable.ic_stat_safa)
        }
        if (compact) {
            // نفس المسار للويدجت المصغّر — الغلاف بيتملى من نفس الكاش
        }
    }

    private fun tint(views: RemoteViews, viewId: Int, color: Int) {
        try {
            views.setInt(viewId, "setColorFilter", color)
        } catch (_: Exception) {
            // بعض الواجهات القديمة ما بتدعمش الفلتر — النتيجة لون افتراضي فقط
        }
    }

    private fun placeholder(context: Context): Bitmap? = cachedArt ?: runCatching {
        android.graphics.BitmapFactory.decodeResource(
            context.resources, R.drawable.ic_stat_safa
        )
    }.getOrNull()

    private fun broadcast(context: Context, code: Int, action: String): PendingIntent {
        val intent = Intent(context, MediaActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun openApp(
        context: Context,
        code: Int,
        openRemix: Boolean = false,
        openPlaylists: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openRemix) putExtra(MainActivity.EXTRA_OPEN_STUDIO, true)
            if (openPlaylists) putExtra(MainActivity.EXTRA_OPEN_PLAYLISTS, true)
        }
        return PendingIntent.getActivity(
            context, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private const val ACCENT = 0xFFD8B4FE.toInt()
    private const val IDLE = 0xFFBDB2D1.toInt()
}

/**
 * ويدجت المشغّل الكامل (4×2): غلاف + عنوان + شريط تقدّم + سابق/تشغيل/تالي
 * + عشوائي + تكرار. بيتحدّث مع كل تغيير في المشغّل.
 */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        Widgets.updateAll(context)
    }

    override fun onEnabled(context: Context) {
        Widgets.updateAll(context)
    }

    companion object {
        /** توافق مع الكود القديم: أي طلب تحديث بيمر على [Widgets.updateAll]. */
        fun updateAll(context: Context) = Widgets.updateAll(context)
    }
}

/** ويدجت مصغّر (2×1): غلاف + اسم + تشغيل/تالي. */
class CompactPlayerWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        Widgets.updateAll(context)
    }
}

/** ويدجت الاستوديو (2×2): اختصارات الريمكس والتشغيل والقوائم. */
class StudioWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        Widgets.updateAll(context)
    }
}
