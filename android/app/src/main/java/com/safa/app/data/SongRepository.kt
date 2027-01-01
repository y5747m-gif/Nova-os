package com.safa.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** صلاحية مكتبة الصوت والتنسيق المشترك للمدة. المسح الفعلي في MusicLibrary. */
object SongRepository {
    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

    fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun formatDuration(totalSec: Int): String {
        if (totalSec < 0) return "0:00"
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }
}
