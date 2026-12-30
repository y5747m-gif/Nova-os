package com.safa.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safa.app.data.DeviceSong
import com.safa.app.data.DownloadStore
import com.safa.app.data.FileMeta
import com.safa.app.data.HistoryEntry
import com.safa.app.data.HistoryStore
import com.safa.app.data.Notifications
import com.safa.app.data.SongRepository
import com.safa.app.lite.LiteSeparator
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** مراحل رحلة الأغنية في الواجهة. */
enum class JobPhase { IDLE, UPLOADING, PROCESSING, DOWNLOADING, DONE, ERROR }

data class SafaUiState(
    val songs: List<DeviceSong> = emptyList(),
    val songsLoading: Boolean = false,
    val searchQuery: String = "",
    val selected: SelectedSong? = null,
    val phase: JobPhase = JobPhase.IDLE,
    val errorMessage: String? = null,
    val result: HistoryEntry? = null,
    val history: List<HistoryEntry> = emptyList(),
    val liteProgressText: String? = null,
    val savedToMusic: Boolean = false
)

data class SelectedSong(
    val uri: Uri,
    val title: String,
    val artist: String = "",
    val durationSec: Int = 0,
    val sizeBytes: Long = 0L,
    val fromDeviceLibrary: Boolean = false
)

class SafaViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val _state = MutableStateFlow(SafaUiState())
    val state: StateFlow<SafaUiState> = _state.asStateFlow()

    private var workJob: Job? = null

    init {
        _state.update { it.copy(history = HistoryStore.load(app)) }
    }

    // ----------------------------------------------------------------------
    // مكتبة الجهاز
    // ----------------------------------------------------------------------
    fun loadSongs() {
        if (_state.value.songsLoading) return
        _state.update { it.copy(songsLoading = true) }
        viewModelScope.launch(Dispatchers.IO) {
            val songs = try {
                SongRepository.loadDeviceSongs(app)
            } catch (_: Exception) {
                emptyList()
            }
            _state.update { it.copy(songs = songs, songsLoading = false) }
        }
    }

    fun onSearchChange(q: String) = _state.update { it.copy(searchQuery = q) }

    fun filteredSongs(): List<DeviceSong> {
        val q = _state.value.searchQuery.trim()
        return if (q.isEmpty()) _state.value.songs
        else _state.value.songs.filter {
            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }

    // ----------------------------------------------------------------------
    // الاختيار (من المكتبة أو من ملف أو من مشاركة)
    // ----------------------------------------------------------------------
    fun selectDeviceSong(song: DeviceSong) {
        _state.update {
            it.copy(
                selected = SelectedSong(
                    uri = song.uri, title = song.title, artist = song.artist,
                    durationSec = song.durationSec, fromDeviceLibrary = true
                ),
                result = null, errorMessage = null, phase = JobPhase.IDLE, savedToMusic = false
            )
        }
    }

    fun selectFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val meta: FileMeta = SongRepository.fileInfo(app, uri)
            _state.update {
                it.copy(
                    selected = SelectedSong(
                        uri = uri, title = meta.title,
                        durationSec = meta.durationSec, sizeBytes = meta.sizeBytes
                    ),
                    result = null, errorMessage = null, phase = JobPhase.IDLE, savedToMusic = false
                )
            }
        }
    }

    fun clearSelection() {
        workJob?.cancel()
        _state.update {
            it.copy(selected = null, result = null, phase = JobPhase.IDLE,
                errorMessage = null, liteProgressText = null)
        }
    }

    // ----------------------------------------------------------------------
    // بدء الفصل
    // ----------------------------------------------------------------------
    fun startSeparation() {
        val sel = _state.value.selected ?: return
        workJob?.cancel()
        workJob = viewModelScope.launch {
            runLite(sel)
        }
    }

    fun cancelWork() {
        workJob?.cancel()
        workJob = null
        _state.update {
            it.copy(phase = JobPhase.IDLE, liteProgressText = null)
        }
    }

    private suspend fun runLite(sel: SelectedSong) {
        _state.update {
            it.copy(phase = JobPhase.PROCESSING, liteProgressText = "بنفصل على تليفونك من غير نت…",
                errorMessage = null, result = null, savedToMusic = false)
        }
        try {
            val lite = LiteSeparator(app)
            var lastPct = -1
            val res = lite.separate(sel.uri, sel.durationSec) { frac ->
                val pct = (frac.coerceIn(0f, 1f) * 100).toInt()
                if (pct != lastPct) {
                    lastPct = pct
                    _state.update {
                        it.copy(liteProgressText = "بنفصل على جهازك… $pct٪")
                    }
                }
            }
            val dir = HistoryStore.resultsDir(app)
            val stamp = System.currentTimeMillis()
            val vocalsFile = File(dir, "lite_vocals_$stamp.wav").also {
                res.vocalsFile.copyTo(it, overwrite = true)
            }
            val musicFile = File(dir, "lite_music_$stamp.wav").also {
                res.musicFile.copyTo(it, overwrite = true)
            }
            val entry = HistoryEntry(
                id = "lite_$stamp",
                title = sel.title,
                durationSec = sel.durationSec,
                createdAt = stamp,
                engine = if (res.engineKind == "mdx") "lite-mdx" else "lite-dsp",
                vocalsPath = vocalsFile.absolutePath,
                musicPath = musicFile.absolutePath,
                isLite = true
            )
            HistoryStore.add(app, entry)
            _state.update {
                it.copy(
                    phase = JobPhase.DONE, result = entry, liteProgressText = null,
                    history = HistoryStore.load(app)
                )
            }
            Notifications.notifyDone(app, sel.title)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            val msg = (e as? LiteSeparator.LiteException)?.message
                ?: friendlyError(e)
            _state.update { it.copy(phase = JobPhase.ERROR, errorMessage = msg, liteProgressText = null) }
        }
    }

    // ----------------------------------------------------------------------
    // الحفظ في Music/Safa + إعادة فتح من السجل
    // ----------------------------------------------------------------------
    fun saveResultToMusic(entry: HistoryEntry, kind: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val path = when (kind) {
                "vocals" -> entry.vocalsPath
                "music" -> entry.musicPath
                else -> entry.stems[kind.removePrefix("stem_")]
            } ?: return@launch
            val src = File(path)
            if (!src.exists()) {
                _state.update { it.copy(errorMessage = "الملف الناتج مش موجود على الجهاز.") }
                return@launch
            }
            val ext = src.extension.ifBlank { if (entry.isLite) "wav" else "mp3" }
            val suffix = when (kind) {
                "vocals" -> "الصوت بس"
                "music" -> "الموسيقى بس"
                else -> kind.removePrefix("stem_")
            }
            val name = DownloadStore.safeFileName(entry.title, suffix, ext)
            val ok = DownloadStore.saveToMusicSafa(app, src, name)
            _state.update {
                it.copy(
                    savedToMusic = ok,
                    errorMessage = if (ok) null else "مقدرتش أحفظ في Music/Safa. جرّب من جديد."
                )
            }
        }
    }

    fun openHistory(entry: HistoryEntry) {
        _state.update {
            it.copy(result = entry, phase = JobPhase.DONE, errorMessage = null)
        }
    }

    fun deleteHistory(entry: HistoryEntry) {
        HistoryStore.remove(app, entry.id)
        _state.update {
            it.copy(
                history = HistoryStore.load(app),
                result = if (it.result?.id == entry.id) null else it.result,
                phase = if (it.result?.id == entry.id) JobPhase.IDLE else it.phase
            )
        }
    }

    /** مسح كل سجل الفصل المحفوظ على الجهاز. */
    fun clearHistory() {
        HistoryStore.clear(app)
        _state.update {
            it.copy(
                history = emptyList(),
                result = null,
                phase = if (it.phase == JobPhase.DONE) JobPhase.IDLE else it.phase
            )
        }
    }

    fun dismissError() = _state.update { it.copy(errorMessage = null, phase = if (it.phase == JobPhase.ERROR) JobPhase.IDLE else it.phase) }

    // ----------------------------------------------------------------------
    private fun friendlyError(e: Throwable): String = when (e) {
        is IOException -> "حصلت مشكلة في قراءة الملف أو كتابته على الجهاز. جرّب تاني."
        is IllegalStateException -> e.message ?: "حصلت مشكلة. جرّب تاني."
        else -> e.message ?: "حصلت مشكلة غير متوقعة. جرّب تاني."
    }
}
