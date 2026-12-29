package com.safa.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject

/**
 * أغنية من مكتبة الجهاز — نموذج المشغّل الكامل.
 * @param path مسار الملف إن توفر (للبحث عن ملف كلمات .lrc مجاور)
 */
data class MusicTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val path: String? = null,
    val dateAddedSec: Long = 0,
    val sizeBytes: Long = 0
) {
    val durationSec: Int get() = (durationMs / 1000).toInt()
    val searchKey: String get() = "$title $artist $album".lowercase()
}

/**
 * مكتبة الموسيقى السريعة.
 *
 * القراءة السريعة بتيجي من ٣ حاجات:
 * 1) استعلام MediaStore واحد بـ projection خفيف (من غير لمس كل ملف).
 * 2) كاش محفوظ على الجهاز — التطبيق بيفتح على القائمة فوراً من الكاش،
 *    وبعدين بيحدّث في الخلفية.
 * 3) مصغّرات غلاف مخزّنة في LruCache بالذاكرة (مش بنقرأ retriever لكل صف).
 */
object MusicLibrary {

    private const val PREFS = "safa_music_cache"
    private const val KEY_TRACKS = "tracks_json"

    // ذاكرة مصغّرات: 24MB كحد أقصى
    private val thumbCache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }

    /** مسح كامل وسريع لكل أغاني الجهاز. يُستدعى على Dispatchers.IO. */
    fun scan(context: Context): List<MusicTrack> {
        val tracks = mutableListOf<MusicTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA
        )

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            MediaStore.Audio.Media.IS_MUSIC + " != 0",
            null,
            MediaStore.Audio.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                )
                tracks += MusicTrack(
                    id = id,
                    title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "أغنية بدون اسم",
                    artist = c.getString(artistCol)?.takeIf { it.isNotBlank() } ?: "فنان معروف؟",
                    album = c.getString(albumCol) ?: "",
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durCol),
                    uri = uri,
                    path = if (dataCol >= 0) c.getString(dataCol) else null,
                    dateAddedSec = c.getLong(addedCol),
                    sizeBytes = if (c.isNull(sizeCol)) 0L else c.getLong(sizeCol)
                )
            }
        }
        return tracks
    }

    // ----------------------------------------------------------------------
    // الكاش المحلي (فتح فوري عند الإقلاع)
    // ----------------------------------------------------------------------
    fun saveCache(context: Context, tracks: List<MusicTrack>) {
        try {
            val arr = JSONArray()
            tracks.forEach { t ->
                val o = JSONObject()
                o.put("id", t.id)
                o.put("title", t.title)
                o.put("artist", t.artist)
                o.put("album", t.album)
                o.put("albumId", t.albumId)
                o.put("durationMs", t.durationMs)
                o.put("path", t.path ?: "")
                o.put("dateAdded", t.dateAddedSec)
                o.put("size", t.sizeBytes)
                arr.put(o)
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_TRACKS, arr.toString())
                .apply()
        } catch (_: Exception) {
            // الكاش تحسين اختياري — فشله لا يوقف التطبيق أبداً
        }
    }

    fun loadCache(context: Context): List<MusicTrack> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TRACKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<MusicTrack>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optLong("id")
                out += MusicTrack(
                    id = id,
                    title = o.optString("title", "أغنية"),
                    artist = o.optString("artist", ""),
                    album = o.optString("album", ""),
                    albumId = o.optLong("albumId", -1),
                    durationMs = o.optLong("durationMs"),
                    uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                    ),
                    path = o.optString("path").ifBlank { null },
                    dateAddedSec = o.optLong("dateAdded"),
                    sizeBytes = o.optLong("size")
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ----------------------------------------------------------------------
    // مصغّرات الغلاف (مخزّنة وسريعة)
    // ----------------------------------------------------------------------
    /**
     * غلاف أغنية بحجم تقريبي. النتائج مخزّنة في الذاكرة حسب الـ [sizePx].
     * على Android 10+ بيستخدم loadThumbnail السريع؛ أقل من كده بيقرأ الصورة
     * المدمجة كاحتياطي. يُستدعى في الخلفية.
     */
    fun thumbnail(context: Context, track: MusicTrack, sizePx: Int = 144): Bitmap? {
        val key = "${track.id}:$sizePx"
        thumbCache.get(key)?.let { return it }

        val bmp: Bitmap? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(
                    track.uri, Size(sizePx, sizePx), null
                )
            } else {
                loadEmbeddedThumbnail(context, track.uri, sizePx)
            }
        } catch (_: Exception) {
            try {
                loadEmbeddedThumbnail(context, track.uri, sizePx)
            } catch (_: Exception) {
                null
            }
        }
        if (bmp != null) thumbCache.put(key, bmp)
        return bmp
    }

    private fun loadEmbeddedThumbnail(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            while (opts.outWidth / (sample * 2) >= sizePx && opts.outHeight / (sample * 2) >= sizePx) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}
