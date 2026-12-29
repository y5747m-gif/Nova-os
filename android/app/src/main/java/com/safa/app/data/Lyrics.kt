package com.safa.app.data

import java.io.File

/**
 * كلمات الأغاني بصيغة LRC — تحليل وعرض متزامن.
 *
 * المصادر بالترتيب:
 * 1) نص LRC لصقه المستخدم وحفظه لهذه الأغنية (PlayerStore).
 * 2) ملف `.lrc` مجاور لملف الصوت على الجهاز (نفس الاسم).
 */
object Lyrics {

    data class Line(val timeMs: Long, val text: String)

    private val stampRegex = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")

    /** تحليل نص LRC كامل إلى أسطر مرتبة بالوقت. */
    fun parse(lrc: String): List<Line> {
        val out = mutableListOf<Line>()
        lrc.lineSequence().forEach { rawLine ->
            val matches = stampRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: return@forEach
                val sec = m.groupValues[2].toDoubleOrNull() ?: return@forEach
                out += Line(timeMs = (min * 60_000 + sec * 1000).toLong(), text = text)
            }
        }
        return out.sortedBy { it.timeMs }
    }

    /** فهرس السطر الحالي عند موضع معين — أو -1 قبل أول سطر. */
    fun indexAt(lines: List<Line>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }

    /**
     * جلب الكلمات لأغنية: المحفوظ من المستخدم أولاً، وبعدين ملف .lrc مجاور.
     * يُستدعى في الخلفية.
     */
    fun loadForTrack(context: android.content.Context, track: MusicTrack): List<Line> {
        PlayerStore.loadLyrics(context, track.id)?.let { saved ->
            val parsed = parse(saved)
            if (parsed.isNotEmpty()) return parsed
        }
        val path = track.path ?: return emptyList()
        val base = path.substringBeforeLast('.', path)
        val sidecar = File("$base.lrc")
        return try {
            if (sidecar.exists()) parse(sidecar.readText(Charsets.UTF_8)) else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}
