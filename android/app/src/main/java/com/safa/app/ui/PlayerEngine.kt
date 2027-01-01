package com.safa.app.ui

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.safa.app.data.EqState
import com.safa.app.data.MusicTrack
import com.safa.app.data.PlaybackService
import com.safa.app.data.PlayerWidget
import com.safa.app.data.PlayerStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** حالة محرك التشغيل — مصدر الحقيقة الوحيد للواجهة. */
data class EngineState(
    val queueIds: List<Long> = emptyList(),
    val currentTrackId: Long = -1L,
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: Int = Player.REPEAT_MODE_ALL,
    val shuffle: Boolean = false,
    /** تكرار القوائم تلقائياً (افتراضي من 2.4.0) — القائمة تلفّ كلها وما توقفش. */
    val autoLoop: Boolean = true,
    val speed: Float = 1f,
    val crossfade: Boolean = false,
    val crossfadeSec: Int = 4,
    /** باقي مؤقّت النوم بالملي ثانية — وسالب يعني مطفي */
    val sleepRemainingMs: Long = -1L,
    /** مؤقّت نوم «بعد الأغنية دي» شغال؟ */
    val sleepAfterTrack: Boolean = false,
    val trackChangedAt: Long = 0L,
    /** آخر خطأ تشغيل (للعرض على المستخدم بدل الصمت) */
    val errorMessage: String? = null
)

/** حامل المحرك على مستوى التطبيق — عشان الإشعار يقدر يوصله في أي وقت. */
object PlayerHolder {
    @Volatile
    var engine: PlayerEngine? = null

    fun init(context: Context): PlayerEngine {
        val existing = engine
        if (existing != null) return existing
        val created = PlayerEngine(context.applicationContext)
        engine = created
        return created
    }
}

/**
 * محرك مشغّل Sound ASO.
 *
 * - قائمة تشغيل حقيقية على ExoPlayer مع وضعي shuffle/repeat يدويين
 *   (الترتيب المخلط بيتحسب هنا عشان الواجهة تعرضه صح دايماً).
 * - وحدة تحكم صوت حقيقية: Equalizer ‏(5 نطاقات) + BassBoost + Virtualizer
 *   + LoudnessEnhancer على جلسة صوت المشغّل.
 * - فيجوالايزر حي (Visualizer FFT) للأنيميشن المتزامن مع الصوت.
 * - انتقال ناعم (Crossfade بالتلاشي) ومؤقّت نوم مع تلاشي تدريجي.
 * - سرعة تشغيل من 0.5× لحد 2×، وحفظ كل التفضيلات.
 */
class PlayerEngine(private val appContext: Context) {

    companion object {
        /** أقصى عدد أغاني نتعدّاها تلقائياً لو فيها مشكلة (بعد كده نعرض السبب). */
        private const val MAX_AUTO_SKIP = 8
    }

    val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    // القائمة الأساسية وترتيب التشغيل الفعلي (مخلط أو مرتب)
    private var baseQueue: List<MusicTrack> = emptyList()
    private var playOrder: List<MusicTrack> = emptyList()
    private var shuffleOn: Boolean = PlayerStore.loadShuffle(appContext)

    /** التكرار التلقائي: كل قائمة تتشغّل تلفّ وتكرر من الأول بدل ما تقف. */
    private var autoLoop: Boolean = PlayerStore.loadAutoLoop(appContext)

    // مؤثرات الصوت
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var visualizer: Visualizer? = null
    private var lastEq: EqState = PlayerStore.loadEq(appContext)
    @Volatile
    private var lastFft: ByteArray? = null
    private var visualizerWanted: Boolean = false

    // تلاشي ومؤقّت
    private var sleepDeadlineMs: Long = -1L
    private var sleepAfterTrackPending: Boolean = false
    private var errorRetryCount = 0
    /** عدّاد تخطي الأغاني المعطوبة — بيتصفّر بس لما التشغيل ينجح فعلاً. */
    private var autoSkipCount = 0
    private var wasFaded: Boolean = false
    /** بعد زر الإيقاف، أي حدث متأخر من المحرك مايرجعش الإشعار لوحدة. */
    private var playbackStopped = false

