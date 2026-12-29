package com.safa.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safa.app.data.EqState
import com.safa.app.data.MusicLibrary
import com.safa.app.data.MusicTrack
import com.safa.app.data.Playlist
import com.safa.app.data.PlayerStore
import kotlinx.coroutines.Dispatchers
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
    val playlists: List<Playlist> = emptyList(),
    val recents: List<Long> = emptyList(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val eq: EqState = EqState(),
    val wallpaperMode: String = "preset:0",
    /** بيزيد كل مرة تتغير كلمات أغنية — عشان الواجهة تعيد التحميل */
    val lyricsVersion: Int = 0
)

/**
 * عقل مشغّل Sound ASO: المكتبة السريعة، القوائم، المفضلة، الإحصائيات،
 * وحدة الصوت، الخلفية — والمحرك (PlayerEngine) بيتكلم مع الواجهة مباشرة.
 */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application

    private val engineRef: PlayerEngine by lazy {
        PlayerHolder.engine ?: throw IllegalStateException("PlayerEngine غير مهيأ")
    }
    val engine: PlayerEngine get() = engineRef

    val playerState: StateFlow<EngineState> get() = engineRef.state

    private var byId: Map<Long, MusicTrack> = emptyMap()

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            tracks = MusicLibrary.loadCache(app).also { list ->
                byId = list.associateBy { it.id }
            },
            favorites = PlayerStore.loadFavorites(app),
            playlists = PlayerStore.loadPlaylists(app),
            recents = PlayerStore.loadRecents(app),
            playCounts = PlayerStore.playCounts(app),
            eq = PlayerStore.loadEq(app),
            wallpaperMode = PlayerStore.loadWallpaper(app)
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    init {
        PlayerHolder.init(app)
        // تطبيق إعدادات الصوت المحفوظة على المحرك فوراً
        engineRef.applyEq(_uiState.value.eq)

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
                emptyList()
            }
            if (scanned.isNotEmpty()) {
                MusicLibrary.saveCache(app, scanned)
            }
            withContext(Dispatchers.Main) {
                byId = scanned.associateBy { it.id }
                _uiState.update {
                    it.copy(
                        tracks = scanned,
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
        var list = if (q.isEmpty()) st.tracks else st.tracks.filter { it.searchKey.contains(q) }
        list = when (st.sortMode) {
            SortMode.RECENT -> list.sortedByDescending { it.dateAddedSec }
            SortMode.TITLE -> list.sortedBy { it.title.lowercase() }
            SortMode.ARTIST -> list.sortedBy { it.artist.lowercase() }
            SortMode.LONGEST -> list.sortedByDescending { it.durationMs }
            SortMode.MOST_PLAYED -> list.sortedByDescending { st.playCounts[it.id] ?: 0 }
        }
        return list
    }

    fun trackById(id: Long): MusicTrack? = byId[id]

    // ----------------------------------------------------------------------
    // التشغيل
    // ----------------------------------------------------------------------
    fun playTrack(track: MusicTrack, queue: List<MusicTrack>) {
        engineRef.setQueue(queue, track.id, autoplay = true)
    }

    fun playQueue(queue: List<MusicTrack>, startTrack: MusicTrack) {
        engineRef.setQueue(queue, startTrack.id, autoplay = true)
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

    fun favoritesResolved(): List<MusicTrack> =
        _uiState.value.tracks.filter { _uiState.value.favorites.contains(it.id) }
            .sortedBy { it.title.lowercase() }

    fun recentsResolved(): List<MusicTrack> =
        _uiState.value.recents.mapNotNull { byId[it] }

    fun mostPlayedResolved(limit: Int = 10): List<MusicTrack> {
        val counts = _uiState.value.playCounts
        return _uiState.value.tracks
            .filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
            .take(limit)
    }

    // ----------------------------------------------------------------------
    // قوائم التشغيل
    // ----------------------------------------------------------------------
    fun createPlaylist(name: String) {
        PlayerStore.createPlaylist(app, name)
        refreshPlaylists()
    }

    fun deletePlaylist(playlistId: String) {
        PlayerStore.deletePlaylist(app, playlistId)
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

    fun playlistTracks(playlist: Playlist): List<MusicTrack> =
        playlist.trackIds.mapNotNull { byId[it] }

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
    // الخلفية
    // ----------------------------------------------------------------------
    fun setWallpaperPreset(index: Int) {
        val mode = "preset:$index"
        PlayerStore.saveWallpaper(app, mode)
        _uiState.update { it.copy(wallpaperMode = mode) }
    }

    fun setWallpaperCustom(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val dest = PlayerStore.customWallpaperFile(app)
            val ok = try {
                app.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                }
                dest.exists() && dest.length() > 0
            } catch (_: Exception) {
                false
            }
            if (ok) {
                PlayerStore.saveWallpaper(app, "custom")
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(wallpaperMode = "custom") }
                }
            }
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
    // اختصارات للمحرك
    // ----------------------------------------------------------------------
    fun startSleepTimer(minutes: Int) = engineRef.startSleepTimer(minutes)
    fun cancelSleepTimer() = engineRef.cancelSleepTimer()
}
