package com.safa.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safa.app.data.ArtworkLoader
import com.safa.app.data.AudioMixer
import com.safa.app.data.EqState
import com.safa.app.data.MixCancelled
import com.safa.app.data.MixException
import com.safa.app.data.MixOptions
import com.safa.app.data.HiddenTrackRules
import com.safa.app.data.MusicLibrary
import com.safa.app.data.MusicTrack
import com.safa.app.data.Playlist
import com.safa.app.data.PlayerStore
import com.safa.app.data.RemixDeck
import com.safa.app.data.RemixEngine
import com.safa.app.data.RemixEvent
import com.safa.app.data.RemixHolder
import com.safa.app.data.RemixPreset
import com.safa.app.data.RemixStore
import com.safa.app.data.RemixUiState
import com.safa.app.data.SongRepository
import com.safa.app.data.TrackDeleter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** طرق ترتيب المكتبة. */
enum class SortMode(val label: String) {
    RECENT("الأحدث"),
    TITLE("الأبجدي"),
    ARTIST("الفنان"),
    LONGEST("الأطول"),
    MOST_PLAYED("الأكثر استماعًا")
}

data class PlayerUiState(
    val tracks: List<MusicTrack> = emptyList(),
    val loading: Boolean = false,
    val searchQuery: String = "",
    val sortMode: SortMode = SortMode.RECENT,
    val favorites: Set<Long> = emptySet(),
    /** مخفية من واجهات المكتبة فقط، من غير حذف الملف من الجهاز. */
    val hiddenIds: Set<Long> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
    val recents: List<Long> = emptyList(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val eq: EqState = EqState(),
    val wallpaperMode: String = "theme",
    /** الثيم الحالي من الثيمات الستة (نفس IDs الموقع) */
    val themeId: String = "violet",
    /** تعتيم صورة الخلفية 0..0.92 */
    val wallpaperDim: Float = 0.62f,
    /** تمويه صورة الخلفية بالدي‌بي 0..24 */
    val wallpaperBlur: Float = 6f,
    /** شفافية البطاقات والأشرطة 0.45..1 */
    val surfaceAlpha: Float = 0.94f,
    /** بيزيد عند تغيير صورة الخلفية — عشان طبقة الخلفية تعيد الفك */
    val wallpaperVersion: Int = 0,
    /** بيزيد كل مرة تتغير كلمات أغنية — عشان الواجهة تعيد التحميل */
    val lyricsVersion: Int = 0,
    /** إبقاء الشاشة مضيئة أثناء التشغيل في شاشة المشغّل */
    val keepScreenOn: Boolean = false,
    /** الأغاني المحددة (ضغطة مطوّلة) */
    val selectedIds: Set<Long> = emptySet(),
    /** الأغاني الظاهرة حالياً في الشاشة — عشان زر "تحديد الكل" */
    val selectionScope: List<Long> = emptyList()
)

/** مجلد على الجهاز فيه أغاني (لتصفح المكتبة بالمجلدات). */
data class FolderInfo(
    val path: String,
    val name: String,
    val tracks: List<MusicTrack>
)

/**
 * حالة تصدير الريمكس كملف صوتي (M4A) — تتحدّث من خيط الخلفية أثناء العمل.
 */
data class MixExportState(
    val running: Boolean = false,
    val percent: Int = 0,
    val phase: String = "",
    val message: String? = null,
    val resultUri: Uri? = null,
    val durationMs: Long = 0L
)

/**
 * عقل مشغّل Sound ASO: المكتبة السريعة، القوائم، المفضلة، الإحصائيات،
 * وحدة الصوت، الخلفية — والمحرك (PlayerEngine) بيتكلم مع الواجهة مباشرة.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application

    private val engineRef: PlayerEngine by lazy {
        PlayerHolder.init(app)
    }
    val engine: PlayerEngine get() = engineRef

    val playerState: StateFlow<EngineState> get() = engineRef.state

    // ----------------------------------------------------------------------
    // استوديو الريمكس (محرك مستقل بلوحتين — يعيش عمر التطبيق)
    // ----------------------------------------------------------------------
    private val remixEngineRef: RemixEngine by lazy { RemixHolder.init(app) }
    val remixEngine: RemixEngine get() = remixEngineRef
    val remixState: StateFlow<RemixUiState> get() = remixEngineRef.state

    private var byId: Map<Long, MusicTrack> = emptyMap()
    // ملف مشارك من تطبيق آخر، لا نضيفه لمكتبة MediaStore أو للكاش.
    private var sharedTrack: MusicTrack? = null

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            tracks = MusicLibrary.loadCache(app).also { list ->
                byId = list.associateBy { it.id }
            },
            favorites = PlayerStore.loadFavorites(app),
            hiddenIds = PlayerStore.loadHiddenIds(app),
            playlists = PlayerStore.loadPlaylists(app),
            recents = PlayerStore.loadRecents(app),
            playCounts = PlayerStore.playCounts(app),
            eq = PlayerStore.loadEq(app),
            wallpaperMode = PlayerStore.loadWallpaper(app),
            themeId = PlayerStore.loadThemeId(app),
            wallpaperDim = PlayerStore.loadWallpaperDim(app),
            wallpaperBlur = PlayerStore.loadWallpaperBlur(app),
            surfaceAlpha = PlayerStore.loadSurfaceAlpha(app),
            keepScreenOn = PlayerStore.loadKeepScreenOn(app)
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        PlayerHolder.init(app)
        // تطبيق إعدادات الصوت المحفوظة على المحرك فوراً
        engineRef.applyEq(_uiState.value.eq)

        // استرجاع آخر جلسة ريمكس (لو الأغاني لسه موجودة على الجهاز).
        viewModelScope.launch {
            delay(350)
            runCatching {
                remixEngineRef.restoreLastSession { id -> trackById(id) }
            }
        }

        // تسجيل التشغيل والإحصائيات عند تغيّر الأغنية أثناء التشغيل
        viewModelScope.launch {
            var lastChangedAt = 0L
            engineRef.state.collect { st ->
                if (st.trackChangedAt != lastChangedAt && st.trackChangedAt > 0L) {
                    lastChangedAt = st.trackChangedAt
                    if (st.currentTrackId > 0 && st.isPlaying) {
                        recordPlay(st.currentTrackId)
                    }
                }
            }
        }
    }

    // ----------------------------------------------------------------------
    // المكتبة (قراءة سريعة: كاش فوري + مسح في الخلفية)
    // ----------------------------------------------------------------------
    fun scanTracks() {
        if (_uiState.value.loading) return
        _uiState.update { it.copy(loading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val scanned = try {
                MusicLibrary.scan(app)
            } catch (_: Exception) {
                null // خطأ في القراءة، مش مكتبة فارغة: احتفظ بالكاش السابق
            }
            if (scanned != null) MusicLibrary.saveCache(app, scanned)
            withContext(Dispatchers.Main) {
                // لو المستخدم شال كل الملفات فعلاً، القائمة والكاش لازم يفضوا؛ عند خطأ القراءة فقط نحتفظ بالكاش.
                val finalTracks = scanned ?: _uiState.value.tracks
                byId = finalTracks.associateBy { it.id }
                _uiState.update {
                    it.copy(
                        tracks = finalTracks,
                        loading = false,
                        recents = PlayerStore.loadRecents(app),
                        playCounts = PlayerStore.playCounts(app)
                    )
                }
            }
        }
    }

    fun onSearchChange(q: String) = _uiState.update { it.copy(searchQuery = q) }

    fun setSortMode(mode: SortMode) = _uiState.update { it.copy(sortMode = mode) }

    /**
     * الأغاني بعد البحث والترتيب. البحث على مفتاح جاهز منخفض الأحرف
     * (بحث سريع بلا أي تحويلات متكررة).
     */
    fun filteredTracks(): List<MusicTrack> {
        val st = _uiState.value
        val q = st.searchQuery.trim().lowercase()
        var list = st.tracks.filter { it.id !in st.hiddenIds && (q.isEmpty() || it.searchKey.contains(q)) }
        list = when (st.sortMode) {
            SortMode.RECENT -> list // MediaStore والكاش مرتبَين حسب تاريخ الإضافة مسبقاً
            SortMode.TITLE -> list.sortedBy { it.title.lowercase() }
            SortMode.ARTIST -> list.sortedBy { it.artist.lowercase() }
            SortMode.LONGEST -> list.sortedByDescending { it.durationMs }
            SortMode.MOST_PLAYED -> list.sortedByDescending { st.playCounts[it.id] ?: 0 }
        }
        return list
    }

    fun trackById(id: Long): MusicTrack? = byId[id] ?: sharedTrack?.takeIf { it.id == id }

    // ----------------------------------------------------------------------
    // التشغيل
    // ----------------------------------------------------------------------
    fun playTrack(track: MusicTrack, queue: List<MusicTrack>) {
        engineRef.setQueue(queue, track.id, autoplay = true)
    }

    fun playQueue(queue: List<MusicTrack>, startTrack: MusicTrack) {
        engineRef.setQueue(queue, startTrack.id, autoplay = true)
    }

    /** تشغيل عشوائي فوري للمكتبة/القائمة الظاهرة، بدون تغيير تفضيل Shuffle الدائم. */
    fun playShuffled(tracks: List<MusicTrack>) {
        val order = tracks.shuffled()
        order.firstOrNull()?.let { engineRef.setQueue(order, it.id, autoplay = true) }
    }

    /** تشغيل ملف مشارك من تطبيق آخر من URI مباشرة؛ لا يستورد الملف أو يخزّنه. */
    fun playSharedUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val displayName = try {
                app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
            } catch (_: Exception) { null }
            val title = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "ملف صوت مشارك"
            val known = _uiState.value.tracks.firstOrNull { it.uri == uri }
            val track = known ?: MusicTrack(
                id = -2L - (uri.hashCode().toLong() and 0xffffffffL),
                title = title, artist = "ملف مشارك", album = "", albumId = -1L,
                durationMs = 0L, uri = uri
            )
            withContext(Dispatchers.Main) {
                sharedTrack = if (known == null) track else null
                engineRef.setQueue(listOf(track), track.id, autoplay = true)
            }
        }
    }

    private fun recordPlay(trackId: Long) {
        PlayerStore.recordPlay(app, trackId)
        _uiState.update {
            it.copy(
                recents = PlayerStore.loadRecents(app),
                playCounts = PlayerStore.playCounts(app)
            )
        }
    }

    // ----------------------------------------------------------------------
    // المفضلة
    // ----------------------------------------------------------------------
    fun toggleFavorite(trackId: Long) {
        PlayerStore.toggleFavorite(app, trackId)
        _uiState.update { it.copy(favorites = PlayerStore.loadFavorites(app)) }
    }

    fun isFavorite(trackId: Long): Boolean = _uiState.value.favorites.contains(trackId)

    fun favoritesResolved(): List<MusicTrack> {
        val st = _uiState.value
        return st.tracks.filter { it.id in st.favorites && it.id !in st.hiddenIds }
            .sortedBy { it.title.lowercase() }
    }

    fun recentsResolved(): List<MusicTrack> {
        val hidden = _uiState.value.hiddenIds
        return _uiState.value.recents.mapNotNull { byId[it]?.takeIf { t -> t.id !in hidden } }
    }

    fun mostPlayedResolved(limit: Int = 10): List<MusicTrack> {
        val st = _uiState.value
        return st.tracks
            .filter { it.id !in st.hiddenIds && (st.playCounts[it.id] ?: 0) > 0 }
            .sortedByDescending { st.playCounts[it.id] ?: 0 }
            .take(limit)
    }

    /** قسم مخصّص لاستعادة المخفي. الملفات والقوائم الأصلية لا تتغير. */
    fun hiddenResolved(): List<MusicTrack> {
        val hidden = _uiState.value.hiddenIds
        return _uiState.value.tracks.filter { it.id in hidden }
    }

    fun toggleHidden(trackId: Long) {
        if (trackId !in byId) return // الملفات المشاركة من خارج المكتبة لا تُخفى بالخطأ
        val hidden = _uiState.value.hiddenIds
        val next = if (trackId in hidden) hidden - trackId else hidden + trackId
        PlayerStore.saveHiddenIds(app, next)
        _uiState.update { it.copy(hiddenIds = next) }
        // لا نقطّع الأغنية الحالية، لكن لا نعيد تشغيل المخفي تلقائياً من الطابور.
        if (trackId in next && engineRef.state.value.currentTrackId != trackId) {
            engineRef.removeFromQueue(trackId)
        }
    }

    /** تحديد متعدد: لو كل المحدد مخفي نظهره، وإلا نخفيه كله. يرجع true عند الإخفاء. */
    fun toggleHiddenSelected(): Boolean {
        val st = _uiState.value
        val ids = st.selectedIds.filterTo(mutableSetOf()) { it in byId }
        if (ids.isEmpty()) return false
        val hide = !st.hiddenIds.containsAll(ids)
        val next = HiddenTrackRules.toggleSelected(st.hiddenIds, ids)
        PlayerStore.saveHiddenIds(app, next)
        _uiState.update { it.copy(hiddenIds = next, selectedIds = emptySet()) }
        if (hide) ids.filter { it != engineRef.state.value.currentTrackId }
            .forEach { engineRef.removeFromQueue(it) }
        return hide
    }

    // ----------------------------------------------------------------------
    // قوائم التشغيل
    // ----------------------------------------------------------------------
    fun createPlaylist(name: String): Playlist {
        val created = PlayerStore.createPlaylist(app, name)
        refreshPlaylists()
        return created
    }

    fun deletePlaylist(playlistId: String) {
        PlayerStore.deletePlaylist(app, playlistId)
        refreshPlaylists()
    }

    fun renamePlaylist(playlistId: String, name: String) {
        PlayerStore.renamePlaylist(app, playlistId, name)
        refreshPlaylists()
    }

    fun addTrackToPlaylist(playlistId: String, trackId: Long) {
        PlayerStore.addToPlaylist(app, playlistId, trackId)
        refreshPlaylists()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: Long) {
        PlayerStore.removeFromPlaylist(app, playlistId, trackId)
        refreshPlaylists()
    }

    private fun refreshPlaylists() {
        _uiState.update { it.copy(playlists = PlayerStore.loadPlaylists(app)) }
    }

    fun playlistTracks(playlist: Playlist): List<MusicTrack> {
        val hidden = _uiState.value.hiddenIds
        return HiddenTrackRules.visibleIds(playlist.trackIds, hidden).mapNotNull { byId[it] }
    }

    // ----------------------------------------------------------------------
    // وحدة تحكم الصوت
    // ----------------------------------------------------------------------
    fun updateEq(eq: EqState) {
        engineRef.applyEq(eq)
        PlayerStore.saveEq(app, eq)
        _uiState.update { it.copy(eq = eq) }
    }

    /** [db] بالديسبل (−15..+15) — بيتحفظ بالميلي‌بيْل. */
    fun setBand(index: Int, db: Float) {
        val cur = _uiState.value.eq
        val gains = cur.gains.toMutableList()
        while (gains.size <= index) gains += 0f
        gains[index] = (db * 100f).coerceIn(-1500f, 1500f)
        updateEq(cur.copy(gains = gains, preset = "custom"))
    }

    fun setBass(value: Int) =
        updateEq(_uiState.value.eq.copy(bass = value.coerceIn(0, 1000), preset = "custom"))

    fun setVirtualizer(value: Int) =
        updateEq(_uiState.value.eq.copy(virtualizer = value.coerceIn(0, 1000), preset = "custom"))

    fun setLoudness(value: Int) =
        updateEq(_uiState.value.eq.copy(loudness = value.coerceIn(0, 1500), preset = "custom"))

    fun setEqEnabled(enabled: Boolean) =
        updateEq(_uiState.value.eq.copy(enabled = enabled))

    fun applyPreset(preset: EqPreset) {
        updateEq(
            EqState(
                enabled = true,
                gains = preset.gainsDb.map { (it * 100f).coerceIn(-1500f, 1500f) },
                bass = preset.bass,
                virtualizer = preset.virtualizer,
                loudness = preset.loudness,
                preset = preset.key
            )
        )
    }

    fun resetEq() = updateEq(EqState(preset = "flat"))

    // ----------------------------------------------------------------------
    // المظهر والخلفية: الثيم + صورة المستخدم خلفية للتطبيق كله + تعتيم/تمويه
    // + شفافية الأسطح. كل القيم بتتحفظ محلياً (PlayerStore) وبنفس حدود الموقع.
    // ----------------------------------------------------------------------
    fun setTheme(themeId: String) {
        PlayerStore.saveThemeId(app, themeId)
        _uiState.update { it.copy(themeId = themeId) }
    }

    fun setWallpaperTheme() {
        PlayerStore.saveWallpaper(app, "theme")
        _uiState.update { it.copy(wallpaperMode = "theme") }
    }

    fun setWallpaperDim(dim: Float) {
        val v = dim.coerceIn(0f, 0.92f)
        PlayerStore.saveWallpaperDim(app, v)
        _uiState.update { it.copy(wallpaperDim = v) }
    }

    fun setWallpaperBlur(blur: Float) {
        val v = blur.coerceIn(0f, 24f)
        PlayerStore.saveWallpaperBlur(app, v)
        _uiState.update { it.copy(wallpaperBlur = v) }
    }

    fun setSurfaceAlpha(alpha: Float) {
        val v = alpha.coerceIn(0.45f, 1f)
        PlayerStore.saveSurfaceAlpha(app, v)
        _uiState.update { it.copy(surfaceAlpha = v) }
    }

    fun setWallpaperPreset(index: Int) {
        val mode = "preset:$index"
        PlayerStore.saveWallpaper(app, mode)
        _uiState.update { it.copy(wallpaperMode = mode) }
    }

    /**
     * استيراد صورة المستخدم للخلفية: بتتفك وتتصغّر (حد أقصى 1600px) وتتحفظ
     * JPEG مضغوط في تخزين التطبيق — مش بتتاخد بصورتها الأصلية الضخمة.
     * اتجاه الصورة (EXIF) بيتصلّح عشان متظهرش مقلوبة.
     */
    fun setWallpaperCustom(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val dest = PlayerStore.customWallpaperFile(app)
            val ok = try {
                val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                val bmp = if (bytes != null) decodeWallpaper(bytes, 1600) else null
                bmp != null && dest.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
            } catch (_: Exception) {
                false
            }
            if (ok) {
                PlayerStore.saveWallpaper(app, "custom")
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(wallpaperMode = "custom", wallpaperVersion = it.wallpaperVersion + 1)
                    }
                }
            }
        }
    }

    /** إزالة صورة الخلفية والرجوع لخلفية الثيم. */
    fun clearCustomWallpaper() {
        try {
            PlayerStore.customWallpaperFile(app).delete()
        } catch (_: Exception) {
            // لا مشكلة — هنرجع للثيم على أي حال
        }
        PlayerStore.saveWallpaper(app, "theme")
        _uiState.update {
            it.copy(wallpaperMode = "theme", wallpaperVersion = it.wallpaperVersion + 1)
        }
    }

    /** فك صورة مصغّرة مع تصحيح اتجاه EXIF. */
    private fun decodeWallpaper(bytes: ByteArray, maxSize: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize ||
                bounds.outHeight / (sample * 2) >= maxSize
            ) {
                // بنصغّر بس لو البعدين لسه أكبر من الحد بعد التصغير
                if (bounds.outWidth / (sample * 2) < maxSize &&
                    bounds.outHeight / (sample * 2) < maxSize
                ) {
                    break
                }
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            // تصحيح الاتجاه من EXIF (صور الهواتف غالباً بتبقى ملفوفة)
            val rotation = try {
                when (ExifInterface(bytes.inputStream())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }
            if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                if (rotated !== bmp) {
                    bmp.recycle()
                    bmp = rotated
                }
            }
            // حد أقصى أدق للبعد الأكبر (بعد التصغير بالعينة)
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > maxSize) {
                val scale = maxSize.toFloat() / longest.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== bmp) {
                    bmp.recycle()
                    bmp = scaled
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    fun customWallpaperFile(): File = PlayerStore.customWallpaperFile(app)

    // ----------------------------------------------------------------------
    // الكلمات
    // ----------------------------------------------------------------------
    fun saveLyrics(trackId: Long, lrcText: String) {
        PlayerStore.saveLyrics(app, trackId, lrcText)
        _uiState.update { it.copy(lyricsVersion = it.lyricsVersion + 1) }
    }

    // ----------------------------------------------------------------------
    // المجلدات على الجهاز (تصفح بالمجلد — ميزة المشغّلات المدفوعة)
    // ----------------------------------------------------------------------
    fun foldersResolved(): List<FolderInfo> {
        val hidden = _uiState.value.hiddenIds
        val groups = _uiState.value.tracks.filter { it.id !in hidden }.groupBy { t ->
            t.path?.substringBeforeLast('/', "")?.ifBlank { "" } ?: ""
        }
        return groups.map { (dir, ts) ->
            FolderInfo(
                path = dir,
                name = dir.substringAfterLast('/').ifBlank { "أغاني الجهاز" },
                tracks = ts.sortedBy { it.title.lowercase() }
            )
        }.sortedByDescending { it.tracks.size }
    }

    // ----------------------------------------------------------------------
    // راديو «أغاني زي دي» — نفس الفنان والألبوم والأكثر تشغيلاً
    // ----------------------------------------------------------------------
    fun similarTo(track: MusicTrack, limit: Int = 25): List<MusicTrack> {
        val all = _uiState.value.tracks.filter { it.id !in _uiState.value.hiddenIds }
        val sameArtist = all.filter { it.id != track.id && it.artist == track.artist }
            .shuffled().take(12)
        val sameAlbum = all.filter {
            it.id != track.id && it.album.isNotBlank() && it.album == track.album
        }.shuffled().take(8)
        val topPlayed = mostPlayedResolved(30)
        val out = mutableListOf(track)
        (sameArtist + sameAlbum + topPlayed).forEach { t ->
            if (out.none { it.id == t.id }) out += t
        }
        return out.take(limit)
    }

    fun playSimilar(track: MusicTrack) {
        val queue = similarTo(track)
        if (queue.isNotEmpty()) engineRef.setQueue(queue, track.id, autoplay = true)
    }

    // ----------------------------------------------------------------------
    // النسخ الاحتياطي (تصدير/استعادة كل بيانات المشغّل)
    // ----------------------------------------------------------------------
    fun exportBackupTo(uri: Uri, onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val msg = try {
                val json = PlayerStore.exportBackup(app)
                val ok = app.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    true
                } ?: false
                if (ok) "اتصدّرت النسخة الاحتياطية بنجاح" else "مقدرتش أكتب الملف — جرّب مكان تاني"
            } catch (_: Exception) {
                "مقدرتش أصدّر النسخة — جرّب من جديد"
            }
            withContext(Dispatchers.Main) { onDone(msg) }
        }
    }

    fun importBackupFrom(uri: Uri, onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val msg = try {
                val text = app.contentResolver.openInputStream(uri)?.use { input ->
                    input.readBytes().toString(Charsets.UTF_8)
                } ?: ""
                val result = if (text.isBlank()) -1 else PlayerStore.importBackup(app, text)
                if (result >= 0) {
                    refreshFromStore()
                    "اتاستعدت النسخة بنجاح — أهلاً ببياناتك من جديد"
                } else {
                    "الملف ده مش نسخة احتياطية صالحة من Sound ASO"
                }
            } catch (_: Exception) {
                "مقدرتش أقرأ الملف — اتأكد إنه نسخة احتياطية صحيحة"
            }
            withContext(Dispatchers.Main) { onDone(msg) }
        }
    }

    /** إعادة تحميل كل الحالة من التخزين (بعد استعادة نسخة احتياطية). */
    private fun refreshFromStore() {
        val eq = PlayerStore.loadEq(app)
        engineRef.applyEq(eq)
        engineRef.setRepeatMode(PlayerStore.loadRepeatMode(app))
        engineRef.setShuffle(PlayerStore.loadShuffle(app))
        engineRef.setSpeed(PlayerStore.loadSpeed(app))
        engineRef.setCrossfade(
            PlayerStore.loadCrossfade(app),
            PlayerStore.loadCrossfadeSec(app)
        )
        _uiState.update {
            it.copy(
                favorites = PlayerStore.loadFavorites(app),
                hiddenIds = PlayerStore.loadHiddenIds(app),
                playlists = PlayerStore.loadPlaylists(app),
                recents = PlayerStore.loadRecents(app),
                playCounts = PlayerStore.playCounts(app),
                eq = eq,
                wallpaperMode = PlayerStore.loadWallpaper(app),
                themeId = PlayerStore.loadThemeId(app),
                wallpaperDim = PlayerStore.loadWallpaperDim(app),
                wallpaperBlur = PlayerStore.loadWallpaperBlur(app),
                surfaceAlpha = PlayerStore.loadSurfaceAlpha(app),
                keepScreenOn = PlayerStore.loadKeepScreenOn(app),
                lyricsVersion = it.lyricsVersion + 1
            )
        }
    }

    // ----------------------------------------------------------------------
    // التحديد المتعدد (ضغطة مطوّلة على أغنية) والإجراءات الجماعية
    // ----------------------------------------------------------------------
    /** الشاشة الحالية بتقول الأغاني الظاهرة فيها (للتحديد الكل). */
    fun setSelectionScope(ids: List<Long>) {
        if (_uiState.value.selectionScope != ids) {
            _uiState.update { it.copy(selectionScope = ids) }
        }
    }

    fun startSelection(trackId: Long) =
        _uiState.update { it.copy(selectedIds = it.selectedIds + trackId) }

    fun toggleSelected(trackId: Long) = _uiState.update {
        it.copy(selectedIds = if (trackId in it.selectedIds) it.selectedIds - trackId else it.selectedIds + trackId)
    }

    fun clearSelection() = _uiState.update {
        if (it.selectedIds.isEmpty()) it else it.copy(selectedIds = emptySet())
    }

    fun selectAllInScope() = _uiState.update { it.copy(selectedIds = it.selectionScope.toSet()) }

    /** الأغاني المحددة بترتيب المكتبة. */
    fun selectedTracks(): List<MusicTrack> {
        val st = _uiState.value
        return st.tracks.filter { it.id in st.selectedIds }
    }

    fun favoriteSelected() {
        val tracks = selectedTracks()
        if (tracks.isEmpty()) return
        // لو كلهم مفضلة → نشيلهم كلهم، غير كده نضيف الباقي
        val allFav = tracks.all { isFavorite(it.id) }
        tracks.forEach { t ->
            if (isFavorite(t.id) == allFav) PlayerStore.toggleFavorite(app, t.id)
        }
        _uiState.update { it.copy(favorites = PlayerStore.loadFavorites(app)) }
    }

    /** إضافة المحدد للطابور: playNext=true يحطهم بعد الأغنية الحالية بنفس الترتيب. */
    fun queueSelected(playNext: Boolean) {
        val tracks = selectedTracks()
        val ordered = if (playNext) tracks.asReversed() else tracks
        ordered.forEach { engineRef.enqueueTrack(it, playNext) }
    }

    fun addSelectedToPlaylist(playlistId: String) {
        val ids = _uiState.value.selectedIds.toList()
        PlayerStore.addToPlaylist(app, playlistId, ids)
        refreshPlaylists()
    }

    fun createPlaylistWithSelected(name: String) {
        val ids = _uiState.value.selectedIds.toList()
        val created = PlayerStore.createPlaylist(app, name)
        PlayerStore.addToPlaylist(app, created.id, ids)
        refreshPlaylists()
    }

    private var pendingDelete: List<MusicTrack> = emptyList()

    /** يبدأ حذف المحدد من الجهاز. لو رجّع Confirm لازم الواجهة تعرض نافذة النظام. */
    fun beginDeleteSelected(): TrackDeleter.Outcome {
        val tracks = selectedTracks()
        pendingDelete = tracks
        val outcome = TrackDeleter.start(app, tracks)
        if (outcome is TrackDeleter.Outcome.Removed) {
            pendingDelete = emptyList()
            onTracksRemoved(outcome.ids)
        } else if (outcome is TrackDeleter.Outcome.NeedsPermission) {
            pendingDelete = emptyList()
        }
        return outcome
    }

    /** بعد رد المستخدم على نافذة الحذف: بنحسب اللي اتشال فعلاً ونظّف كل حاجة مرتبطة. */
    fun finishDeleteSelected(): Int {
        val tracks = pendingDelete
        pendingDelete = emptyList()
        if (tracks.isEmpty()) return 0
        val removed = TrackDeleter.finish(app, tracks)
        onTracksRemoved(removed)
        return removed.size
    }

    /** تنظيف المكتبة والقوائم والمفضلة والطابور والكاش بعد حذف أغاني من الجهاز. */
    private fun onTracksRemoved(ids: Set<Long>) {
        if (ids.isEmpty()) return
        ids.forEach { ArtworkLoader.forget(it) }
        PlayerStore.removeTracks(app, ids)
        ids.forEach { engineRef.removeFromQueue(it) }
        val remaining = _uiState.value.tracks.filter { it.id !in ids }
        byId = remaining.associateBy { it.id }
        viewModelScope.launch(Dispatchers.IO) { MusicLibrary.saveCache(app, remaining) }
        _uiState.update {
            it.copy(
                tracks = remaining,
                selectedIds = it.selectedIds - ids,
                favorites = PlayerStore.loadFavorites(app),
                hiddenIds = PlayerStore.loadHiddenIds(app),
                playlists = PlayerStore.loadPlaylists(app),
                recents = PlayerStore.loadRecents(app),
                playCounts = PlayerStore.playCounts(app)
            )
        }
    }

    fun setKeepScreenOn(on: Boolean) {
        PlayerStore.saveKeepScreenOn(app, on)
        _uiState.update { it.copy(keepScreenOn = on) }
    }

    fun setCrossfade(on: Boolean, sec: Int) = engineRef.setCrossfade(on, sec)

    // ----------------------------------------------------------------------
    // تصدير الريمكس كملف صوتي حقيقي (PCM mix → AAC → M4A)
    // ----------------------------------------------------------------------
    private val _mixExport = MutableStateFlow(MixExportState())
    val mixExport: StateFlow<MixExportState> = _mixExport.asStateFlow()

    private var audioMixer: AudioMixer? = null

    /**
     * يصدّر اللوحتين لملف M4A في المسار اللي اختاره المستخدم.
     * العملية كلها على الجهاز (فك ترميز → مزج PCM → ترميز AAC) وعلى خيط خلفي.
     */
    fun exportRemix(uri: Uri, options: MixOptions) {
        if (_mixExport.value.running) return
        val remix = remixEngineRef.state.value
        val trackA = remix.deckA.track
        val trackB = remix.deckB.track
        if (trackA == null && trackB == null) {
            _mixExport.value = MixExportState(
                message = "اختَر أغنية على لوحة واحدة على الأقل قبل التصدير."
            )
            return
        }
        val mixer = AudioMixer(app)
        audioMixer = mixer
        _mixExport.value = MixExportState(running = true, percent = 0, phase = "بنبدأ التصدير…")
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    mixer.renderToM4a(uri, trackA, trackB, options) { progress ->
                        _mixExport.value = MixExportState(
                            running = true,
                            percent = progress.percent.coerceIn(0, 100),
                            phase = progress.phase
                        )
                    }
                }
            }
            audioMixer = null
            _mixExport.value = outcome.fold(
                onSuccess = { durationMs ->
                    MixExportState(
                        running = false,
                        percent = 100,
                        phase = "تم",
                        message = "تم تصدير الريمكس (${SongRepository.formatDuration((durationMs / 1000).toInt())}) كملف M4A.",
                        resultUri = uri,
                        durationMs = durationMs
                    )
                },
                onFailure = { error ->
                    val text = when (error) {
                        is MixCancelled -> "اتلغى التصدير."
                        is MixException -> error.message ?: "مقدرناش نصدّر الريمكس."
                        else -> "حصلت مشكلة وإحنا بنصدّر الريمكس. جرّب أغانيتين تانيتين أو مساحة تخزين تانية."
                    }
                    MixExportState(message = text)
                }
            )
        }
    }

    fun cancelMixExport() {
        audioMixer?.cancel()
    }

    fun clearMixExportMessage() {
        if (!_mixExport.value.running) _mixExport.value = MixExportState()
    }

    // ----------------------------------------------------------------------
    // تكرار القوائم تلقائياً + استوديو الريمكس
    // ----------------------------------------------------------------------
    /** تشغيل/إيقاف التكرار التلقائي لكل القوائم (افتراضياً مفتوح). */
    fun setAutoLoop(on: Boolean) = engineRef.setAutoLoop(on)

    /** يبدأ ريمكس بالأغنية الحالية + أغنية شبهها على اللوحة التانية. */
    fun startRemixWith(track: MusicTrack) {
        remixEngineRef.loadTrack(RemixDeck.A, track)
        val partner = similarTo(track, 6).firstOrNull { it.id != track.id }
        if (partner != null) {
            remixEngineRef.loadTrack(RemixDeck.B, partner)
        }
    }

    fun applyRemixPreset(preset: RemixPreset): Int =
        remixEngineRef.applyPreset(preset) { id -> trackById(id) }

    fun saveRemixPreset(name: String): RemixPreset = remixEngineRef.saveCurrentAsPreset(name)

    /**
     * حركة الريمكس المتاحة للتصدير (بادّات/لوب/فيدرات/سرعات). بترجع تسجيل
     * الجلسة الحالية؛ ولو مفيش تسجيل، بترجع حركة آخر بريست مفتوح.
     */
    fun remixEventsForExport(): List<RemixEvent> {
        val recorded = remixEngineRef.recordedEvents()
        if (recorded.isNotEmpty()) return recorded
        val autosave = RemixStore.loadAutosave(app) ?: return emptyList()
        return RemixStore.parseEvents(autosave.eventsJson)
    }

    fun remixPresets(): List<RemixPreset> = RemixStore.loadPresets(app)

    fun deleteRemixPreset(presetId: String): List<RemixPreset> =
        RemixStore.deletePreset(app, presetId)

    fun persistRemixSession() = remixEngineRef.persist()

    // ----------------------------------------------------------------------
    // اختصارات للمحرك
    // ----------------------------------------------------------------------
    fun startSleepTimer(minutes: Int) = engineRef.startSleepTimer(minutes)
    fun cancelSleepTimer() = engineRef.cancelSleepTimer()
}
