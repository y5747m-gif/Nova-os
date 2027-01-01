package com.safa.app.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ===========================================================================
// خط زمني للحركة المسجّلة في استوديو الريمكس — نقي بدون أندرويد.
// الفكرة: أثناء التصدير بنقرأ أحداث التسجيل (بادّات / لوب / سيك / فيدرات /
// سرعات / تشغيل وإيقاف) ونحوّلها لقطاعات زمنية، وكل قطاع بيعرّف:
//   • مكان اللوحة في الأغنية (بيتحرّك بسرعة اللوحة، ويلفّ جوه نافذة اللوب)
//   • صوت اللوحة (الفوليم) وهل شغّالة ولا واقفة
// المزج بعد كده بيقرأ من الملفات المتفككة بالمكان ده بالظبط، فالباكدّات
// والحركة بتتسمع في الملف الناتج زي ما اتعملت في الاستوديو.
// ===========================================================================

/** لحظة تشغيل لوحة واحدة أثناء التصدير (محسوبة من سجل الحركة). */
data class DeckMoment(
    val positionMs: Double,
    val rate: Float,
    val volume: Float,
    val playing: Boolean,
    val loopStartMs: Double,
    val loopEndMs: Double
) {
    /** اللوب فعّال لو نافذته أطول من ١٢٠ مللي ثانية (نفس قاعدة المحرك). */
    val hasLoop: Boolean get() = loopEndMs - loopStartMs > MIN_LOOP_MS

    /** الربح النهائي للوحة: الواقفة = صفر. */
    val gain: Float get() = if (playing) volume.coerceIn(0f, 1f) else 0f

    companion object {
        const val MIN_LOOP_MS = 120.0
        const val NO_LOOP = 0.0
    }
}

/** قطاع زمني بحالة لوحة ثابتة (بين حدث وحدث). */
internal data class DeckSegment(
    val fromMs: Long,
    val toMs: Long,
    val startPosMs: Double,
    val rate: Float,
    val volume: Float,
    val playing: Boolean,
    val loopStartMs: Double,
    val loopEndMs: Double
)

/** قطاع زمني للفيدرات العامة (كروسينج + ماستر). */
internal data class GlobalSegment(
    val fromMs: Long,
    val toMs: Long,
    val crossfader: Float,
    val master: Float
)

/**
 * خط زمني للوحة واحدة. القراءة [`momentAt`] آمنة ومتكرّرة: نفس اللحظة
 * بترجع نفس النتيجة، عشان المزج والاختبارات يطلعوا بنفس الأرقام.
 */
