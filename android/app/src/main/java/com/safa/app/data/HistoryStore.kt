package com.safa.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * سجل الأغاني المُفصولة محلياً — يُحفظ في SharedPreferences كـ JSON.
 * الملفات نفسها محفوظة في ملفات التطبيق (safa-results) عشان تشتغل من غير نت.
 */
data class HistoryEntry(
    val id: String,                  // jobId أو معرّف محلي للوضع الخفيف
    val title: String,
    val durationSec: Int,
    val createdAt: Long,
    val engine: String,              // demucs | spleeter | lite-mdx
    val originalPath: String? = null,
    val vocalsPath: String? = null,
    val musicPath: String? = null,
    val stems: Map<String, String> = emptyMap(),
    val isLite: Boolean = false
)

object HistoryStore {
    private const val PREFS = "safa_history"
    private const val KEY = "entries_json"

    fun load(context: Context): List<HistoryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<HistoryEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val stems = mutableMapOf<String, String>()
                o.optJSONObject("stems")?.let { so ->
                    val keys = so.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        so.optString(k).takeIf { it.isNotBlank() }?.let { stems[k] = it }
                    }
                }
                out += HistoryEntry(
                    id = o.optString("id"),
                    title = o.optString("title", "أغنية"),
                    durationSec = o.optInt("durationSec"),
                    createdAt = o.optLong("createdAt"),
                    engine = o.optString("engine"),
                    originalPath = o.optString("originalPath").ifBlank { null },
                    vocalsPath = o.optString("vocalsPath").ifBlank { null },
                    musicPath = o.optString("musicPath").ifBlank { null },
                    stems = stems,
                    isLite = o.optBoolean("isLite")
                )
            }
            out.filter { it.id.isNotBlank() }
                .sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** مسح السجل كله (من زر «مسح الكل» في شاشة مكتبتي/السجل). */
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply()
    }

    fun save(context: Context, entries: List<HistoryEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            val o = JSONObject()
            o.put("id", e.id)
            o.put("title", e.title)
            o.put("durationSec", e.durationSec)
            o.put("createdAt", e.createdAt)
            o.put("engine", e.engine)
            o.put("originalPath", e.originalPath ?: "")
            o.put("vocalsPath", e.vocalsPath ?: "")
            o.put("musicPath", e.musicPath ?: "")
            o.put("isLite", e.isLite)
            val so = JSONObject()
            e.stems.forEach { (k, v) -> so.put(k, v) }
            o.put("stems", so)
            arr.put(o)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    fun add(context: Context, entry: HistoryEntry) {
        val all = load(context).toMutableList()
        all.removeAll { it.id == entry.id }
        all.add(0, entry)
        save(context, all)
    }

    fun remove(context: Context, id: String) {
        val all = load(context).filter { it.id != id }
        // حذف الملفات المحلية المرتبطة
        load(context).firstOrNull { it.id == id }?.let { e ->
            listOfNotNull(e.originalPath, e.vocalsPath, e.musicPath)
                .plus(e.stems.values).forEach { p ->
                    try { File(p).delete() } catch (_: Exception) {}
                }
        }
        save(context, all)
    }

    /** مجلد حفظ النتائج داخل تخزين التطبيق. */
    fun resultsDir(context: Context): File =
        File(context.filesDir, "safa-results").apply { mkdirs() }
}
