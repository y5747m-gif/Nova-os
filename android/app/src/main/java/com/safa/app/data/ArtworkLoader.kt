package com.safa.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size

/**
 * مصدر واحد لغلاف الأغنية المشغّلة في كل مكان: قائمة الأغاني، المشغّل،
 * إشعار لوحة التحكم، ويدجت الشاشة الرئيسية، وشاشة القفل (MediaSession).
 *
 * بيجرّب الغلاف المدمج في ملف الأغنية أولاً، وبعدين غلاف الألبوم من
 * MediaStore، مع كاش في الذاكرة عشان ما نقرأش نفس الصورة كل مرة تتحدّث
 * فيها الحالة (تشغيل/إيقاف/تقدّم).
 */
object ArtworkLoader {
    private const val ALBUM_ART_URI = "content://media/external/audio/albumart"

    // ١٦ ميجابايت بدلاً من ٣٢ — نفس جودة الأغلفة مع حد أقل لذاكرة التطبيق.
    private val cache = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** URI حقيقي لصورة غلاف الألبوم (يُستخدم في MediaItem وMediaSession لشاشة القفل). */
    fun artworkUri(track: MusicTrack): Uri? =
        if (track.albumId > 0) ContentUris.withAppendedId(Uri.parse(ALBUM_ART_URI), track.albumId)
        else null

    fun artworkUri(albumId: Long): Uri? =
        if (albumId > 0) ContentUris.withAppendedId(Uri.parse(ALBUM_ART_URI), albumId)
        else null

    /** يفرّغ كاش أغنية محذوفة من الجهاز. */
    fun forget(trackId: Long) {
        synchronized(cache) {
            val keys = cache.snapshot().keys.filter { it.startsWith("$trackId:") }
            keys.forEach { cache.remove(it) }
        }
    }

    /**
     * تحميل غلاف بحجم تقريبي [sizePx]. يُستدعى على Dispatchers.IO.
     * بيرجع null لو الأغنية مفيهاش غلاف (الواجهة تعرض أيقونة بديلة).
     */
    fun load(context: Context, track: MusicTrack, sizePx: Int = 256): Bitmap? {
        val key = "${track.id}:$sizePx"
        cache.get(key)?.let { return it }

        val albumArtUri = artworkUri(track)
        val loaded: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // loadThumbnail على ملف الصوت بيفكّ الغلاف المدمج بكفاءة عالية
            fromThumbnail(context, track.uri, sizePx)
                ?: albumArtUri?.let { fromThumbnail(context, it, sizePx) }
        } else {
            // قبل Android 10: نقرأ الصورة المدمجة عبر MediaMetadataRetriever
            fromEmbedded(context, track.uri, sizePx)
                ?: albumArtUri?.let { fromAlbumArtStream(context, it, sizePx) }
        }
        // مشاركة الغلاف اللي حمّلته الخدمة لو مفيش مصدر تاني
        val result: Bitmap? = loaded
            ?: PlayerNotifier.cachedArt.takeIf { PlayerNotifier.cachedArtKey == track.id.toString() }
        if (result != null) cache.put(key, result)
        return result
    }

    private fun fromThumbnail(context: Context, uri: Uri, sizePx: Int): Bitmap? = try {
        context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
    } catch (_: Exception) {
        null
    }

    private fun fromAlbumArtStream(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) {
                sample *= 2
            }
            context.contentResolver.openInputStream(uri)?.use { again ->
                BitmapFactory.decodeStream(
                    again, null, BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fromEmbedded(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) {
                sample *= 2
            }
            BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    /** قصّ مربع بحواف دائرية للويدجت وإشعار لوحة التحكم (RemoteViews ما بيدعمش clip). */
    fun rounded(bitmap: Bitmap, radiusPx: Float): Bitmap {
        val side = minOf(bitmap.width, bitmap.height)
        if (side <= 0) return bitmap
        val left = (bitmap.width - side) / 2
        val top = (bitmap.height - side) / 2
        return try {
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = RectF(0f, 0f, side.toFloat(), side.toFloat())
            canvas.drawRoundRect(rect, radiusPx, radiusPx, paint)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(bitmap, Rect(left, top, left + side, top + side), rect, paint)
            paint.xfermode = null
            out
        } catch (_: Exception) {
            bitmap
        }
    }
}
