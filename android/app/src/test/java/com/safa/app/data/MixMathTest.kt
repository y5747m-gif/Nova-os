package com.safa.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات خطة تصدير الريمكس (M4A): المدة النهائية، أرباح الكروسينج،
 * السرعة، وعدد الإطارات. كلها دوال نقية بدون أندرويد.
 */
class MixMathTest {

    private fun options(
        durationMs: Long = 60_000L,
        fullLength: Boolean = true,
        transition: MixTransition = MixTransition.CROSSFADE,
        crossfadeMs: Long = 8_000L,
        gainA: Float = 1f,
        gainB: Float = 1f,
        rateA: Float = 1f,
        rateB: Float = 1f
    ) = MixOptions(
        durationMs = durationMs,
        fullLength = fullLength,
        transition = transition,
        crossfadeMs = crossfadeMs,
        gainA = gainA,
        gainB = gainB,
        rateA = rateA,
        rateB = rateB
    )

    @Test
    fun crossfadeStartsWithAAndEndsWithB() {
        val start = MixMath.envelope(MixTransition.CROSSFADE, 8_000L, 0L, 60_000L)
        assertEquals(1f, start.first, 0.001f)
        assertEquals(0f, start.second, 0.001f)

        val end = MixMath.envelope(MixTransition.CROSSFADE, 8_000L, 59_999L, 60_000L)
        assertEquals(0f, end.first, 0.001f)
        assertEquals(1f, end.second, 0.001f)
    }

    @Test
    fun crossfadeMidpointIsEqualPower() {
        // النافذة في نص المدة: من 26s لـ34s
        val mid = MixMath.envelope(MixTransition.CROSSFADE, 8_000L, 30_000L, 60_000L)
        assertEquals(0.7071f, mid.first, 0.003f)
        assertEquals(0.7071f, mid.second, 0.003f)
        assertEquals(1f, mid.first * mid.first + mid.second * mid.second, 0.01f)
    }

    @Test
    fun crossfadeWindowIsClampedInsideTrack() {
        val before = MixMath.envelope(MixTransition.CROSSFADE, 8_000L, 25_000L, 60_000L)
        assertEquals(1f, before.first, 0.001f)
        val after = MixMath.envelope(MixTransition.CROSSFADE, 8_000L, 35_000L, 60_000L)
        assertEquals(1f, after.second, 0.001f)
    }

    @Test
    fun blendKeepsBothDecksAtFullPower() {
        val blend = MixMath.envelope(MixTransition.BLEND, 8_000L, 10_000L, 60_000L)
        assertEquals(0.7071f, blend.first, 0.003f)
        assertEquals(0.7071f, blend.second, 0.003f)
    }

    @Test
    fun singleDeckTransitionsAreExclusive() {
        val onlyA = MixMath.envelope(MixTransition.A_ONLY, 8_000L, 5_000L, 60_000L)
        assertEquals(1f, onlyA.first, 0.001f)
        assertEquals(0f, onlyA.second, 0.001f)

        val onlyB = MixMath.envelope(MixTransition.B_ONLY, 8_000L, 5_000L, 60_000L)
        assertEquals(0f, onlyB.first, 0.001f)
        assertEquals(1f, onlyB.second, 0.001f)
    }

    @Test
    fun appliedGainsRespectUserLevels() {
        val gains = MixMath.appliedGains(
            options(gainA = 0.5f, gainB = 1f, transition = MixTransition.A_ONLY),
            positionMs = 0L,
            durationMs = 60_000L
        )
        assertEquals(0.5f, gains.first, 0.001f)
        assertEquals(0f, gains.second, 0.001f)

        val muted = MixMath.appliedGains(
            options(gainA = 0f, gainB = 0f, transition = MixTransition.BLEND),
            positionMs = 10_000L,
            durationMs = 60_000L
        )
        assertEquals(0f, muted.first, 0.001f)
        assertEquals(0f, muted.second, 0.001f)
    }

    @Test
    fun durationFallsBackToShortestDeck() {
        val duration = MixMath.clampedDurationMs(
            options(fullLength = true),
            durationA = 120_000L,
            durationB = 90_000L
        )
        assertEquals(90_000L, duration)
    }

    @Test
    fun singleDeckDurationUsesThatDeck() {
        val durationAOnly = MixMath.clampedDurationMs(
            options(fullLength = true, transition = MixTransition.A_ONLY),
            durationA = 200_000L,
            durationB = 10_000L
        )
        assertEquals(200_000L, durationAOnly)

        val onlyDeckB = MixMath.clampedDurationMs(
            options(fullLength = true),
            durationA = 0L,
            durationB = 75_000L
        )
        assertEquals(75_000L, onlyDeckB)
    }