class DeckTimeline internal constructor(
    private val segments: List<DeckSegment>,
    private val durationMs: Long,
    /** فيه أحداث فوليم/تشغيل/إيقاف مسجّلة؟ لو لأ بنستخدم أرباح الإعدادات. */
    val hasGainAutomation: Boolean,
    /** فيه أحداث سرعة مسجّلة؟ */
    val hasRateAutomation: Boolean,
    /** أطول مكان في الأغنية هيتقرأ (عشان نفك ترميز الجزء المطلوب بس). */
    val requiredSourceMs: Long
) {
    fun momentAt(ms: Double): DeckMoment {
        val segment = segmentAt(ms)
        val elapsed = (ms - segment.fromMs).coerceAtLeast(0.0)
        var position = segment.startPosMs + if (segment.playing) elapsed * segment.rate else 0.0
        val window = segment.loopEndMs - segment.loopStartMs
        if (window > DeckMoment.MIN_LOOP_MS && position >= segment.loopEndMs) {
            // اللف جوه نافذة اللوب — ده اللي بيعمل الـstutter/beat-repeat
            position = segment.loopStartMs + ((position - segment.loopStartMs) % window)
        }
        return DeckMoment(
            positionMs = position.coerceIn(0.0, durationMs.toDouble()),
            rate = segment.rate,
            volume = segment.volume,
            playing = segment.playing,
            loopStartMs = segment.loopStartMs,
            loopEndMs = segment.loopEndMs
        )
    }

    /** موقع اللوحة بالإطارات عند معدّل عيّنة معيّن. */
    fun sourceFramesAt(ms: Double, sampleRate: Int): Double =
        momentAt(ms).positionMs * sampleRate / 1000.0

    private fun segmentAt(ms: Double): DeckSegment {
        if (segments.isEmpty()) {
            return DeckSegment(0L, durationMs, 0.0, 1f, 1f, true, 0.0, 0.0)
        }
        val t = ms.toLong()
        var low = 0
        var high = segments.size - 1
        var result = 0
        while (low <= high) {
            val mid = (low + high) / 2
            if (segments[mid].fromMs <= t) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return segments[result]
    }
}

/** خط زمني للفيدرات العامة. القيمة null معناها «مفيش حركة مسجّلة» — نستخدم الإعدادات. */
class GlobalTimeline internal constructor(
    private val segments: List<GlobalSegment>,
    private val durationMs: Long,
    val hasCrossfaderAutomation: Boolean,
    val hasMasterAutomation: Boolean
) {
    fun crossfaderAt(ms: Double): Float? =
        if (hasCrossfaderAutomation) segmentAt(ms).crossfader else null

    fun masterAt(ms: Double): Float? =
        if (hasMasterAutomation) segmentAt(ms).master else null

    private fun segmentAt(ms: Double): GlobalSegment {
        if (segments.isEmpty()) return GlobalSegment(0L, durationMs, 0.5f, 0.9f)
        val t = ms.toLong()
        var found = segments[0]
        for (segment in segments) {
            if (t < segment.fromMs) break
            found = segment
        }
        return found
    }
}

/**
 * بناء الخطوط الزمنية من سجل الحركة. كل التوقيتات نسبة لبداية التسجيل،
 * والتصدير بيبدأ عند صفر — يعني الحركة بتتطبّق من أول الملف.
 */
object RemixAutomation {

    private val DECK_KINDS = setOf(
        "volume", "rate", "play", "pause", "stop", "seek",
        "loop", "loop_clear", "pad", "bpm"
    )

    private val GLOBAL_KINDS = setOf("crossfader", "master")

    /** أحداث لوحة واحدة مرتّبة بالوقت (ثابتة الترتيب لو نفس اللحظة). */
    fun eventsFor(events: List<RemixEvent>, deck: RemixDeck): List<RemixEvent> =
        events.filter { it.deck == deck.label && it.atMs >= 0L && it.kind in DECK_KINDS }
            .sortedBy { it.atMs }

    fun globalEvents(events: List<RemixEvent>): List<RemixEvent> =
        events.filter { it.atMs >= 0L && it.kind in GLOBAL_KINDS }
            .sortedBy { it.atMs }

    /** فيه أي حركة تخص اللوحتين أو الفيدرات؟ بيتستخدم لتشغيل/تعطيل الخيار في الواجهة. */
    fun hasMotion(events: List<RemixEvent>): Boolean = events.any {
        it.atMs >= 0L && (it.kind in DECK_KINDS || it.kind in GLOBAL_KINDS)
    }

    /**
     * يبني خط اللوحة الزمني.
     *
     * @param trackDurationMs مدة أغنية اللوحة (لضبط نوافذ اللوب) — صفر = مجهولة.
     */
    fun deckTimeline(
        events: List<RemixEvent>,
        deck: RemixDeck,
        durationMs: Long,
        defaultRate: Float = 1f,
        defaultVolume: Float = 1f,
        trackDurationMs: Long = 0L
    ): DeckTimeline {
        val span = durationMs.coerceAtLeast(1L)
        val trackSpan = if (trackDurationMs > 0L) trackDurationMs else span
        val relevant = eventsFor(events, deck)

        var position = 0.0
        var rate = RemixMath.clampRate(defaultRate)
        var volume = defaultVolume.coerceIn(0f, 1f)
        var playing = true
        var loopStart = DeckMoment.NO_LOOP
        var loopEnd = DeckMoment.NO_LOOP
        var padBeats = 0f
        var bpm = 0f
        var segmentFrom = 0L
        var gainAutomation = false
        var rateAutomation = false
        val segments = ArrayList<DeckSegment>(relevant.size + 1)

        for (event in relevant) {
            val at = event.atMs.coerceIn(0L, span)
            if (at > segmentFrom) {
                segments += DeckSegment(
                    fromMs = segmentFrom,
                    toMs = at,
                    startPosMs = position,
                    rate = rate,
                    volume = volume,
                    playing = playing,
                    loopStartMs = loopStart,
                    loopEndMs = loopEnd
                )
                position = advance(
                    position = position,
                    deltaMs = (at - segmentFrom).toDouble() * rate,
                    loopStart = loopStart,
                    loopEnd = loopEnd,
                    playing = playing
                )
                segmentFrom = at
            }

            when (event.kind) {
                "rate" -> {
                    rate = RemixMath.clampRate(event.value)
                    rateAutomation = true
                }

                "volume" -> {
                    volume = event.value.coerceIn(0f, 1f)
                    gainAutomation = true
                }

                "play" -> playing = true

                "pause", "stop" -> {
                    playing = false
                    gainAutomation = true
                }

                "seek" -> position = event.value.toDouble().coerceIn(0.0, trackSpan.toDouble())

                "bpm" -> if (event.value in 30f..300f) bpm = event.value

                "loop_clear" -> {
                    loopStart = DeckMoment.NO_LOOP
                    loopEnd = DeckMoment.NO_LOOP
                    padBeats = 0f
                }

                "loop" -> {
                    val (start, end) = RemixMath.clampLoop(
                        position.toLong(),
                        (event.value * 1000f).toLong(),
                        trackSpan
                    )
                    loopStart = start.toDouble()
                    loopEnd = end.toDouble()
                    padBeats = 0f
                }

                "pad" -> {
                    val pad = PadLength.entries.firstOrNull { abs(it.beats - event.value) < 0.01f }
                    if (pad != null) {
                        if (abs(padBeats - pad.beats) < 0.01f) {
                            // نفس البَد تاني = إلغاء اللوب (Latch)
                            loopStart = DeckMoment.NO_LOOP
                            loopEnd = DeckMoment.NO_LOOP
                            padBeats = 0f
                        } else {
                            val padMs = RemixMath.beatsToMs(bpm, pad.beats)
                            val (start, end) = RemixMath.padLoop(position.toLong(), padMs, trackSpan)
                            loopStart = start.toDouble()
                            loopEnd = end.toDouble()
                            // الضغط على البَد بيرجّع التشغيل لبداية النافذة
                            position = start.toDouble()
                            padBeats = pad.beats
                        }
                    }
                }
            }
        }

        if (span > segmentFrom || segments.isEmpty()) {
            segments += DeckSegment(
                fromMs = segmentFrom,
                toMs = span,
                startPosMs = position,
                rate = rate,
                volume = volume,
                playing = playing,
                loopStartMs = loopStart,
                loopEndMs = loopEnd
            )
        }

        var farthest = 0.0
        for (segment in segments) {
            farthest = maxOf(farthest, segment.startPosMs)
            if (segment.loopEndMs - segment.loopStartMs > DeckMoment.MIN_LOOP_MS) {
                farthest = maxOf(farthest, segment.loopEndMs)
            }
            farthest = maxOf(
                farthest,
                advance(
                    position = segment.startPosMs,
                    deltaMs = (segment.toMs - segment.fromMs).toDouble() * segment.rate,
                    loopStart = segment.loopStartMs,
                    loopEnd = segment.loopEndMs,
                    playing = segment.playing
                )
            )
        }

        return DeckTimeline(
            segments = segments,
            durationMs = span,
            hasGainAutomation = gainAutomation,
            hasRateAutomation = rateAutomation,
            requiredSourceMs = (farthest + 500.0).toLong().coerceAtLeast(0L)
        )
    }

    /** يبني خط الفيدرات العامة (كروسينج + ماستر). */
    fun globalTimeline(
        events: List<RemixEvent>,
        durationMs: Long,
        defaultCrossfader: Float = 0.5f,
        defaultMaster: Float = 0.9f
    ): GlobalTimeline {
        val span = durationMs.coerceAtLeast(1L)
        val relevant = globalEvents(events)
        var crossfader = defaultCrossfader.coerceIn(0f, 1f)
        var master = defaultMaster.coerceIn(0f, 1f)
        var hasCross = false
        var hasMaster = false
        var segmentFrom = 0L
        val segments = ArrayList<GlobalSegment>(relevant.size + 1)

        for (event in relevant) {
            val at = event.atMs.coerceIn(0L, span)
            // نقفل القطاع بالقيم القديمة الأول، وبعدين نطبّق الحدث
            if (at > segmentFrom) {
                segments += GlobalSegment(
                    fromMs = segmentFrom,
                    toMs = at,
                    crossfader = crossfader,
                    master = master
                )
                segmentFrom = at
            }
            when (event.kind) {
                "crossfader" -> {
                    crossfader = event.value.coerceIn(0f, 1f)
                    hasCross = true
                }

                "master" -> {
                    master = event.value.coerceIn(0f, 1f)
                    hasMaster = true
                }
            }
        }

        if (segments.isEmpty() || span > segmentFrom) {
            segments += GlobalSegment(
                fromMs = segmentFrom,
                toMs = span,
                crossfader = crossfader,
                master = master
            )
        }

        return GlobalTimeline(
            segments = segments,
            durationMs = span,
            hasCrossfaderAutomation = hasCross,
            hasMasterAutomation = hasMaster
        )
    }

    /** تقدّم موقع اللوحة جوه قطاع: بسرعة اللوحة، مع لفّ اللوب. */
    internal fun advance(
        position: Double,
        deltaMs: Double,
        loopStart: Double,
        loopEnd: Double,
        playing: Boolean
    ): Double {
        if (!playing || deltaMs == 0.0) return position
        var next = position + deltaMs
        val window = loopEnd - loopStart
        if (window > DeckMoment.MIN_LOOP_MS && next >= loopEnd) {
            next = loopStart + ((next - loopStart) % window)
        }
        return next
    }

    /**
     * أرباح اللوحتين مع الحركة المسجّلة:
     * - لو فيه كروسينج مسجّل: منحنى متساوي القوة من الفيدر بدل انتقال التصدير.
     * - لو فيه فوليم مسجّل: فوليم اللوحة × الماستر.
     * - اللي مفيش له حركة بياخد أرباح إعدادات التصدير زي الأول.
     */
    fun gains(
        options: MixOptions,
        positionMs: Long,
        durationMs: Long,
        volumeA: Float?,
        volumeB: Float?,
        crossfader: Float?,
        master: Float?
    ): Pair<Float, Float> {
        val envelope = if (crossfader != null) {
            val x = crossfader.coerceIn(0f, 1f)
            cos(x * PI / 2.0).toFloat() to sin(x * PI / 2.0).toFloat()
        } else {
            MixMath.envelope(options.transition, options.crossfadeMs, positionMs, durationMs)
        }
        val masterGain = (master ?: options.master).coerceIn(0f, 1f)
        val baseA = volumeA?.let { it.coerceIn(0f, 1f) * masterGain }
            ?: options.gainA.coerceIn(0f, 1f)
        val baseB = volumeB?.let { it.coerceIn(0f, 1f) * masterGain }
            ?: options.gainB.coerceIn(0f, 1f)
        return (envelope.first * baseA).coerceIn(0f, 1f) to
            (envelope.second * baseB).coerceIn(0f, 1f)
    }
}
