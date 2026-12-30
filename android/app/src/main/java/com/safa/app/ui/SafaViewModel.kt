package com.safa.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safa.app.api.ProgressFileRequestBody
import com.safa.app.api.SafaApiClient
import com.safa.app.api.ServerConfig
import com.safa.app.api.copyUriToTempFile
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
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.HttpException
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
    val uploadPercent: Int = 0,
    val serverProgress: Int = 0,
    val stageLabel: String = "",
    val queuePosition: Int = 0,
    val errorMessage: String? = null,
    val result: HistoryEntry? = null,
    val history: List<HistoryEntry> = emptyList(),
    val liteMode: Boolean = false,
    val liteProgressText: String? = null,
    val isPro: Boolean = false,
    val freeRemaining: Int? = null,
    val stems4: Boolean = false,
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
    private var apiInstance: com.safa.app.api.SafaApi? = null
    private val api: com.safa.app.api.SafaApi
        get() = apiInstance ?: SafaApiClient.create(app).also { apiInstance = it }

    init {
        _state.update { it.copy(history = HistoryStore.load(app)) }
        refreshLimits()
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
                errorMessage = null, serverProgress = 0, uploadPercent = 0, liteProgressText = null)
        }
    }

    fun setLiteMode(enabled: Boolean) = _state.update { it.copy(liteMode = enabled) }
    fun setStems4(enabled: Boolean) = _state.update { it.copy(stems4 = enabled) }

    // ----------------------------------------------------------------------
    // الحد اليومي / برو
    // ----------------------------------------------------------------------
    fun refreshLimits() {
        viewModelScope.launch {
            try {
                val lim = withContext(Dispatchers.IO) { api.limits() }
                _state.update {
                    it.copy(isPro = lim.isPro, freeRemaining = lim.remaining)
                }
            } catch (_: Exception) {
                // السيرفر مش متاح دلوقتي — الواجهة تفضل شغالة بقيم افتراضية
            }
        }
    }

    fun reloadApi() {
        apiInstance = SafaApiClient.create(app)
        refreshLimits()
    }

    // ----------------------------------------------------------------------
    // بدء الفصل
    // ----------------------------------------------------------------------
    fun startSeparation() {
        val sel = _state.value.selected ?: return
        workJob?.cancel()
        workJob = viewModelScope.launch {
            if (_state.value.liteMode) runLite(sel) else runServer(sel)
        }
    }

    fun cancelWork() {
        workJob?.cancel()
        workJob = null
        _state.update {
            it.copy(phase = JobPhase.IDLE, uploadPercent = 0, serverProgress = 0,
                liteProgressText = null)
        }
    }

    private suspend fun runServer(sel: SelectedSong) {
        _state.update {
            it.copy(phase = JobPhase.UPLOADING, uploadPercent = 0, serverProgress = 0,
                errorMessage = null, result = null, savedToMusic = false)
        }
        try {
            // انسخ الملف لملف مؤقت (الـ Uri ممكن يكون من أي مصدر)
            val tempFile = withContext(Dispatchers.IO) {
                copyUriToTempFile(app, sel.uri, sel.title + ".audio")
            }
            val body = ProgressFileRequestBody(tempFile) { pct ->
                _state.update { it.copy(uploadPercent = pct) }
            }
            val part = MultipartBody.Part.createFormData("file", tempFile.name, body)

            val job = api.separate(
                file = part,
                stems = if (_state.value.stems4 && _state.value.isPro) 4 else 2,
                wav = _state.value.isPro
            )
            val jobId = job.jobId
            _state.update {
                it.copy(phase = JobPhase.PROCESSING, stageLabel = "في الانتظار…")
            }

            // استطلاع الحالة حتى الانتهاء
            var status = api.status(jobId)
            while (currentCoroutineContext().isActive && status.status != "done" && status.status != "error") {
                _state.update {
                    it.copy(
                        serverProgress = status.progress,
                        stageLabel = status.stageLabel.ifBlank { "بنفصل الصوت عن الموسيقى…" },
                        queuePosition = status.queuePosition
                    )
                }
                delay(2000)
                status = api.status(jobId)
            }
            if (status.status == "error") {
                throw IllegalStateException(
                    status.error ?: "السيرفر مشغول دلوقتي. حاول تاني بعد شوية."
                )
            }

            val info = status.result
                ?: throw IllegalStateException("الفصل خلص بس من غير نتيجة — حاول تاني.")
            val vocalsUrl = SafaApiClient.absoluteUrl(app, info.vocals)
                ?: throw IllegalStateException("مفيش رابط للصوت بس في النتيجة.")
            val musicUrl = SafaApiClient.absoluteUrl(app, info.music)
                ?: throw IllegalStateException("مفيش رابط للموسيقى بس في النتيجة.")

            _state.update { it.copy(phase = JobPhase.DOWNLOADING, stageLabel = "بننزّل النتيجة لتليفونك…" ) }

            val dir = HistoryStore.resultsDir(app)
            val vocalsFile = downloadToFile(vocalsUrl, File(dir, "vocals_$jobId.mp3"))
            val musicFile = downloadToFile(musicUrl, File(dir, "music_$jobId.mp3"))

            val stemFiles = mutableMapOf<String, String>()
            info.stems?.forEach { (name, url) ->
                val abs = SafaApiClient.absoluteUrl(app, url) ?: return@forEach
                val f = downloadToFile(abs, File(dir, "stem_${name}_$jobId.mp3"))
                stemFiles[name] = f.absolutePath
            }

            // انسخ الأصلي محلياً كمان عشان المشغّلة تقدر تبدّل فورياً
            val origLocal = try {
                File(dir, "original_$jobId${extOf(sel.title)}").also {
                    withContext(Dispatchers.IO) {
                        app.contentResolver.openInputStream(sel.uri)?.use { input ->
                            it.outputStream().use { out -> input.copyTo(out) }
                        }
                    }
                }.takeIf { it.exists() && it.length() > 0 }?.absolutePath
            } catch (_: Exception) { null }

            val entry = HistoryEntry(
                id = jobId,
                title = sel.title,
                durationSec = sel.durationSec,
                createdAt = System.currentTimeMillis(),
                engine = info.engine ?: "demucs",
                originalPath = origLocal,
                vocalsPath = vocalsFile.absolutePath,
                musicPath = musicFile.absolutePath,
                stems = stemFiles,
                isLite = false
            )
            HistoryStore.add(app, entry)
            _state.update {
                it.copy(
                    phase = JobPhase.DONE, result = entry,
                    history = HistoryStore.load(app), serverProgress = 100
                )
            }
            Notifications.notifyDone(app, sel.title)
            refreshLimits()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.update { it.copy(phase = JobPhase.ERROR, errorMessage = friendlyError(e)) }
        }
    }

    private suspend fun runLite(sel: SelectedSong) {
        _state.update {
            it.copy(phase = JobPhase.PROCESSING, liteProgressText = "بنفصل على تليفونك من غير نت…",
                errorMessage = null, result = null, savedToMusic = false)
        }
        try {
            val lite = LiteSeparator(app)
            if (!lite.modelAvailable()) {
                throw LiteSeparator.LiteException(
                    "نموذج الوضع الخفيف مش مضمّن في نسخة التطبيق دي. " +
                    "استخدم «فصل بالسيرفر» للجودة الكاملة."
                )
            }
            val res = lite.separate(sel.uri, sel.durationSec)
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
                engine = "lite-mdx",
                vocalsPath = vocalsFile.absolutePath,
                musicPath = musicFile.absolutePath,
                isLite = true
            )
            HistoryStore.add(app, entry)
            _state.update {
                it.copy(
                    phase = JobPhase.DONE, result = entry, liteProgressText = null,
                    serverProgress = 100, history = HistoryStore.load(app)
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

    private suspend fun downloadToFile(url: String, dest: File): File =
        withContext(Dispatchers.IO) {
            val body = api.download(url)
            dest.parentFile?.mkdirs()
            body.byteStream().use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            }
            dest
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
        is HttpException -> when (e.code()) {
            400 -> "السيرفر رفض الملف ده. ممكن يكون مش صوت صالح أو تالف."
            413 -> "الملف كبير أوي تعدى ٥٠ ميجا."
            429 -> "خلصت أغاني النهاردة في الخطة المجانية. استنى لبكرة أو اشترك في برو."
            404 -> "النتيجة انتهت صلاحيتها (بتتمسح بعد ساعة). أعد الفصل من جديد."
            in 500..599 -> "السيرفر مشغول دلوقتي. حاول تاني بعد شوية."
            else -> "حصلت مشكلة (${e.code()}). جرّب تاني."
        }
        is IOException -> "مفيش اتصال بالإنترنت. شيّك على النت وجرّب تاني."
        is IllegalStateException -> e.message ?: "حصلت مشكلة. جرّب تاني."
        else -> e.message ?: "حصلت مشكلة غير متوقعة. جرّب تاني."
    }

    private fun extOf(title: String): String {
        val ext = title.substringAfterLast('.', "")
        return if (ext.isNotBlank() && ext.length <= 5) ".$ext" else ".audio"
    }
}
