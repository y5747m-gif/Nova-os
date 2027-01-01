package com.safa.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * تخزين مقاطع الريمكس المحفوظة (بريستات) على الجهاز فقط.
 * كل حاجة JSON في SharedPreferences — مفيش سيرفر ومفيش رفع لأي حاجة.
 */
object RemixStore {
    private const val PREFS = "safa_remix"
    private const val KEY_PRESETS = "presets"
    private const val KEY_AUTOSAVE = "autosave"
    private const val MAX_PRESETS = 60

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ----------------------------------------------------------------------
    // البريستات
    // ----------------------------------------------------------------------
    fun loadPresets(context: Context): List<RemixPreset> {
        val raw = prefs(context).getString(KEY_PRESETS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    fromJson(arr.optJSONObject(i) ?: continue)?.let { add(it) }
                }
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePresets(context: Context, presets: List<RemixPreset>) {
        val arr = JSONArray()
        presets.take(MAX_PRESETS).forEach { arr.put(toJsonObject(it)) }
        prefs(context).edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    /** يحفظ/يستبدل بريست بنفس الـid ويرجع القائمة المحدثة. */
    fun savePreset(context: Context, preset: RemixPreset): List<RemixPreset> {
        val existing = loadPresets(context).filter { it.id != preset.id }
        val updated = (listOf(preset) + existing).sortedByDescending { it.createdAt }
        savePresets(context, updated)
        return loadPresets(context)
    }

    fun deletePreset(context: Context, presetId: String): List<RemixPreset> {
        val updated = loadPresets(context).filter { it.id != presetId }
        savePresets(context, updated)
        return updated
    }

    fun renamePreset(context: Context, presetId: String, name: String): List<RemixPreset> {
        val clean = name.trim().take(48)
        if (clean.isBlank()) return loadPresets(context)
        val updated = loadPresets(context).map {
            if (it.id == presetId) it.copy(name = clean) else it
        }
        savePresets(context, updated)
        return loadPresets(context)
    }

    // ----------------------------------------------------------------------
    // آخر جلسة (تفتح الاستوديو زي ما سِبته)
    // ----------------------------------------------------------------------
    fun saveAutosave(context: Context, preset: RemixPreset) {
        prefs(context).edit().putString(KEY_AUTOSAVE, toJson(preset)).apply()
    }

    fun loadAutosave(context: Context): RemixPreset? {
        val raw = prefs(context).getString(KEY_AUTOSAVE, null) ?: return null
        return try {
            fromJson(JSONObject(raw))
        } catch (_: Exception) {
            null
        }
    }

    /** محتوى خام لكل البريستات — للنسخة الاحتياطية. */
    fun exportRaw(context: Context): String =
        prefs(context).getString(KEY_PRESETS, "[]") ?: "[]"

    /** استعادة البريستات من نسخة احتياطية. */
    fun importRaw(context: Context, raw: String) {
        try {
            JSONArray(raw) // تحقق سريع
        } catch (_: Exception) {
            return
        }
        prefs(context).edit().putString(KEY_PRESETS, raw).apply()
    }

    // ----------------------------------------------------------------------
    // JSON (كمان للتصدير/الاستيراد كملف .remix.json)
    // ----------------------------------------------------------------------
    fun toJson(preset: RemixPreset): String = toJsonObject(preset).toString(2)

    fun fromJson(text: String): RemixPreset? = try {
        fromJson(JSONObject(text))
    } catch (_: Exception) {
        null
    }

    private fun toJsonObject(preset: RemixPreset): JSONObject = JSONObject().apply {
        put("format", "safa-remix-1")
        put("id", preset.id)
        put("name", preset.name)
        put("createdAt", preset.createdAt)
        put("crossfader", preset.crossfader.toDouble())
        put("master", preset.master.toDouble())
        put("deckA", deckToJson(preset.deckA))
        put("deckB", deckToJson(preset.deckB))
        put("events", preset.eventsJson)
    }

    private fun deckToJson(deck: RemixDeckState): JSONObject = JSONObject().apply {
        put("trackId", deck.trackId)
        put("volume", deck.volume.toDouble())
        put("rate", deck.rate.toDouble())
        put("bass", deck.bass.toDouble())
        put("treble", deck.treble.toDouble())
        put("loopStartMs", deck.loopStartMs)
        put("loopEndMs", deck.loopEndMs)
        put("bpm", deck.bpm.toDouble())
    }

    private fun deckFromJson(o: JSONObject?): RemixDeckState {
        if (o == null) return RemixDeckState()
        return RemixDeckState(
            trackId = o.optLong("trackId", -1L),
            volume = o.optDouble("volume", 0.8).toFloat().coerceIn(0f, 1f),
            rate = RemixMath.clampRate(o.optDouble("rate", 1.0).toFloat()),
            bass = o.optDouble("bass", 0.0).toFloat().coerceIn(-1f, 1f),
            treble = o.optDouble("treble", 0.0).toFloat().coerceIn(-1f, 1f),
            loopStartMs = o.optLong("loopStartMs", 0L).coerceAtLeast(0L),
            loopEndMs = o.optLong("loopEndMs", 0L).coerceAtLeast(0L),
            bpm = o.optDouble("bpm", 0.0).toFloat().coerceIn(0f, 300f)
        )
    }

    private fun fromJson(o: JSONObject?): RemixPreset? {
        if (o == null) return null
        val id = o.optString("id").ifBlank { "rx_" + System.currentTimeMillis() }
        val name = o.optString("name").ifBlank { "ريمكس" }
        return RemixPreset(
            id = id,
            name = name,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            deckA = deckFromJson(o.optJSONObject("deckA")),
            deckB = deckFromJson(o.optJSONObject("deckB")),
            crossfader = o.optDouble("crossfader", 0.5).toFloat().coerceIn(0f, 1f),
            master = o.optDouble("master", 0.9).toFloat().coerceIn(0f, 1f),
            eventsJson = o.optString("events", "[]")
        )
    }

    /** سجل حركة نصّي — يتحول لقائمة أحداث للعرض والإحصاء. */
    fun parseEvents(json: String): List<RemixEvent> = try {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                add(
                    RemixEvent(
                        atMs = o.optLong("at", 0L),
                        kind = o.optString("kind", ""),
                        deck = o.optString("deck", ""),
                        value = o.optDouble("value", 0.0).toFloat()
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
