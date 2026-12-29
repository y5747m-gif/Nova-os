package com.safa.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * حفظ النتائج في مجلد الموسيقى: Music/Safa على الجهاز.
 * على Android 10+ يتم الحفظ عبر MediaStore بدون إذن كتابة التخزين،
 * مع IS_PENDING لمنع الملفات الناقصة من الظهور.
 */
object DownloadStore {

    /** انسخ ملفاً محلياً إلى Music/Safa. يرجع true عند النجاح. */
    fun saveToMusicSafa(context: Context, source: File, displayName: String): Boolean {
        val resolver = context.contentResolver
        val isMp3 = displayName.lowercase().endsWith(".mp3")
        val mime = if (isMp3) "audio/mpeg" else "audio/wav"

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MUSIC}/Safa"
                )
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val uri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: return false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
            true
        } catch (_: Exception) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            false
        }
    }

    /** اسم ملف آمن للحفظ. */
    fun safeFileName(title: String, suffix: String, ext: String = "mp3"): String {
        val base = title.replace(Regex("[\\\\/:*?\"<>|]"), "-")
            .trim().take(60).ifBlank { "أغنية" }
        return "$base - $suffix.$ext"
    }
}
