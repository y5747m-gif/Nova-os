package com.safa.app.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

// ===========================================================================
// استوديو الريمكس — النماذج والحسابات النقية (بدون أندرويد) عشان تتختبر بسهولة.
// فكرة العمل: لوحتان (Deck A و Deck B) بيشتغلوا مع بعض، وفيه كروسينج فيدر
// بيمزج بينهم بقوة متساوية (Equal Power) عشان الصوت ما ينخفضش في النص،
// ولوحات (Pads) بتعمل لوب سريع (Stutter / Beat Repeat) على الأغنية الشغالة.
// ===========================================================================

/** لوحة الصوت في الاستوديو. A هي اليمين و B هي الشمال في الواجهة. */
enum class RemixDeck(val label: String) {
    A("A"),
    B("B");

    val other: RemixDeck get() = if (this == A) B else A
}

/** أطوال اللوب على أزرار البَدّات — من مازورة كاملة لحد ثُمن نبضة. */
enum class PadLength(val label: String, val beats: Float) {
    BAR("مازورة", 4f),
    HALF_BAR("نص مازورة", 2f),
    BEAT("نبضة", 1f),
    HALF_BEAT("نص نبضة", 0.5f),
    QUARTER("ربع نبضة", 0.25f),
    EIGHTH("ثُمن نبضة", 0.125f)
}

/** حالة لوحة واحدة كما تُحفظ في البريست. */
data class RemixDeckState(
    val trackId: Long = -1L,
    /** 0..1 */
    val volume: Float = 0.8f,
    /** 0.5..2 */
    val rate: Float = 1f,
    /** -1..1 (بيز) */
    val bass: Float = 0f,
    /** -1..1 (تريبل) */
    val treble: Float = 0f,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
    /** 0 = غير معروف */
    val bpm: Float = 0f
) {
    /** لوب صالح يحتاج نافذة أطول من ١٢٠ مللي ثانية. */
    val hasLoop: Boolean get() = loopEndMs - loopStartMs > 120L
}

/** مقطع ريمكس محفوظ: اللوحتان + المزج + سجل الحركة (Automation). */
data class RemixPreset(
    val id: String,
    val name: String,
    val createdAt: Long,
    val deckA: RemixDeckState = RemixDeckState(),
    val deckB: RemixDeckState = RemixDeckState(),
    /** 0 = A بس، 1 = B بس */
    val crossfader: Float = 0.5f,
    /** 0..1 */
    val master: Float = 0.9f,
    /** سجل الحركة بصيغة JSON (يُعاد تشغيله/مشاركته، مش صوت) */
    val eventsJson: String = "[]"
) {
    fun deck(deck: RemixDeck): RemixDeckState = if (deck == RemixDeck.A) deckA else deckB
}

/** حدث واحد في سجل حركة الريمكس (وقته نسبة لبداية التسجيل). */
data class RemixEvent(
    val atMs: Long,
    val kind: String,
    val deck: String,
    val value: Float
) {
    fun toJson(): String =
        """{"at":$atMs,"kind":"$kind","deck":"$deck","value":$value}"""
}

/**
 * حسابات الريمكس النقية — كلها دوال بدون حالة عشان تتغطّى باختبارات وحدة
 * وتشتغل بنفس النتيجة في الواجهة والمحرك.
 */
object RemixMath {

    /**
     * مزج بقوة متساوية: مجموع مربعي الربح = ١ دايماً، فالصوت ما بينخفضش
     * في منتصف الكروسينج زي المزج الخطي. (٠ = A بس، ١ = B بس)
     */
    fun equalPowerGains(crossfader: Float): Pair<Float, Float> {
        val x = crossfader.coerceIn(0f, 1f)
        val gainA = cos(x * PI / 2.0).toFloat().coerceIn(0f, 1f)
        val gainB = sin(x * PI / 2.0).toFloat().coerceIn(0f, 1f)
        return gainA to gainB
    }

    /** ربح لوحة واحدة بعد الكروسينج والماستر. */
    fun deckGain(
        volume: Float,
        master: Float,
        crossfader: Float,
        deck: RemixDeck
    ): Float {
        val (gainA, gainB) = equalPowerGains(crossfader)
        val cross = if (deck == RemixDeck.A) gainA else gainB
        return (volume.coerceIn(0f, 1f) * master.coerceIn(0f, 1f) * cross).coerceIn(0f, 1f)
    }

    /** مدة النبضة/المازورة بالملي ثانية من الـBPM (١٢٠ افتراضي لو غير معروف). */
    fun beatsToMs(bpm: Float, beats: Float): Long {
        val safeBpm = if (bpm in 30f..300f) bpm else 120f
        val safeBeats = beats.coerceIn(0.0625f, 32f)
        return ((60_000.0 / safeBpm) * safeBeats).roundToLong().coerceAtLeast(60L)
    }

    /** نافذة اللوب من موضع التشغيل الحالي بطول بَد معيّن، مقيّدة بمدة الأغنية. */
    fun padLoop(
        startMs: Long,
        padMs: Long,
        durationMs: Long
    ): Pair<Long, Long> {
        val start = startMs.coerceAtLeast(0L)
        val safeDuration = if (durationMs > 0L) durationMs else Long.MAX_VALUE / 2
        val length = padMs.coerceAtLeast(60L).coerceAtMost(safeDuration.coerceAtLeast(60L))
        val from = start.coerceAtMost((safeDuration - length).coerceAtLeast(0L))
        return from to (from + length)
    }

    /** اللوب لا يتجاوز مدة الأغنية، ويُلغى لو النافذة قصيرة جداً. */
    fun clampLoop(
        startMs: Long,
        endMs: Long,
        durationMs: Long
    ): Pair<Long, Long> {
        val dur = if (durationMs > 0L) durationMs else Long.MAX_VALUE / 2
        val start = startMs.coerceIn(0L, dur)
        val end = endMs.coerceIn(0L, dur)
        return if (end - start > 120L) start to end else 0L to 0L
    }

    /** نسبة تقدّم آمنة 0..1. */
    fun progress(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun clampRate(rate: Float): Float = rate.coerceIn(0.5f, 2f)

    /**
     * حساب BPM بالنقر (Tap Tempo): متوسط بين النقرتين الأخيرتين مع تنعيم خفيف.
     * يُرجع القيمة القديمة لو الفاصل غير منطقي.
     */
    fun tapBpm(previousTapMs: Long, nowMs: Long, currentBpm: Float): Float {
        if (previousTapMs <= 0L || nowMs <= previousTapMs) return currentBpm.coerceIn(0f, 300f)
        val delta = nowMs - previousTapMs
        if (delta < 200L || delta > 2000L) return currentBpm.coerceIn(0f, 300f)
        val measured = (60_000.0 / delta.toDouble()).toFloat().coerceIn(30f, 300f)
        return if (currentBpm in 30f..300f) {
            (currentBpm * 0.65f + measured * 0.35f).coerceIn(30f, 300f)
        } else measured
    }

    /** اسم افتراضي لبريست جديد من التاريخ. */
    fun defaultPresetName(nowMs: Long): String {
        val stamp = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US)
            .format(java.util.Date(nowMs))
        return "ريمكس $stamp"
    }
}
