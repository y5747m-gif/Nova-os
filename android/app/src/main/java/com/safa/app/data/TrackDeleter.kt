package com.safa.app.data

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File

/**
 * حذف أغاني من الجهاز نفسه (ملف الصوت + صفّ MediaStore).
 *
 * - Android 11+ : MediaStore.createDeleteRequest → المستخدم يوافق مرة واحدة على الحذف الجماعي.
 * - Android 10  : RecoverableSecurityException → نافذة موافقة لكل ملف (الأول في الدفعة).
 * - Android 8–9 : حذف مباشر، ويحتاج إذن WRITE_EXTERNAL_STORAGE.
 */
object TrackDeleter {

    sealed interface Outcome {
        /** اتحذفت خلاص بدون نافذة موافقة. */
        data class Removed(val ids: Set<Long>) : Outcome

        /** لازم المستخدم يوافق — شغّل الـ IntentSender واستنى النتيجة وبعدين ناديّ finish. */
        class Confirm(val sender: IntentSender) : Outcome

        /** أندرويد 8–9 محتاج إذن التخزين الأول. */
        object NeedsPermission : Outcome
    }

    fun start(context: Context, tracks: List<MusicTrack>): Outcome {
        if (tracks.isEmpty()) return Outcome.Removed(emptySet())
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val request = MediaStore.createDeleteRequest(resolver, tracks.map { it.uri })
            return Outcome.Confirm(request.intentSender)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var confirm: IntentSender? = null
            for (t in tracks) {
                try {
                    resolver.delete(t.uri, null, null)
                } catch (e: RecoverableSecurityException) {
                    if (confirm == null) confirm = e.userAction.actionIntent.intentSender
                } catch (_: Exception) {
                }
            }
            confirm?.let { return Outcome.Confirm(it) }
            return Outcome.Removed(finish(context, tracks))
        }

        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return Outcome.NeedsPermission
        return Outcome.Removed(finish(context, tracks))
    }

    /**
     * بيتنادى بعد رد المستخدم على نافذة الحذف (أو بعد الحذف المباشر).
     * بيعيد محاولة الحذف للي لسه موجود، وبيرجّع الـ ids اللي اتشالت فعلاً.
     */
    fun finish(context: Context, tracks: List<MusicTrack>): Set<Long> {
        val removed = mutableSetOf<Long>()
        for (t in tracks) {
            if (!isGone(context, t)) {
                try {
                    context.contentResolver.delete(t.uri, null, null)
                } catch (_: Exception) {
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    t.path?.let { path -> try { File(path).delete() } catch (_: Exception) { } }
                }
            }
            if (isGone(context, t)) removed += t.id
        }
        return removed
    }

    private fun isGone(context: Context, track: MusicTrack): Boolean {
        val rowGone = try {
            context.contentResolver.query(
                track.uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null
            )?.use { it.count == 0 } ?: true
        } catch (_: Exception) {
            true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // قبل Android 10 الملف نفسه هو المرجع (ممكن يفضل صف MediaStore مؤقتاً)
            val path = track.path ?: return rowGone
            return !File(path).exists()
        }
        return rowGone
    }
}