    init {
        // استعادة التفضيلات المحفوظة. التكرار التلقائي هو الافتراضي:
        // أي قائمة تتشغّل تلفّ كل أغانيها وتكرر من الأول، والتطبيق ما يفصلش.
        autoLoop = PlayerStore.loadAutoLoop(appContext)
        player.repeatMode = if (autoLoop) {
            Player.REPEAT_MODE_ALL
        } else {
            PlayerStore.loadRepeatMode(appContext)
        }
        player.setPlaybackSpeed(PlayerStore.loadSpeed(appContext))
        _state.update {
            it.copy(
                repeatMode = player.repeatMode,
                autoLoop = autoLoop,
                shuffle = shuffleOn,
                speed = player.playbackParameters.speed,
                crossfade = PlayerStore.loadCrossfade(appContext),
                crossfadeSec = PlayerStore.loadCrossfadeSec(appContext)
            )
        }
        PlayerBusAttach.register(this)

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    errorRetryCount = 0
                    autoSkipCount = 0
                    applyEq(lastEq) // المؤثرات تُنشأ فقط إن كانت مفعّلة أو واجهة الفيجوالايزر مفتوحة
                }
                if (playbackState == Player.STATE_ENDED) {
                    // القائمة خلصت. مع التكرار التلقائي (الافتراضي) بنلفّ للبداية
                    // ونكمّل شغل بدل ما نقفل الخدمة أو نوقف التطبيق.
                    if (playOrder.isNotEmpty() && (autoLoop || player.repeatMode == Player.REPEAT_MODE_ALL)) {
                        playbackStopped = false
                        runCatching {
                            player.seekTo(0, 0L)
                            player.volume = 1f
                            wasFaded = false
                            player.play()
                        }
                    } else {
                        playbackStopped = true
                        PlaybackService.stop(appContext)
                    }
                    PlayerWidget.updateAll(appContext)
                }
                pushState()
            }

            override fun onPlayerError(error: PlaybackException) {
                // بدل الصمت: محاولة استرداد واحدة ثم إظهار السبب للمستخدم
                val retryable = error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED
                if (retryable && errorRetryCount < 1 && player.currentMediaItem != null) {
                    errorRetryCount++
                    try {
                        val idx = player.currentMediaItemIndex
                        val pos = player.currentPosition
                        player.seekTo(idx, pos)
                        player.prepare()
                        player.play()
                        return
                    } catch (_: Exception) { /* نكمل لعرض الخطأ تحت */ }
                }
                // بدل ما نقف: نتعدّى الأغنية المعطوبة ونكمّل اللي بعدها،
                // وبعد عدد محاولات معقول نظهر الرسالة من غير ما نقفل التطبيق.
                if (playOrder.size > 1 && autoSkipCount < MAX_AUTO_SKIP) {
                    autoSkipCount++
                    errorRetryCount = 1
                    _state.update {
                        it.copy(errorMessage = "الأغنية دي فيها مشكلة — بنعدّيها ونكمّل اللي بعدها.")
                    }
                    runCatching {
                        player.seekToNextMediaItem()
                        player.prepare()
                        player.play()
                    }
                    pushState()
                    syncNotifier()
                    return
                }
                _state.update {
                    it.copy(errorMessage = "مقدرناش نشغّل الأغنية دي (${error.errorCodeName}). جرّب أغنية تانية، ولو المشكلة مستمرة أعد فتح التطبيق.")
                }
                pushState()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                errorRetryCount = 0
                if (sleepAfterTrackPending &&
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                ) {
                    // مؤقّت النوم «بعد الأغنية دي» — نقف بدل ما نكمّل للأغنية الجاية
                    sleepAfterTrackPending = false
                    _state.update { it.copy(sleepAfterTrack = false) }
                    player.pause()
                }
                _state.update {
                    it.copy(
                        currentTrackId = currentTrackIdFromPlayer(),
                        currentIndex = player.currentMediaItemIndex,
                        trackChangedAt = System.currentTimeMillis(),
                        errorMessage = null
                    )
                }
                syncNotifier()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                pushState()
                syncNotifier()
            }
        })

        startPositionLoop()
    }

    // ----------------------------------------------------------------------
    // القائمة والتشغيل
    // ----------------------------------------------------------------------
    fun setQueue(tracks: List<MusicTrack>, startTrackId: Long, autoplay: Boolean = true) {
        playbackStopped = false
        baseQueue = tracks
        // أي قائمة جديدة بتشتغل بنفس قاعدة التكرار التلقائي.
        if (autoLoop && player.repeatMode != Player.REPEAT_MODE_ONE) {
            player.repeatMode = Player.REPEAT_MODE_ALL
        }
        val startTrack = tracks.firstOrNull { it.id == startTrackId } ?: tracks.firstOrNull()
        buildOrder(pinnedFirstId = startTrack?.id)
        if (playOrder.isEmpty()) {
            player.clearMediaItems()
            _state.update { it.copy(queueIds = emptyList(), currentTrackId = -1, currentIndex = -1) }
            syncNotifier()
            return
        }
        val startIndex = playOrder.indexOfFirst { it.id == startTrack?.id }.coerceAtLeast(0)
        errorRetryCount = 0
        player.setMediaItems(playOrder.map { it.toMediaItem() }, startIndex, 0L)
        player.prepare()
        player.playWhenReady = autoplay
        if (autoplay) player.play()
        player.volume = 1f
        wasFaded = false
        sleepDeadlineMs = -1L
        sleepAfterTrackPending = false
        _state.update {
            it.copy(
                queueIds = playOrder.map { t -> t.id },
                currentTrackId = startTrack?.id ?: -1L,
                currentIndex = startIndex,
                shuffle = shuffleOn,
                sleepAfterTrack = false,
                trackChangedAt = System.currentTimeMillis(),
                errorMessage = null
            )
        }
        syncNotifier()
    }

    private fun buildOrder(pinnedFirstId: Long? = null) {
        playOrder = if (shuffleOn && baseQueue.isNotEmpty()) {
            val pinned = baseQueue.firstOrNull { it.id == pinnedFirstId }
            val rest = baseQueue.filter { it.id != pinnedFirstId }.shuffled()
            if (pinned != null) listOf(pinned) + rest else rest
        } else {
            baseQueue
        }
    }

    fun playAt(trackId: Long) {
        playbackStopped = false
        val idx = playOrder.indexOfFirst { it.id == trackId }
        if (idx < 0) return
        player.seekTo(idx, 0L)
        player.play()
        player.volume = 1f
        wasFaded = false
        _state.update {
            it.copy(
                currentTrackId = trackId,
                currentIndex = idx,
                trackChangedAt = System.currentTimeMillis()
            )
        }
        syncNotifier()
    }


    // ----------------------------------------------------------------------
    // إدارة الطابور (إزالة/نقل/تشغيل تالي — مميزات بريميوم هنا مجاناً)
    // ----------------------------------------------------------------------
    /** إزالة أغنية من طابور التشغيل الحالي (الأساسية والترتيب الفعلي معاً). */
    fun removeFromQueue(trackId: Long) {
        val idx = playOrder.indexOfFirst { it.id == trackId }
        if (idx < 0) return
        playOrder = playOrder.filter { it.id != trackId }
        baseQueue = baseQueue.filter { it.id != trackId }
        try { player.removeMediaItem(idx) } catch (_: Exception) { }
        if (playOrder.isEmpty()) {
            _state.update {
                it.copy(queueIds = emptyList(), currentTrackId = -1, currentIndex = -1)
            }
        } else {
            pushState()
        }
        syncNotifier()
    }

    /** نقل أغنية مكان واحد فوق/تحت في الطابور (delta = ‎+1/-1‎). */
    fun moveInQueue(trackId: Long, delta: Int) {
        val from = playOrder.indexOfFirst { it.id == trackId }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, playOrder.lastIndex)
        if (to == from) return
        val item = playOrder[from]
        val reordered = playOrder.toMutableList()
        reordered.removeAt(from)
        reordered.add(to, item)
        playOrder = reordered
        try { player.moveMediaItem(from, to) } catch (_: Exception) { }
        _state.update {
            it.copy(
                queueIds = playOrder.map { t -> t.id },
                currentIndex = player.currentMediaItemIndex
            )
        }
    }

    /**
     * إضافة أغنية للطابور: [playNext] = «تشغيل التالي» (بعد الحالية مباشرة)
     * وإلا في الآخر. لو الأغنية موجودة أصلاً بتتنقل مكانها الجديد.
     */
    fun enqueueTrack(track: MusicTrack, playNext: Boolean) {
        val existingIdx = playOrder.indexOfFirst { it.id == track.id }
        if (existingIdx >= 0) {
            if (track.id == currentTrackIdFromPlayer()) return
            playOrder = playOrder.filter { it.id != track.id }
            baseQueue = baseQueue.filter { it.id != track.id }
            try { player.removeMediaItem(existingIdx) } catch (_: Exception) { }
        }
        val targetIdx = if (playNext) {
            (player.currentMediaItemIndex + 1).coerceIn(0, playOrder.size)
        } else {
            playOrder.size
        }
        val currentId = currentTrackIdFromPlayer()
        val baseIdx = baseQueue.indexOfFirst { it.id == currentId }
        baseQueue = baseQueue.toMutableList().apply {
            add(if (playNext && baseIdx >= 0) baseIdx + 1 else size, track)
        }
        playOrder = playOrder.toMutableList().apply { add(targetIdx, track) }
        try { player.addMediaItem(targetIdx, track.toMediaItem()) } catch (_: Exception) { }
        _state.update { it.copy(queueIds = playOrder.map { t -> t.id }) }
        syncNotifier()
    }

    /** مسح الطابور كله ما عدا الأغنية الحالية. */
    fun clearQueueExceptCurrent() {
        val current = currentTrack()
        if (current == null) {
            baseQueue = emptyList()
            playOrder = emptyList()
            try { player.clearMediaItems() } catch (_: Exception) { }
            _state.update {
                it.copy(queueIds = emptyList(), currentTrackId = -1, currentIndex = -1)
            }
            syncNotifier()
            return
        }
        baseQueue = listOf(current)
        playOrder = listOf(current)
        val curIdx = player.currentMediaItemIndex
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (i != curIdx) {
                try { player.removeMediaItem(i) } catch (_: Exception) { }
            }
        }
        _state.update {
            it.copy(queueIds = listOf(current.id), currentIndex = 0)
        }
        syncNotifier()
    }

    fun togglePlayPause() {
        if (player.isPlaying) pause() else play()
    }

    fun play() {
        playbackStopped = false
        if (player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null) {
            try { player.prepare() } catch (_: Exception) { }
        }
        if (_state.value.errorMessage != null) {
            _state.update { it.copy(errorMessage = null) }
        }
        player.play()
        pushState()
        syncNotifier()
    }

    fun pause() {
        player.pause()
        pushState()
        syncNotifier()
    }

    fun next() {
        if (playOrder.isEmpty()) return
        playbackStopped = false
        _state.update { it.copy(errorMessage = null) }
        // مؤشر «التالي» بيلفّ للبداية بدل ما يتجاهل الضغطة في آخر أغنية.
        if (player.currentMediaItemIndex >= playOrder.lastIndex &&
            player.repeatMode == Player.REPEAT_MODE_OFF
        ) {
            player.seekTo(0, 0L)
        } else {
            player.seekToNextMediaItem()
        }
        player.volume = 1f
        wasFaded = false
        pushState()
        syncNotifier()
    }

    fun previous() {
        if (playOrder.isEmpty()) return
        playbackStopped = false
        _state.update { it.copy(errorMessage = null) }
        if (player.currentPosition > 3_000L) {
            player.seekTo(0L)
        } else {
            player.seekToPreviousMediaItem()
        }
        player.volume = 1f
        wasFaded = false
        pushState()
        syncNotifier()
    }

    /** إيقاف كامل من أزرار الإشعار/الويدجت/شاشة القفل. */
    fun stopPlayback() {
        playbackStopped = true
        player.pause()
        pushState()
        syncNotifier()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0L))
        pushState()
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        PlayerStore.saveSpeed(appContext, speed)
        _state.update { it.copy(speed = speed) }
    }

    fun setRepeatMode(mode: Int) {
        player.repeatMode = mode
        PlayerStore.saveRepeatMode(appContext, mode)
        val loop = mode == Player.REPEAT_MODE_ALL
        if (autoLoop != loop) {
            autoLoop = loop
            PlayerStore.saveAutoLoop(appContext, loop)
        }
        _state.update { it.copy(repeatMode = mode, autoLoop = loop) }
        syncNotifier()
    }

    /** تشغيل/إيقاف التكرار التلقائي للقوائم (كل القائمة تلفّ للأبد). */
    fun setAutoLoop(on: Boolean) {
        autoLoop = on
        PlayerStore.saveAutoLoop(appContext, on)
        setRepeatMode(if (on) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF)
    }

    /** دورة التكرار: مطفي ← الكل ← واحدة ← مطفي */
    fun cycleRepeat() {
        val next = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        setRepeatMode(next)
    }

    fun setShuffle(on: Boolean) {
        if (on == shuffleOn && playOrder.isNotEmpty()) {
            _state.update { it.copy(shuffle = on) }
            return
        }
        shuffleOn = on
        PlayerStore.saveShuffle(appContext, on)
        if (playOrder.isEmpty()) {
            _state.update { it.copy(shuffle = on) }
            return
        }
        // إعادة بناء الترتيب مع تثبيت الأغنية الحالية في مكانها
        val currentId = currentTrackIdFromPlayer()
        val pos = player.currentPosition
        val wasPlaying = player.playWhenReady
        buildOrder(pinnedFirstId = currentId)
        val idx = playOrder.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        player.setMediaItems(playOrder.map { it.toMediaItem() }, idx, pos)
        player.playWhenReady = wasPlaying
        _state.update {
            it.copy(
                queueIds = playOrder.map { t -> t.id },
                currentIndex = idx,
                currentTrackId = currentId,
                shuffle = on
            )
        }
    }

    fun setCrossfade(on: Boolean, sec: Int) {
        PlayerStore.saveCrossfade(appContext, on)
        PlayerStore.saveCrossfadeSec(appContext, sec)
        _state.update { it.copy(crossfade = on, crossfadeSec = sec) }
    }

    // ----------------------------------------------------------------------
    // مؤقّت النوم
    // ----------------------------------------------------------------------
    fun startSleepTimer(minutes: Int) {
        sleepDeadlineMs = System.currentTimeMillis() + minutes * 60_000L
        sleepAfterTrackPending = false
        _state.update {
            it.copy(sleepRemainingMs = minutes * 60_000L, sleepAfterTrack = false)
        }
    }

    fun cancelSleepTimer() {
        sleepDeadlineMs = -1L
        sleepAfterTrackPending = false
        _state.update { it.copy(sleepRemainingMs = -1L, sleepAfterTrack = false) }
    }

    /** مؤقّت نوم «بعد الأغنية دي» — يوقف التشغيل مع انتهاء الأغنية الحالية. */
    fun sleepAfterCurrentTrack() {
        sleepDeadlineMs = -1L
        sleepAfterTrackPending = true
        _state.update { it.copy(sleepRemainingMs = -1L, sleepAfterTrack = true) }
    }

    // ----------------------------------------------------------------------
    // وحدة تحكم الصوت (AudioFX)
    // ----------------------------------------------------------------------
    fun applyEq(eq: EqState) {
        lastEq = eq
        ensureEffects()
        val sid = runCatching { player.audioSessionId }.getOrDefault(0)
        if (sid == 0) return

        equalizer?.let { fx ->
            try {
                fx.enabled = eq.enabled
                val bands = fx.numberOfBands.toInt()
                val range = fx.bandLevelRange
                val min = range[0].toInt()
                val max = range[1].toInt()
                for (band in 0 until bands) {
                    val srcIdx = if (bands == 1) 0
                    else (band * (eq.gains.size - 1) / (bands - 1).coerceAtLeast(1))
                    val level = eq.gains.getOrElse(srcIdx) { 0f }
                        .roundToInt().coerceIn(min, max)
                    fx.setBandLevel(band.toShort(), level.toShort())
                }
            } catch (_: Exception) { /* بعض الأجهزة لا تدعم المؤثر بالكامل */ }
        }
        bassBoost?.let { fx ->
            try {
                fx.enabled = eq.enabled && eq.bass > 0
                fx.setStrength(eq.bass.coerceIn(0, 1000).toShort())
            } catch (_: Exception) { }
        }
        virtualizer?.let { fx ->
            try {
                fx.enabled = eq.enabled && eq.virtualizer > 0
                fx.setStrength(eq.virtualizer.coerceIn(0, 1000).toShort())
            } catch (_: Exception) { }
        }
        loudnessEnhancer?.let { fx ->
            try {
                fx.enabled = eq.enabled && eq.loudness > 0
                fx.setTargetGain(eq.loudness.coerceIn(0, 1500))
            } catch (_: Exception) { }
        }
    }

    fun currentEq(): EqState = lastEq

    private fun ensureEffects() {
        val sid = runCatching { player.audioSessionId }.getOrDefault(0)
        if (sid == 0) return
        if (lastEq.enabled) {
            if (equalizer == null) {
                equalizer = try { Equalizer(0, sid) } catch (_: Exception) { null }
            }
            if (bassBoost == null) {
                bassBoost = try { BassBoost(0, sid) } catch (_: Exception) { null }
            }
            if (virtualizer == null) {
                virtualizer = try { Virtualizer(0, sid) } catch (_: Exception) { null }
            }
            if (loudnessEnhancer == null) {
                loudnessEnhancer = try { LoudnessEnhancer(sid) } catch (_: Exception) { null }
            }
        }
        // ما نفتحش جلسة التقاط FFT إلا أثناء ظهور شاشة المشغّل، وبحجم خفيف.
        if (visualizerWanted && visualizer == null) {
            visualizer = try {
                Visualizer(sid).apply {
                    captureSize = Visualizer.getCaptureSizeRange()[0]
                    setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(v: Visualizer, bytes: ByteArray, samplingRate: Int) {
                            // نحتاج FFT فقط للفيجوالايزر
                        }

                        override fun onFftDataCapture(v: Visualizer, bytes: ByteArray, samplingRate: Int) {
                            lastFft = bytes.copyOf()
                        }
                    }, Visualizer.getMaxCaptureRate() / 2, false, true)
                }
            } catch (_: Throwable) {
                null
            }
        }
        if (visualizerWanted) {
            try { visualizer?.enabled = true } catch (_: Exception) { }
        }
    }

    /** تفعيل/تعطيل الفيجوالايزر (من الواجهة حسب ظهورها). */
    fun setVisualizerActive(active: Boolean) {
        visualizerWanted = active
        if (active) ensureEffects()
        try {
            visualizer?.enabled = active
        } catch (_: Exception) { }
        if (!active) lastFft = null
    }

    /**
     * قيم أعمدة الفيجوالايزر (0..1) — أو null لو الفيجوالايزر مش متاح،
     * والواجهة بتعرض أنيميشن زخرفي بدلاً منه.
     */
    fun visualizerBars(count: Int = 18): List<Float>? {
        val fft = lastFft ?: return null
        val bins = fft.size / 2
        if (bins < 4) return null
        val bars = FloatArray(count)
        for (b in 0 until count) {
            val p = b.toFloat() / count.toFloat()
            val bin = (1f + p * p * (bins - 1)).toInt().coerceIn(1, bins - 1)
            var sum = 0.0
            var n = 0
            for (k in bin until minOf(bin + 2, bins)) {
                val re = fft[k * 2].toInt() and 0xFF
                val im = fft[k * 2 + 1].toInt() and 0xFF
                sum += sqrt((re * re + im * im).toDouble())
                n++
            }
            bars[b] = if (n > 0) ((sum / n) / 160.0).toFloat().coerceIn(0f, 1f) else 0f
        }
        return bars.toList()
    }

    // ----------------------------------------------------------------------
    // مستوى صوت النظام (لإيماءات السحب على الغلاف)
    // ----------------------------------------------------------------------
    fun systemVolumePercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) (cur * 100 / max).coerceIn(0, 100) else 0
    }

    fun setSystemVolumePercent(percent: Int): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val idx = (max * percent.coerceIn(0, 100) / 100f).roundToInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, idx, 0)
        return systemVolumePercent()
    }

    // ----------------------------------------------------------------------
    // الاستعلامات
    // ----------------------------------------------------------------------
    fun currentTrack(): MusicTrack? {
        val id = _state.value.currentTrackId
        return playOrder.firstOrNull { it.id == id }
            ?: baseQueue.firstOrNull { it.id == id }
    }

    fun queueTracks(): List<MusicTrack> = playOrder

    private fun currentTrackIdFromPlayer(): Long {
        val mid = player.currentMediaItem?.mediaId ?: return -1L
        val parsed = mid.toLongOrNull()
        return parsed ?: _state.value.currentTrackId
    }

    private fun MusicTrack.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .build()
            )
            .build()

    // ----------------------------------------------------------------------
    // حلقة الموضع والتلاشي
    // ----------------------------------------------------------------------
    private fun startPositionLoop() {
        scope.launch {
            while (true) {
                val nearTimerEnd = sleepDeadlineMs > 0 &&
                    sleepDeadlineMs - System.currentTimeMillis() < 5_000L
                delay(when {
                    player.isPlaying && (_state.value.crossfade || nearTimerEnd) -> 250L
                    player.isPlaying -> 500L
                    else -> 1_000L
                })
                val dur = player.duration
                val pos = player.currentPosition.coerceAtLeast(0L)
                handleFades(pos, dur)
                val sleepRemaining = if (sleepDeadlineMs > 0) {
                    (sleepDeadlineMs - System.currentTimeMillis()).coerceAtLeast(0L)
                } else -1L
                if (sleepDeadlineMs > 0 && sleepRemaining == 0L) {
                    sleepDeadlineMs = -1L
                    player.pause()
                    player.volume = 1f
                    wasFaded = false
                }
                // أثناء الوقوف ما نوقظش الواجهة/البطارية لو لم يتغير شيء.
                val playing = player.isPlaying
                val old = _state.value
                if (old.positionMs != pos || (dur > 0 && old.durationMs != dur) ||
                    old.isPlaying != playing || old.sleepRemainingMs != sleepRemaining
                ) {
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0) dur else it.durationMs,
                            isPlaying = playing,
                            sleepRemainingMs = sleepRemaining
                        )
                    }
                }
            }
        }
    }

    private fun handleFades(pos: Long, dur: Long) {
        val st = _state.value
        var target = 1f

        // تلاشي مؤقّت النوم في آخر 3 ثوانٍ
        if (sleepDeadlineMs > 0) {
            val remaining = sleepDeadlineMs - System.currentTimeMillis()
            if (remaining in 0..3_000L) {
                target = minOf(target, (remaining / 3_000f).coerceIn(0f, 1f))
            }
        }

        // تلاشي الانتقال الناعم قبل نهاية الأغنية
        val fadeMs = st.crossfadeSec * 1000L
        if (st.crossfade && fadeMs > 0 && dur > 0 &&
            player.repeatMode != Player.REPEAT_MODE_ONE
        ) {
            val hasNext = player.currentMediaItemIndex < playOrder.lastIndex ||
                player.repeatMode == Player.REPEAT_MODE_ALL
            val remaining = dur - pos
            if (hasNext && remaining in 0 until fadeMs) {
                target = minOf(target, (remaining.toFloat() / fadeMs).coerceIn(0f, 1f))
            }
        }

        if (target < 1f) {
            if (abs(player.volume - target) > 0.02f) player.volume = target
            wasFaded = true
        } else if (wasFaded) {
            player.volume = 1f
            wasFaded = false
        }
    }

    private fun pushState() {
        _state.update {
            it.copy(
                currentTrackId = currentTrackIdFromPlayer(),
                currentIndex = player.currentMediaItemIndex,
                isPlaying = player.isPlaying,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                repeatMode = player.repeatMode,
                speed = player.playbackParameters.speed
            )
        }
    }

    private fun syncNotifier() {
        val track = currentTrack()
        if (playbackStopped || track == null) {
            PlaybackService.stop(appContext)
        } else {
            PlaybackService.update(appContext, track, player.isPlaying)
        }
        PlayerWidget.updateAll(appContext)
    }

    /** تحرير الموارد (للعزل الكامل — المحرك عادة يعيش عمر التطبيق). */
    fun release() {
        playbackStopped = true
        try { equalizer?.release() } catch (_: Exception) { }
        try { bassBoost?.release() } catch (_: Exception) { }
        try { virtualizer?.release() } catch (_: Exception) { }
        try { loudnessEnhancer?.release() } catch (_: Exception) { }
        try { visualizer?.release() } catch (_: Exception) { }
        player.release()
    }
}

/** ربط المحرك بناقل الإشعار (يُستدعى من المحرك نفسه عند الإنشاء). */
private object PlayerBusAttach {
    fun register(engine: PlayerEngine) {
        com.safa.app.data.PlayerBus.engine = engine
    }
}
