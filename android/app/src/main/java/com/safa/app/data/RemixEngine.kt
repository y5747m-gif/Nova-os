package com.safa.app.data

import android.content.Context
import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// ===========================================================================
// محرك استوديو الريمكس — مشغّلان مستقلان (لوحة A ولوحة B) بيشتغلوا مع بعض
// في نفس الوقت، بمزج متساوي القوة (Equal Power) على الكروسينج فيدر، ولوحات
// لوب سريعة (Stutter / Beat Repeat)، ومسجّل حركة يحفظ الريمكس كبريست على الجهاز.
//
// كل حاجة محلية: مفيش سيرفر، ومفيش رفع، والملفات على جهاز المستخدم نفسه.
// ===========================================================================

/** حالة لوحة واحدة للواجهة. */
data class RemixDeckUi(
    val track: MusicTrack? = null,
    val playing: Boolean = false,
    val ready: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.8f,
    val rate: Float = 1f,
    val bass: Float = 0f,
    val treble: Float = 0f,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
    val bpm: Float = 0f,
    val activePad: PadLength? = null
) {
    val hasLoop: Boolean get() = loopEndMs - loopStartMs > 120L
    val hasTrack: Boolean get() = track != null
    val progress: Float get() = RemixMath.progress(positionMs, durationMs)
}

/** حالة الاستوديو ككل. */
data class RemixUiState(
    val deckA: RemixDeckUi = RemixDeckUi(),
    val deckB: RemixDeckUi = RemixDeckUi(),
    val crossfader: Float = 0.5f,
    val master: Float = 0.9f,
    val recording: Boolean = false,
    val replaying: Boolean = false,
    val eventCount: Int = 0,
    val anyPlaying: Boolean = false,
    val message: String? = null
) {
    fun deck(deck: RemixDeck): RemixDeckUi =
        if (deck == RemixDeck.A) deckA else deckB

    val bothLoaded: Boolean get() = deckA.hasTrack && deckB.hasTrack
}

/** حامل المحرك على مستوى التطبيق (زي [PlayerHolder]) — يعيش عمر التطبيق. */
object RemixHolder {
    @Volatile
    var engine: RemixEngine? = null

    fun init(context: Context): RemixEngine {
        engine?.let { return it }
        val created = RemixEngine(context.applicationContext)
        engine = created
        return created
    }
}

/**
 * محرك الريمكس الحي.
 *
 * - لوحتا تشغيل منفصلتان تماماً (كل واحدة بسرعتها وبتأثيراتها).
 * - مزج Equal Power عشان ما يحصلش انخفاض صوت في نص الكروسينج.
 * - لوب حر + لوبات جاهزة على أزرار اللوحات (Pads).
 * - تسجيل حركة (Automation) وحفظ/استرجاع/تصدير البريستات.
 */
