package com.safa.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build

/** أغنية من مكتبة الجهاز. */
data class DeviceSong(
    val id: Long,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val uri: Uri,
    val albumId: Long = -1L
) {
    val durationSec: Int get() = (durationMs / 1000).toInt()
}

object SongRepository {

    /** هل عندنا إذن قراءة الصوت؟ (Android 13+: READ_MEDIA_AUDIO، أقل: READ_EXTERNAL_STORAGE) */
    fun hasAudioPermission(context: Context): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    /**
     * قراءة كل الأغاني من الجهاز عبر MediaStore.
     * الإسقاط والاستعلام كما هو مطلوب — وبعدين نبني Uri من الـ _ID للوصول الآمن،
     * ونجيب غلاف الألبوم من الـ Uri نفسه (MediaMetadataRetriever).
     */
    fun loadDeviceSongs(context: Context): List<DeviceSong> {
        val songs = mutableListOf<DeviceSong>()

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA
        )

        val cursor = context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection, MediaStore.Audio.Media.IS_MUSIC + " != 0",
            null, MediaStore.Audio.Media.TITLE + " ASC"
        )

        cursor?.use {
            val idCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val durationCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

            while (it.moveToNext()) {
                val id = it.getLong(idCol)
                val uri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                )
                songs += DeviceSong(
                    id = id,
                    title = it.getString(titleCol)?.takeIf { s -> s.isNotBlank() } ?: "أغنية بدون اسم",
                    artist = it.getString(artistCol)?.takeIf { s -> s.isNotBlank() } ?: "فنان معروف؟",
                    durationMs = it.getLong(durationCol),
                    uri = uri
                )
            }
        }
        return songs
    }

    /** غلاف الأغنية المدمج (إن وجد) — يُستدعى في الخلفية. */
    fun loadCoverArt(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture
            if (bytes != null && bytes.isNotEmpty()) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else null
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    /** معلومات ملف عام (من منتقي الملفات أو مشاركة) — اسم وحجم ومدة تقريبية. */
    fun fileInfo(context: Context, uri: Uri): FileMeta {
        var name = "أغنية"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) c.getString(nameIdx)?.let { name = it }
                if (sizeIdx >= 0) size = c.getLong(sizeIdx)
            }
        }
        // مدة تقريبية من الحجم لا تكفي — نجيبها من الريتريفر لما أمكن
        val durationSec = mediaDurationSec(context, uri)
        val cleanTitle = name.substringBeforeLast('.', name)
        return FileMeta(uri = uri, title = cleanTitle.ifBlank { "أغنية" }, sizeBytes = size, durationSec = durationSec)
    }

    fun mediaDurationSec(context: Context, uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            (ms / 1000).toInt()
        } catch (_: Exception) {
            0
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    /** تنسيق المدة م:ث */
    fun formatDuration(totalSec: Int): String {
        if (totalSec < 0) return "0:00"
        val m = totalSec / 60
        val s = totalSec % 60
        return "%d:%02d".format(m, s)
    }

    /** تنسيق الحجم */
    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "—"
        val units = arrayOf("B", "KB", "MB", "GB")
        var value = bytes.toDouble()
        var i = 0
        while (value >= 1024 && i < units.lastIndex) {
            value /= 1024; i++
        }
        return "%.1f %s".format(value, units[i])
    }
}

/** بيانات ملف منتقى (من ملف الجهاز أو مشاركة تطبيق آخر). */
data class FileMeta(
    val uri: Uri,
    val title: String,
    val sizeBytes: Long,
    val durationSec: Int
)
