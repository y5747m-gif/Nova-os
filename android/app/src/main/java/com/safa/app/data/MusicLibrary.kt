package com.safa.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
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
            null,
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
     * غلاف أغنية بحجم تقريبي — مصدره الموحّد [ArtworkLoader] (غلاف مدمج +
     * غلاف ألبوم من MediaStore + كاش)، عشان نفس الصورة تظهر في الواجهة
     * وإشعار لوحة التحكم والويدجت وشاشة القفل. يُستدعى في الخلفية.
     */
    fun thumbnail(context: Context, track: MusicTrack, sizePx: Int = 144): Bitmap? =
        ArtworkLoader.load(context, track, sizePx)
}
