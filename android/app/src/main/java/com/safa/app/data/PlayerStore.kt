package com.safa.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** قائمة تشغيل ينشئها المستخدم. */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<Long>,
    val createdAt: Long
)

/** حالة وحدة تحكم الصوت (EQ + المؤثرات) المحفوظة. */
data class EqState(
    val enabled: Boolean = false,
    /** 5 نطاقات بالميلي‌بيْل (mB): 60Hz · 250 · 1k · 4k · 16k */
    val gains: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    /** تعزيز البيز 0..1000 */
    val bass: Int = 0,
    /** المحيط الافتراضي (Virtualizer) 0..1000 */
    val virtualizer: Int = 0,
    /** رفع مستوى الصوت (Loudness) بالميلي‌بيْل */
    val loudness: Int = 0,
    val preset: String = "flat"
)

/**
 * بيانات مشغّل Sound ASO المحلية: مفضلة، قوائم تشغيل، عدادات تشغيل،
 * أخيرًا استُمع، إعدادات الصوت، الخلفية، وتفضيلات التشغيل — كلها JSON
 * في SharedPreferences؛ الملفات الصوتية نفسها لا يُغيّرها التخزين.
 */
object PlayerStore {
    private const val PREFS = "safa_player"

    // ----------------------------------------------------------------------
    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ----------------------------------------------------------------------
    // المفضلة
    // ----------------------------------------------------------------------
    fun loadFavorites(context: Context): Set<Long> {
        val raw = prefs(context).getString("favorites", null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            buildSet { for (i in 0 until arr.length()) add(arr.optLong(i)) }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun saveFavorites(context: Context, favs: Set<Long>) {
        val arr = JSONArray()
        favs.forEach { arr.put(it) }
        prefs(context).edit().putString("favorites", arr.toString()).apply()
    }

    // الإخفاء خاص بالمكتبة داخل التطبيق؛ لا يمس ملفات الصوت أو القوائم المحفوظة.
    // نخزن MediaStore IDs بنفس طريقة المفضلة، وندخلها في النسخة الاحتياطية.
    fun loadHiddenIds(context: Context): Set<Long> {
        val raw = prefs(context).getString("hidden_ids", null) ?: return emptySet()
        return try {
            val arr = JSONArray(raw)
            buildSet { for (i in 0 until arr.length()) add(arr.optLong(i)) }
        } catch (_: Exception) {
            emptySet()
        }
    }

    fun saveHiddenIds(context: Context, ids: Set<Long>) {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        prefs(context).edit().putString("hidden_ids", arr.toString()).apply()
    }

    /** يقلب حالة المفضلة ويرجع الحالة الجديدة. */
    fun toggleFavorite(context: Context, trackId: Long): Boolean {
        val favs = loadFavorites(context).toMutableSet()
        val now = if (!favs.add(trackId)) {
            favs.remove(trackId)
            false
        } else true
        saveFavorites(context, favs)
        return now
    }

    // ----------------------------------------------------------------------
    // قوائم التشغيل
    // ----------------------------------------------------------------------
    fun loadPlaylists(context: Context): List<Playlist> {
        val raw = prefs(context).getString("playlists", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Playlist>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ids = mutableListOf<Long>()
                o.optJSONArray("trackIds")?.let { a ->
                    for (j in 0 until a.length()) ids += a.optLong(j)
                }
                out += Playlist(
                    id = o.optString("id"),
                    name = o.optString("name", "قائمة بدون اسم"),
                    trackIds = ids,
                    createdAt = o.optLong("createdAt")
                )
            }
            out.filter { it.id.isNotBlank() }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePlaylists(context: Context, playlists: List<Playlist>) {
        val arr = JSONArray()
        playlists.forEach { p ->
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("createdAt", p.createdAt)
            val ids = JSONArray()
            p.trackIds.forEach { ids.put(it) }
            o.put("trackIds", ids)
            arr.put(o)
        }
        prefs(context).edit().putString("playlists", arr.toString()).apply()
    }

    fun createPlaylist(context: Context, name: String): Playlist {
        val playlist = Playlist(
            id = "pl_" + System.currentTimeMillis().toString(),
            name = name.trim().ifBlank { "قائمة جديدة" },
            trackIds = emptyList(),
            createdAt = System.currentTimeMillis()
        )
        savePlaylists(context, listOf(playlist) + loadPlaylists(context))
        return playlist
    }

    fun deletePlaylist(context: Context, playlistId: String) {
        savePlaylists(context, loadPlaylists(context).filter { it.id != playlistId })
    }

    fun renamePlaylist(context: Context, playlistId: String, name: String) {
        val newName = name.trim().take(64)
        if (newName.isBlank()) return
        savePlaylists(context, loadPlaylists(context).map { p ->
            if (p.id == playlistId) p.copy(name = newName) else p
        })
    }

    /** إضافة أغنية — بترجع القائمة المحدثة، والأغنية ما بتتكررش. */
    fun addToPlaylist(context: Context, playlistId: String, trackId: Long): List<Playlist> {
        val updated = loadPlaylists(context).map { p ->
            if (p.id == playlistId && !p.trackIds.contains(trackId)) {
                p.copy(trackIds = p.trackIds + trackId)
            } else p
        }
        savePlaylists(context, updated)
        return updated
    }

    fun removeFromPlaylist(context: Context, playlistId: String, trackId: Long): List<Playlist> {
        val updated = loadPlaylists(context).map { p ->
            if (p.id == playlistId) p.copy(trackIds = p.trackIds.filter { it != trackId }) else p
        }
        savePlaylists(context, updated)
        return updated
    }

    /** إضافة عدة أغاني لقائمة تشغيل دفعة واحدة (التحديد المتعدد). */
    fun addToPlaylist(context: Context, playlistId: String, trackIds: Collection<Long>): List<Playlist> {
        val updated = loadPlaylists(context).map { p ->
            if (p.id == playlistId) {
                val merged = LinkedHashSet(p.trackIds)
                merged.addAll(trackIds)
                p.copy(trackIds = merged.toList())
            } else p
        }
        savePlaylists(context, updated)
        return updated
    }

    /** تنظيف كل بيانات التطبيق المرتبطة بأغاني اتحذفت من الجهاز. */
    fun removeTracks(context: Context, ids: Set<Long>) {
        if (ids.isEmpty()) return
        saveFavorites(context, loadFavorites(context) - ids)
        saveHiddenIds(context, loadHiddenIds(context) - ids)
        savePlaylists(context, loadPlaylists(context).map { p ->
            p.copy(trackIds = p.trackIds.filter { it !in ids })
        })
        val editor = prefs(context).edit()
        val counts = playCounts(context).toMutableMap()
        ids.forEach { id ->
            counts.remove(id)
            editor.remove("lyrics_$id")
        }
        val countsObj = JSONObject()
        counts.forEach { (k, v) -> countsObj.put(k.toString(), v) }
        editor.putString("play_counts", countsObj.toString())
        val recents = JSONArray()
        loadRecents(context).filter { it !in ids }.forEach { recents.put(it) }
        editor.putString("recents", recents.toString())
        editor.apply()
    }

    // ----------------------------------------------------------------------
    // عدادات التشغيل والأخيرة
    // ----------------------------------------------------------------------
    fun playCounts(context: Context): Map<Long, Int> {
        val raw = prefs(context).getString("play_counts", null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            val out = mutableMapOf<Long, Int>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k.toLongOrNull() ?: continue] = o.optInt(k)
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun recordPlay(context: Context, trackId: Long) {
        val counts = playCounts(context).toMutableMap()
        counts[trackId] = (counts[trackId] ?: 0) + 1
        // حفظ العدادات والأخيرة في عملية واحدة
        val o = JSONObject()
        counts.forEach { (k, v) -> o.put(k.toString(), v) }
        val recents = loadRecents(context).toMutableList()
        recents.remove(trackId)
        recents.add(0, trackId)
        val trimmed = recents.take(100)
        val rArr = JSONArray()
        trimmed.forEach { rArr.put(it) }
        prefs(context).edit()
            .putString("play_counts", o.toString())
            .putString("recents", rArr.toString())
            .apply()
    }

    fun loadRecents(context: Context): List<Long> {
        val raw = prefs(context).getString("recents", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList { for (i in 0 until arr.length()) add(arr.optLong(i)) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ----------------------------------------------------------------------
    // وحدة تحكم الصوت (EQ)
    // ----------------------------------------------------------------------
    fun loadEq(context: Context): EqState {
        val raw = prefs(context).getString("eq_state", null) ?: return EqState()
        return try {
            val o = JSONObject(raw)
            val gains = mutableListOf<Float>()
            o.optJSONArray("gains")?.let { a ->
                for (i in 0 until a.length()) gains += a.optDouble(i).toFloat()
            }
            EqState(
                enabled = o.optBoolean("enabled", false),
                gains = if (gains.size == 5) gains else listOf(0f, 0f, 0f, 0f, 0f),
                bass = o.optInt("bass"),
                virtualizer = o.optInt("virtualizer"),
                loudness = o.optInt("loudness"),
                preset = o.optString("preset", "flat")
            )
        } catch (_: Exception) {
            EqState()
        }
    }

    fun saveEq(context: Context, eq: EqState) {
        val o = JSONObject()
        o.put("enabled", eq.enabled)
        val arr = JSONArray()
        eq.gains.forEach { arr.put(it.toDouble()) }
        o.put("gains", arr)
        o.put("bass", eq.bass)
        o.put("virtualizer", eq.virtualizer)
        o.put("loudness", eq.loudness)
        o.put("preset", eq.preset)
        prefs(context).edit().putString("eq_state", o.toString()).apply()
    }

    // ----------------------------------------------------------------------
    // المظهر والخلفية (هوية v2): الثيم، خلفية التطبيق كله، التعتيم/التمويه،
    // وشفافية البطاقات والأشرطة — نفس مفاتيح موقع الويب (theme.js).
    // ----------------------------------------------------------------------
    fun loadThemeId(context: Context): String =
        prefs(context).getString("theme_id", "violet") ?: "violet"

    fun saveThemeId(context: Context, themeId: String) {
        prefs(context).edit().putString("theme_id", themeId).apply()
    }

    /** تعتيم صورة الخلفية 0..0.92 (الافتراضي 0.62 زي الموقع). */
    fun loadWallpaperDim(context: Context): Float =
        prefs(context).getFloat("wallpaper_dim", 0.62f).coerceIn(0f, 0.92f)

    fun saveWallpaperDim(context: Context, dim: Float) {
        prefs(context).edit().putFloat("wallpaper_dim", dim.coerceIn(0f, 0.92f)).apply()
    }

    /** تمويه صورة الخلفية بالدي‌بي 0..24 (الافتراضي 6). */
    fun loadWallpaperBlur(context: Context): Float =
        prefs(context).getFloat("wallpaper_blur", 6f).coerceIn(0f, 24f)

    fun saveWallpaperBlur(context: Context, blur: Float) {
        prefs(context).edit().putFloat("wallpaper_blur", blur.coerceIn(0f, 24f)).apply()
    }

    /** شفافية البطاقات والأشرطة 0.45..1 (الافتراضي 0.94). */
    fun loadSurfaceAlpha(context: Context): Float =
        prefs(context).getFloat("surface_alpha", 0.94f).coerceIn(0.45f, 1f)

    fun saveSurfaceAlpha(context: Context, alpha: Float) {
        prefs(context).edit().putFloat("surface_alpha", alpha.coerceIn(0.45f, 1f)).apply()
    }

    // ----------------------------------------------------------------------
    // الخلفية (وضعية، أو صورة المستخدم)
    // ----------------------------------------------------------------------
    /** "theme" (لون الثيم) أو "preset:<index>" أو "custom" (صورة المستخدم للتطبيق كله). */
    fun loadWallpaper(context: Context): String =
        prefs(context).getString("wallpaper", "theme") ?: "theme"

    fun saveWallpaper(context: Context, mode: String) {
        prefs(context).edit().putString("wallpaper", mode).apply()
    }

    /** مكان حفظ صورة خلفية المستخدم داخل التطبيق. */
    fun customWallpaperFile(context: Context): File =
        File(context.filesDir, "wallpaper").apply { mkdirs() }
            .let { File(it, "custom_wallpaper.jpg") }

    // ----------------------------------------------------------------------
    // تفضيلات التشغيل (repeat/shuffle/crossfade/speed)
    // ----------------------------------------------------------------------
    // الافتراضي من 2.4.0: تكرار الكل — أي قائمة تتشغّل تلفّ كلها وتكرر
    // من الأول تلقائياً، من غير ما توقف ولا تفصل التطبيق.
    fun loadRepeatMode(context: Context): Int =
        prefs(context).getInt("repeat_mode", androidx.media3.common.Player.REPEAT_MODE_ALL)

    fun saveRepeatMode(context: Context, mode: Int) =
        prefs(context).edit().putInt("repeat_mode", mode).apply()

    /** التكرار التلقائي للقوائم — افتراضياً مفتوح. */
    fun loadAutoLoop(context: Context): Boolean =
        prefs(context).getBoolean("auto_loop_playlists", true)

    fun saveAutoLoop(context: Context, on: Boolean) =
        prefs(context).edit().putBoolean("auto_loop_playlists", on).apply()

    fun loadShuffle(context: Context): Boolean = prefs(context).getBoolean("shuffle", false)
    fun saveShuffle(context: Context, on: Boolean) =
        prefs(context).edit().putBoolean("shuffle", on).apply()

    fun loadCrossfade(context: Context): Boolean = prefs(context).getBoolean("crossfade", false)
    fun saveCrossfade(context: Context, on: Boolean) =
        prefs(context).edit().putBoolean("crossfade", on).apply()

    fun loadCrossfadeSec(context: Context): Int = prefs(context).getInt("crossfade_sec", 4)
    fun saveCrossfadeSec(context: Context, sec: Int) =
        prefs(context).edit().putInt("crossfade_sec", sec).apply()

    fun loadSpeed(context: Context): Float = prefs(context).getFloat("speed", 1f)
    fun saveSpeed(context: Context, speed: Float) =
        prefs(context).edit().putFloat("speed", speed).apply()

    // ----------------------------------------------------------------------
    // الكلمات (LRC) المحفوظة لكل أغنية
    // ----------------------------------------------------------------------
    fun saveLyrics(context: Context, trackId: Long, lrcText: String) {
        prefs(context).edit().putString("lyrics_$trackId", lrcText).apply()
    }

    fun loadLyrics(context: Context, trackId: Long): String? =
        prefs(context).getString("lyrics_$trackId", null)

    // ----------------------------------------------------------------------
    // إبقاء الشاشة مضيئة أثناء التشغيل في شاشة المشغّل (اختياري)
    // ----------------------------------------------------------------------
    fun loadKeepScreenOn(context: Context): Boolean =
        prefs(context).getBoolean("keep_screen_on", false)

    fun saveKeepScreenOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("keep_screen_on", on).apply()
    }

    // ----------------------------------------------------------------------
    // النسخ الاحتياطي الكامل (تصدير/استعادة كل بيانات المشغّل المحلية):
    // المفضلة، قوائم التشغيل، عدّادات التشغيل، الأخيرة، الكلمات، الإعدادات.
    // ملف JSON واحد بيتنقل بين الهواتف أو بيتخزن في Drive/فلاشة.
    // ----------------------------------------------------------------------
    private val backupStringKeys = listOf(
        "favorites", "playlists", "play_counts", "recents", "hidden_ids",
        "eq_state", "theme_id", "wallpaper"
    )

    fun exportBackup(context: Context): String {
        val all = prefs(context).all
        val root = JSONObject()
        root.put("app", "SoundASO")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val strings = JSONObject()
        backupStringKeys.forEach { k -> (all[k] as? String)?.let { strings.put(k, it) } }
        root.put("strings", strings)

        val numbers = JSONObject()
        listOf("wallpaper_dim", "wallpaper_blur", "surface_alpha", "speed").forEach { k ->
            (all[k] as? Number)?.let { numbers.put(k, it.toDouble()) }
        }
        listOf("repeat_mode", "crossfade_sec").forEach { k ->
            (all[k] as? Number)?.let { numbers.put(k, it.toInt()) }
        }
        root.put("numbers", numbers)

        val booleans = JSONObject()
        listOf("shuffle", "crossfade", "keep_screen_on", "auto_loop_playlists").forEach { k ->
            (all[k] as? Boolean)?.let { booleans.put(k, it) }
        }
        root.put("booleans", booleans)

        // مقاطع الريمكس المحفوظة بتتنقل مع النسخة الاحتياطية كمان.
        runCatching { root.put("remix", RemixStore.exportRaw(context)) }

        val lyrics = JSONObject()
        all.forEach { (k, v) ->
            if (k.startsWith("lyrics_") && v is String) lyrics.put(k, v)
        }
        root.put("lyrics", lyrics)
        return root.toString(2)
    }

    /**
     * استعادة من ملف نسخة احتياطية — بيرجع عدد الأغاني المفضلة المستعادة
     * (مؤشر سريع للنجاح)، أو -1 لو الملف مش نسخة صالحة.
     */
    fun importBackup(context: Context, json: String): Int {
        val root = try {
            JSONObject(json)
        } catch (_: Exception) {
            return -1
        }
        if (root.optString("app") != "SoundASO") return -1

        val editor = prefs(context).edit()
        var favoritesCount = 0
        root.optJSONObject("strings")?.let { strings ->
            val keys = strings.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = strings.optString(k)
                editor.putString(k, v)
                if (k == "favorites") {
                    favoritesCount = try {
                        JSONArray(v).length()
                    } catch (_: Exception) {
                        0
                    }
                }
            }
        }
        root.optJSONObject("numbers")?.let { numbers ->
            val keys = numbers.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (k) {
                    "repeat_mode", "crossfade_sec" -> editor.putInt(k, numbers.optInt(k))
                    else -> editor.putFloat(k, numbers.optDouble(k).toFloat())
                }
            }
        }
        root.optJSONObject("booleans")?.let { booleans ->
            val keys = booleans.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                editor.putBoolean(k, booleans.optBoolean(k))
            }
        }
        root.optJSONObject("lyrics")?.let { lyrics ->
            val keys = lyrics.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k.startsWith("lyrics_")) editor.putString(k, lyrics.optString(k))
            }
        }
        editor.apply()
        // مقاطع الريمكس (اختيارية — النسخ القديمة ما فيهاش المفتاح ده).
        root.optString("remix").takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { RemixStore.importRaw(context, raw) }
        }
        return favoritesCount
    }
}