class RemixEngine(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val playerA = buildPlayer()
    private val playerB = buildPlayer()

    private val _state = MutableStateFlow(RemixUiState())
    val state: StateFlow<RemixUiState> = _state.asStateFlow()

    private var trackA: MusicTrack? = null
    private var trackB: MusicTrack? = null

    private val events = mutableListOf<RemixEvent>()
    private var recordStartedAt = 0L
    private var replayJob: Job? = null
    /** أثناء إعادة الحركة ما نسجّلش نفس الحركات تاني. */
    private var replaying = false
    private var lastTapAtA = 0L
    private var lastTapAtB = 0L

    private val fxA = DeckFx()
    private val fxB = DeckFx()

    init {
        attach(playerA, RemixDeck.A)
        attach(playerB, RemixDeck.B)
        startTicker()
    }

    private fun buildPlayer(): ExoPlayer =
        ExoPlayer.Builder(appContext)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                // إدارة التركيز يدوياً: لوحتان بيشتغلوا مع بعض، وطلب تركيز
                // من كل واحدة كان هيوقف التانية (نفس مشكلة المشغّلين المتوازيين).
                false
            )
            .setHandleAudioBecomingNoisy(false)
            .build()

    private fun playerOf(deck: RemixDeck): ExoPlayer =
        if (deck == RemixDeck.A) playerA else playerB

    private fun attach(player: ExoPlayer, deck: RemixDeck) {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateDeck(deck) { it.copy(playing = isPlaying) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    applyFx(deck)
                }
                if (playbackState == Player.STATE_ENDED) {
                    // اللوحة تلفّ من الأول تلقائياً — الاستوديو ما يقفش لوحده أبداً.
                    runCatching {
                        player.seekTo(0L)
                        player.play()
                    }
                }
                updateDeck(deck) { it.copy(ready = playbackState == Player.STATE_READY) }
            }

            override fun onPlayerError(error: PlaybackException) {
                updateDeck(deck) { it.copy(playing = false) }
                _state.update {
                    it.copy(
                        message = "تعذّر تشغيل الأغنية على اللوحة ${deck.label}. جرّب أغنية تانية على نفس اللوحة."
                    )
                }
            }
        })
    }

    // ----------------------------------------------------------------------
    // اللوحات: تحميل وتشغيل
    // ----------------------------------------------------------------------
    /** يحمّل أغنية على لوحة. التشغيل التلقائي اختياري (الافتراضي لا). */
    fun loadTrack(deck: RemixDeck, track: MusicTrack, autoplay: Boolean = false) {
        val player = playerOf(deck)
        if (deck == RemixDeck.A) trackA = track else trackB = track
        runCatching {
            player.setMediaItem(MediaItem.fromUri(track.uri))
            player.prepare()
        }.onFailure {
            _state.update {
                it.copy(message = "مقدرناش نفتح الملف على اللوحة ${deck.label}.")
            }
        }
        updateDeck(deck) {
            it.copy(
                track = track,
                positionMs = 0L,
                durationMs = track.durationMs,
                loopStartMs = 0L,
                loopEndMs = 0L,
                activePad = null
            )
        }
        player.playWhenReady = autoplay
        applyVolume(deck)
        applyRate(deck)
        applyFx(deck)
        record("load", deck, track.id.toFloat())
        if (autoplay) play(deck)
    }

    fun clearDeck(deck: RemixDeck) {
        val player = playerOf(deck)
        runCatching {
            player.stop()
            player.clearMediaItems()
        }
        if (deck == RemixDeck.A) trackA = null else trackB = null
        updateDeck(deck) {
            RemixDeckUi(volume = it.volume, rate = it.rate)
        }
        record("clear", deck, 0f)
    }

    fun play(deck: RemixDeck) {
        if (!_state.value.deck(deck).hasTrack) return
        // المشغّل العادي يتوقف مؤقتاً — الصوت بيتحكم فيه الاستوديو.
        runCatching { PlayerBus.engine?.pause() }
        val player = playerOf(deck)
        runCatching {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
        record("play", deck, 1f)
    }

    fun pause(deck: RemixDeck) {
        runCatching { playerOf(deck).pause() }
        record("pause", deck, 0f)
    }

    fun toggle(deck: RemixDeck) {
        if (_state.value.deck(deck).playing) pause(deck) else play(deck)
    }

    fun stopDeck(deck: RemixDeck) {
        runCatching {
            val player = playerOf(deck)
            player.pause()
            player.seekTo(0L)
        }
        record("stop", deck, 0f)
    }

    /** إيقاف كل اللوحات مع الرجوع لأول الأغاني. */
    fun stopAll() {
        listOf(RemixDeck.A, RemixDeck.B).forEach { stopDeck(it) }
    }

    fun seek(deck: RemixDeck, positionMs: Long) {
        val st = _state.value.deck(deck)
        val target = positionMs.coerceIn(0L, st.durationMs.coerceAtLeast(0L))
        runCatching { playerOf(deck).seekTo(target) }
        updateDeck(deck) { it.copy(positionMs = target) }
        record("seek", deck, target.toFloat())
    }

    // ----------------------------------------------------------------------
    // المزج: الكروسينج والماستر ومستوى كل لوحة
    // ----------------------------------------------------------------------
    fun setCrossfader(value: Float) {
        val v = value.coerceIn(0f, 1f)
        _state.update { it.copy(crossfader = v) }
        applyVolume(RemixDeck.A)
        applyVolume(RemixDeck.B)
        record("crossfader", null, v)
    }

    fun setMaster(value: Float) {
        val v = value.coerceIn(0f, 1f)
        _state.update { it.copy(master = v) }
        applyVolume(RemixDeck.A)
        applyVolume(RemixDeck.B)
        record("master", null, v)
    }

    fun setVolume(deck: RemixDeck, value: Float) {
        val v = value.coerceIn(0f, 1f)
        updateDeck(deck) { it.copy(volume = v) }
        applyVolume(deck)
        record("volume", deck, v)
    }

    fun setRate(deck: RemixDeck, value: Float) {
        val v = RemixMath.clampRate(value)
        updateDeck(deck) { it.copy(rate = v) }
        applyRate(deck)
        record("rate", deck, v)
    }

    private fun applyVolume(deck: RemixDeck) {
        val st = _state.value
        val deckState = st.deck(deck)
        val gain = RemixMath.deckGain(
            volume = deckState.volume,
            master = st.master,
            crossfader = st.crossfader,
            deck = deck
        )
        runCatching { playerOf(deck).volume = gain }
    }

    private fun applyRate(deck: RemixDeck) {
        val st = _state.value.deck(deck)
        runCatching { playerOf(deck).setPlaybackSpeed(st.rate) }
    }

    // ----------------------------------------------------------------------
    // التأثيرات: بيز وتريبل لكل لوحة على جلسة صوتها هي
    // ----------------------------------------------------------------------
    fun setBass(deck: RemixDeck, value: Float) {
        val v = value.coerceIn(-1f, 1f)
        updateDeck(deck) { it.copy(bass = v) }
        applyFx(deck)
        record("bass", deck, v)
    }

    fun setTreble(deck: RemixDeck, value: Float) {
        val v = value.coerceIn(-1f, 1f)
        updateDeck(deck) { it.copy(treble = v) }
        applyFx(deck)
        record("treble", deck, v)
    }

    private fun applyFx(deck: RemixDeck) {
        val session = runCatching { playerOf(deck).audioSessionId }.getOrDefault(0)
        val st = _state.value.deck(deck)
        val fx = if (deck == RemixDeck.A) fxA else fxB
        fx.apply(session, st.bass, st.treble)
    }

    // ----------------------------------------------------------------------
    // اللوب واللوحات (Pads)
    // ----------------------------------------------------------------------
    fun setLoop(deck: RemixDeck, startMs: Long, endMs: Long) {
        val st = _state.value.deck(deck)
        val (start, end) = RemixMath.clampLoop(startMs, endMs, st.durationMs)
        updateDeck(deck) { it.copy(loopStartMs = start, loopEndMs = end, activePad = null) }
        if (start == 0L && end == 0L) {
            record("loop_clear", deck, 0f)
        } else {
            record("loop", deck, end.toFloat() / 1000f)
        }
    }

    fun clearLoop(deck: RemixDeck) {
        updateDeck(deck) { it.copy(loopStartMs = 0L, loopEndMs = 0L, activePad = null) }
        record("loop_clear", deck, 0f)
    }

    /** لوب على الأغنية كلها من أولها لآخرها (يعيدها تلقائياً للأبد). */
    fun loopWholeTrack(deck: RemixDeck) {
        val st = _state.value.deck(deck)
        val dur = st.durationMs
        if (dur <= 0L) return
        setLoop(deck, 0L, dur)
    }

    /**
     * بَد لوب سريع: يحدد نافذة بطول النبضات المختارة من موضع التشغيل.
     * الضغط على نفس البَد تاني يلغي اللوب (Latch).
     */
    fun togglePad(deck: RemixDeck, pad: PadLength) {
        val st = _state.value.deck(deck)
        if (!st.hasTrack) return
        if (st.activePad == pad) {
            clearLoop(deck)
            return
        }
        val bpm = if (st.bpm in 30f..300f) st.bpm else 120f
        val padMs = RemixMath.beatsToMs(bpm, pad.beats)
        val position = runCatching { playerOf(deck).currentPosition }.getOrDefault(st.positionMs)
        val (start, end) = RemixMath.padLoop(position, padMs, st.durationMs)
        updateDeck(deck) {
            it.copy(loopStartMs = start, loopEndMs = end, activePad = pad)
        }
        runCatching { playerOf(deck).seekTo(start) }
        record("pad", deck, pad.beats)
    }

    /** حساب الإيقاع بالنقر — يضبط البَدّات على سرعة الأغنية الحقيقية. */
    fun tapBpm(deck: RemixDeck) {
        val now = System.currentTimeMillis()
        val previous = if (deck == RemixDeck.A) lastTapAtA else lastTapAtB
        val current = _state.value.deck(deck).bpm
        val bpm = RemixMath.tapBpm(previous, now, current)
        if (deck == RemixDeck.A) lastTapAtA = now else lastTapAtB = now
        updateDeck(deck) { it.copy(bpm = bpm) }
        record("bpm", deck, bpm)
    }

    fun resetBpm(deck: RemixDeck) {
        updateDeck(deck) { it.copy(bpm = 0f) }
    }

    // ----------------------------------------------------------------------
    // التسجيل والبريستات
    // ----------------------------------------------------------------------
    private fun record(kind: String, deck: RemixDeck?, value: Float) {
        if (!_state.value.recording || replaying) return
        if (events.size >= 6000) return
        val at = (System.currentTimeMillis() - recordStartedAt).coerceAtLeast(0L)
        events += RemixEvent(at, kind, deck?.label ?: "", value)
        _state.update { it.copy(eventCount = events.size) }
    }

    fun startRecording() {
        events.clear()
        recordStartedAt = System.currentTimeMillis()
        _state.update { it.copy(recording = true, eventCount = 0, message = null) }
        record("start", null, 0f)
    }

    /** يوقف التسجيل ويحفظ بريست — بيرجع البريست المحفوظ. */
    fun stopRecordingAndSave(name: String? = null): RemixPreset {
        _state.update { it.copy(recording = false) }
        val preset = snapshot(name ?: RemixMath.defaultPresetName(System.currentTimeMillis()))
        RemixStore.savePreset(appContext, preset)
        _state.update {
            it.copy(
                eventCount = 0,
                message = "اتحفظ «${preset.name}» — تقدر تفتحه في أي وقت من مقاطع الريمكس."
            )
        }
        return preset
    }

    /** يبني بريستاً من الحالة الحالية من غير ما يبدأ/يوقف تسجيل. */
    fun snapshot(name: String): RemixPreset {
        val now = System.currentTimeMillis()
        val st = _state.value
        fun deckState(deck: RemixDeck): RemixDeckState {
            val d = st.deck(deck)
            return RemixDeckState(
                trackId = d.track?.id ?: -1L,
                volume = d.volume,
                rate = d.rate,
                bass = d.bass,
                treble = d.treble,
                loopStartMs = d.loopStartMs,
                loopEndMs = d.loopEndMs,
                bpm = d.bpm
            )
        }
        return RemixPreset(
            id = "rx_" + now,
            name = name.trim().ifBlank { RemixMath.defaultPresetName(now) },
            createdAt = now,
            deckA = deckState(RemixDeck.A),
            deckB = deckState(RemixDeck.B),
            crossfader = st.crossfader,
            master = st.master,
            eventsJson = events.joinToString(prefix = "[", postfix = "]") { it.toJson() }
        )
    }

    fun saveCurrentAsPreset(name: String): RemixPreset {
        val preset = snapshot(name)
        RemixStore.savePreset(appContext, preset)
        _state.update { it.copy(message = "اتحفظ «${preset.name}» في مقاطع الريمكس.") }
        return preset
    }

    /**
     * يفتح بريست: يحمّل الأغنيتين (لو موجودتين في المكتبة) ويطبّق كل الإعدادات.
     * بيرجع عدد اللوحات اللي اتحمّلت فعلاً.
     */
    fun applyPreset(preset: RemixPreset, resolve: (Long) -> MusicTrack?): Int {
        setCrossfader(preset.crossfader)
        setMaster(preset.master)
        var loaded = 0
        listOf(RemixDeck.A, RemixDeck.B).forEach { deck ->
            val deckState = preset.deck(deck)
            val track = if (deckState.trackId > 0) resolve(deckState.trackId) else null
            if (track != null) {
                loadTrack(deck, track)
                loaded++
            }
            updateDeck(deck) {
                it.copy(
                    volume = deckState.volume.coerceIn(0f, 1f),
                    rate = RemixMath.clampRate(deckState.rate),
                    bass = deckState.bass.coerceIn(-1f, 1f),
                    treble = deckState.treble.coerceIn(-1f, 1f),
                    bpm = deckState.bpm.coerceIn(0f, 300f)
                )
            }
            applyVolume(deck)
            applyRate(deck)
            applyFx(deck)
            if (deckState.hasLoop) {
                setLoop(deck, deckState.loopStartMs, deckState.loopEndMs)
            }
        }
        _state.update {
            it.copy(
                message = if (loaded == 0) {
                    "الأغاني اللي في الريمكس ده مش موجودة على الجهاز؛ اختار أغنيتين تانيين."
                } else {
                    "فتحنا «${preset.name}» — ${if (loaded == 2) "اللوحتان جاهزتان" else "لوحة واحدة جاهزة"}."
                }
            )
        }
        return loaded
    }

    /** استرجاع آخر جلسة عند فتح التطبيق (لو فيه أغاني متاحة). */
    fun restoreLastSession(resolve: (Long) -> MusicTrack?) {
        if (trackA != null || trackB != null) return
        val preset = RemixStore.loadAutosave(appContext) ?: return
        applyPreset(preset, resolve)
        _state.update { it.copy(message = null) }
    }

    // ----------------------------------------------------------------------
    // إعادة تشغيل الحركة + أدوات سريعة
    // ----------------------------------------------------------------------
    /** سجل الحركة الحالي (نسخة آمنة). */
    fun recordedEvents(): List<RemixEvent> = events.toList()

    /**
     * يعيد تشغيل حركة مسجّلة على اللوحات بنفس التوقيت — يعني الريمكس المحفوظ
     * بيتشغّل تاني زي ما عملته بالظبط (الفيدرات واللوب والبادّات).
     */
    fun replay(eventsToPlay: List<RemixEvent>, onFinished: (() -> Unit)? = null) {
        val ordered = eventsToPlay.sortedBy { it.atMs }
        if (ordered.isEmpty()) {
            _state.update { it.copy(message = "مفيش حركة مسجّلة تعيدها — سجّل الأول.") }
            return
        }
        replayJob?.cancel()
        replaying = true
        _state.update { it.copy(replaying = true) }
        replayJob = scope.launch {
            try {
                var lastAt = 0L
                for (event in ordered) {
                    val wait = (event.atMs - lastAt).coerceAtLeast(0L)
                    if (wait > 0L) delay(wait)
                    lastAt = event.atMs
                    applyEvent(event)
                }
                _state.update { it.copy(message = "خلصت إعادة حركة الريمكس.") }
            } finally {
                replaying = false
                _state.update { it.copy(replaying = false) }
                onFinished?.invoke()
            }
        }
    }

    fun stopReplay() {
        replayJob?.cancel()
        replayJob = null
        replaying = false
        _state.update { it.copy(replaying = false) }
    }

    /** يعيد حركة بريست محفوظ. بيرجع false لو البريست مفيهوش حركة. */
    fun replayPreset(preset: RemixPreset): Boolean {
        val parsed = RemixStore.parseEvents(preset.eventsJson)
        if (parsed.isEmpty()) return false
        replay(parsed)
        return true
    }

    private fun applyEvent(event: RemixEvent) {
        val deck = if (event.deck == "B") RemixDeck.B else RemixDeck.A
        val hasDeck = event.deck == "A" || event.deck == "B"
        when (event.kind) {
            "play" -> if (hasDeck) play(deck)
            "pause" -> if (hasDeck) pause(deck)
            "stop" -> if (hasDeck) stopDeck(deck)
            "volume" -> if (hasDeck) setVolume(deck, event.value)
            "rate" -> if (hasDeck) setRate(deck, event.value)
            "bass" -> if (hasDeck) setBass(deck, event.value)
            "treble" -> if (hasDeck) setTreble(deck, event.value)
            "seek" -> if (hasDeck) seek(deck, event.value.toLong())
            "crossfader" -> setCrossfader(event.value)
            "master" -> setMaster(event.value)
            "loop_clear" -> if (hasDeck) clearLoop(deck)
            "bpm" -> if (hasDeck) updateDeck(deck) { it.copy(bpm = event.value) }
            "pad" -> if (hasDeck) {
                val pad = PadLength.entries.firstOrNull {
                    kotlin.math.abs(it.beats - event.value) < 0.01f
                }
                if (pad != null) togglePad(deck, pad)
            }
            else -> Unit
        }
    }

    /** تشغيل اللوحتين مع بعض بضغطة واحدة. */
    fun playBoth() {
        if (_state.value.deckA.hasTrack) play(RemixDeck.A)
        if (_state.value.deckB.hasTrack) play(RemixDeck.B)
    }

    /** مزامنة السرعة: اللوحة التانية تاخد سرعة اللوحة دي (Tempo Sync). */
    fun syncTempo(from: RemixDeck) {
        val source = _state.value.deck(from)
        setRate(from.other, source.rate)
    }

    /** حفظ آخر جلسة (يُستدعى عند الخروج من الاستوديو). */
    fun persist() {
        runCatching {
            val preset = snapshot("آخر جلسة")
            RemixStore.saveAutosave(appContext, preset)
        }
    }

    // ----------------------------------------------------------------------
    // التشغيل والموضع
    // ----------------------------------------------------------------------
    private fun startTicker() {
        scope.launch {
            while (isActive) {
                delay(140)
                enforceLoops()
                pushPositions()
            }
        }
    }

    /** اللوب اليدوي: نرجّع الموضع لبداية النافذة أول ما يوصل لآخرها. */
    private fun enforceLoops() {
        listOf(RemixDeck.A, RemixDeck.B).forEach { deck ->
            val player = playerOf(deck)
            if (!player.isPlaying) return@forEach
            val st = _state.value.deck(deck)
            if (!st.hasLoop) return@forEach
            val position = runCatching { player.currentPosition }.getOrDefault(0L)
            if (position >= st.loopEndMs || position < st.loopStartMs - 120L) {
                runCatching { player.seekTo(st.loopStartMs) }
            }
        }
    }

    private fun pushPositions() {
        var anyPlaying = false
        listOf(RemixDeck.A, RemixDeck.B).forEach { deck ->
            val player = playerOf(deck)
            val playing = runCatching { player.isPlaying }.getOrDefault(false)
            anyPlaying = anyPlaying || playing
            val position = runCatching { player.currentPosition }.getOrDefault(0L)
            val duration = runCatching { player.duration }.getOrDefault(0L)
            _state.update { s ->
                val d = s.deck(deck)
                if (d.playing == playing && d.positionMs == position &&
                    (duration <= 0L || d.durationMs == duration)
                ) {
                    s
                } else {
                    val updated = d.copy(
                        playing = playing,
                        positionMs = position,
                        durationMs = if (duration > 0L) duration else d.durationMs
                    )
                    if (deck == RemixDeck.A) s.copy(deckA = updated) else s.copy(deckB = updated)
                }
            }
        }
        if (_state.value.anyPlaying != anyPlaying) {
            _state.update { it.copy(anyPlaying = anyPlaying) }
        }
    }

    fun clearMessage() {
        if (_state.value.message != null) _state.update { it.copy(message = null) }
    }

    /** حالة اللوحة الحالية كنموذج الحفظ. */
    fun deckState(deck: RemixDeck): RemixDeckState {
        val d = _state.value.deck(deck)
        return RemixDeckState(
            trackId = d.track?.id ?: -1L,
            volume = d.volume,
            rate = d.rate,
            bass = d.bass,
            treble = d.treble,
            loopStartMs = d.loopStartMs,
            loopEndMs = d.loopEndMs,
            bpm = d.bpm
        )
    }

    fun updateDeck(deck: RemixDeck, block: (RemixDeckUi) -> RemixDeckUi) {
        _state.update { s ->
            if (deck == RemixDeck.A) s.copy(deckA = block(s.deckA)) else s.copy(deckB = block(s.deckB))
        }
    }

    /** تحرير الموارد (نادراً ما يُستدعى — المحرك يعيش عمر التطبيق). */
    fun release() {
        replayJob?.cancel()
        scope.cancel()
        fxA.release()
        fxB.release()
        runCatching { playerA.release() }
        runCatching { playerB.release() }
        RemixHolder.engine = null
    }

    /** معادل صوت بسيط (بيز + تريبل) على جلسة صوت اللوحة نفسها. */
    private class DeckFx {
        private var equalizer: Equalizer? = null
        private var sessionId: Int = 0

        fun apply(session: Int, bass: Float, treble: Float) {
            if (session <= 0) return
            if (equalizer == null || sessionId != session) {
                release()
                equalizer = runCatching { Equalizer(0, session) }.getOrNull()
                sessionId = session
            }
            val fx = equalizer ?: return
            runCatching {
                val bands = fx.numberOfBands.toInt()
                if (bands <= 0) return@runCatching
                val range = fx.bandLevelRange
                val lowest = range[0].toInt()
                val highest = range[1].toInt()
                fx.enabled = true
                val bassLevel = if (bass >= 0f) (bass * highest) else (-bass * lowest)
                fx.setBandLevel(0.toShort(), bassLevel.toInt().coerceIn(lowest, highest).toShort())
                if (bands > 1) {
                    val trebleLevel = if (treble >= 0f) (treble * highest) else (-treble * lowest)
                    fx.setBandLevel(
                        (bands - 1).toShort(),
                        trebleLevel.toInt().coerceIn(lowest, highest).toShort()
                    )
                }
            }
        }

        fun release() {
            runCatching { equalizer?.release() }
            equalizer = null
            sessionId = 0
        }
    }
}