    @Test
    fun fixedDurationIsUsedWhenShorter() {
        val duration = MixMath.clampedDurationMs(
            options(durationMs = 30_000L, fullLength = false),
            durationA = 200_000L,
            durationB = 200_000L
        )
        assertEquals(30_000L, duration)

        val limitedByTrack = MixMath.clampedDurationMs(
            options(durationMs = 90_000L, fullLength = false),
            durationA = 40_000L,
            durationB = 200_000L
        )
        assertEquals(40_000L, limitedByTrack)
    }

    @Test
    fun durationAccountsForPlaybackRate() {
        val doubleSpeed = MixMath.clampedDurationMs(
            options(fullLength = true, transition = MixTransition.A_ONLY, rateA = 2f),
            durationA = 120_000L,
            durationB = 0L
        )
        assertEquals(60_000L, doubleSpeed)

        val halfSpeed = MixMath.clampedDurationMs(
            options(fullLength = true, transition = MixTransition.A_ONLY, rateA = 0.5f),
            durationA = 120_000L,
            durationB = 0L
        )
        assertEquals(240_000L, halfSpeed)
    }

    @Test
    fun durationIsCappedForSafety() {
        val capped = MixMath.clampedDurationMs(
            options(fullLength = true),
            durationA = 60L * 60L * 1000L,
            durationB = 60L * 60L * 1000L
        )
        assertEquals(MixMath.MAX_EXPORT_MS, capped)
    }

    @Test
    fun zeroDurationsProduceNothing() {
        assertEquals(0L, MixMath.clampedDurationMs(options(), 0L, 0L))
    }

    @Test
    fun outputFramesFollowSampleRate() {
        assertEquals(2_646_000L, MixMath.outputFrames(60_000L, 44_100))
        assertEquals(48_000L, MixMath.outputFrames(1_000L, 48_000))
        assertEquals(0L, MixMath.outputFrames(0L, 44_100))
    }

    @Test
    fun sourcePositionFollowsRate() {
        assertEquals(1_500.0, MixMath.sourcePosition(1_000L, 1.5f), 0.001)
        assertEquals(1_000.0, MixMath.sourcePosition(1_000L, 1f), 0.001)
        // السرعة مقيّدة بين 0.5 و2
        assertEquals(2_000.0, MixMath.sourcePosition(1_000L, 5f), 0.001)
    }

    @Test
    fun spaceBudgetLimitsExportDuration() {
        // ٣ ملفات PCM ستيريو 44.1kHz = 529,200 بايت/ثانية تقريباً
        val oneMinuteBudget = 529_200L * 60L
        val maxMs = MixMath.maxDurationForSpace(oneMinuteBudget, 44_100, 2)
        // الحساب بعدد صحيح من البايتات لكل مللي ثانية (تقريب لأسفل بسيط)
        assertTrue(maxMs in 60_000L..60_100L)

        // ميزانية أكبر من السقف ترجع السقف
        val huge = MixMath.maxDurationForSpace(10_000_000_000L, 44_100, 2)
        assertEquals(MixMath.MAX_EXPORT_MS, huge)

        // مفيش مساحة = صفر
        assertEquals(0L, MixMath.maxDurationForSpace(0L, 44_100, 2))
    }

    @Test
    fun workingBytesEstimateMatchesBudgetMath() {
        val oneMinute = MixMath.estimatedWorkingBytes(60_000L, 44_100, 2)
        assertEquals(529_200L * 60L, oneMinute)
        // التقدير والميزانية متوافقين: نفس المدة ترجع نفس الحد تقريباً
        assertTrue(MixMath.maxDurationForSpace(oneMinute, 44_100, 2) in 60_000L..60_100L)
        assertEquals(0L, MixMath.estimatedWorkingBytes(0L, 44_100, 2))
    }

    @Test
    fun mixSampleClipsInsteadOfOverflowing() {
        assertEquals(0.5f, MixMath.mixSample(0.5f, 0.5f, 0.5f, 0.5f), 0.001f)
        assertEquals(1f, MixMath.mixSample(1f, 1f, 1f, 1f), 0.001f)
        assertEquals(-1f, MixMath.mixSample(-1f, -1f, 1f, 1f), 0.001f)
        assertTrue(MixMath.mixSample(2f, 2f, 1f, 1f) <= 1f)
    }
}
