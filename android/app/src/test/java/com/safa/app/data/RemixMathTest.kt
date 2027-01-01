package com.safa.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات حسابات استوديو الريمكس: المزج المتساوي القوة، حدود اللوب،
 * الإيقاع بالنقر، وحدود السرعة. كلها دوال نقية — من غير أندرويد.
 */
class RemixMathTest {

    @Test
    fun crossfaderAtEndsMutesTheOtherSide() {
        val (aAtZero, bAtZero) = RemixMath.equalPowerGains(0f)
        assertEquals(1f, aAtZero, 0.001f)
        assertEquals(0f, bAtZero, 0.001f)

        val (aAtOne, bAtOne) = RemixMath.equalPowerGains(1f)
        assertEquals(0f, aAtOne, 0.001f)
        assertEquals(1f, bAtOne, 0.001f)
    }

    @Test
    fun crossfaderMidpointKeepsBothSidesAudible() {
        val (a, b) = RemixMath.equalPowerGains(0.5f)
        // المزج المتساوي القوة: 0.707 لكل ناحية، مجموع المربعات = 1
        assertEquals(0.7071f, a, 0.002f)
        assertEquals(0.7071f, b, 0.002f)
        assertEquals(1f, a * a + b * b, 0.01f)
    }

    @Test
    fun gainsAreAlwaysInsideRange() {
        (-20..120).forEach { step ->
            val ratio = step / 100f
            val (a, b) = RemixMath.equalPowerGains(ratio)
            assertTrue(a in 0f..1f)
            assertTrue(b in 0f..1f)
            val gain = RemixMath.deckGain(0.8f, 0.9f, ratio, RemixDeck.A)
            assertTrue(gain in 0f..1f)
        }
    }

    @Test
    fun deckGainRespectsVolumeMasterAndCrossfader() {
        // A بس على الكروسينج، بنص الصوت وماستر كامل
        assertEquals(0.5f, RemixMath.deckGain(0.5f, 1f, 0f, RemixDeck.A), 0.001f)
        // B مقفول تماماً على نفس الوضع
        assertEquals(0f, RemixMath.deckGain(1f, 1f, 0f, RemixDeck.B), 0.001f)
        // ماستر مقفول = صفر للاتنين
        assertEquals(0f, RemixMath.deckGain(1f, 0f, 0.5f, RemixDeck.A), 0.001f)
        assertEquals(0f, RemixMath.deckGain(1f, 0f, 0.5f, RemixDeck.B), 0.001f)
    }

    @Test
    fun beatsToMsFollowsTempo() {
        assertEquals(500L, RemixMath.beatsToMs(120f, 1f))
        assertEquals(2000L, RemixMath.beatsToMs(120f, 4f))
        assertEquals(250L, RemixMath.beatsToMs(120f, 0.5f))
        // إيقاع غير معروف بيرجع 120 افتراضي
        assertEquals(500L, RemixMath.beatsToMs(0f, 1f))
        assertEquals(500L, RemixMath.beatsToMs(10f, 1f))
    }

    @Test
    fun padLoopNeverLeavesTheTrack() {
        val (start, end) = RemixMath.padLoop(
            startMs = 1_000L,
            padMs = 2_000L,
            durationMs = 60_000L
        )
        assertEquals(1_000L, start)
        assertEquals(3_000L, end)

        // قريب من آخر الأغنية: النافذة بتتحشر جوه المدة
        val (nearEndStart, nearEndEnd) = RemixMath.padLoop(
            startMs = 59_500L,
            padMs = 2_000L,
            durationMs = 60_000L
        )
        assertTrue(nearEndStart >= 0L)
        assertTrue(nearEndEnd <= 60_000L)
        assertEquals(2_000L, nearEndEnd - nearEndStart)
    }

    @Test
    fun clampLoopRejectsTinyWindowAndCapsAtDuration() {
        val (start, end) = RemixMath.clampLoop(1_000L, 1_050L, 30_000L)
        assertEquals(0L, start)
        assertEquals(0L, end)

        val (bigStart, bigEnd) = RemixMath.clampLoop(25_000L, 90_000L, 30_000L)
        assertEquals(25_000L, bigStart)
        assertEquals(30_000L, bigEnd)
    }

    @Test
    fun tapTempoMeasuresInterval() {
        assertEquals(120f, RemixMath.tapBpm(1_000L, 1_500L, 0f), 0.5f)
        assertEquals(100f, RemixMath.tapBpm(2_000L, 2_600L, 0f), 0.5f)
        // فاصل غلط (نقرة سريعة جداً) ما يغيّرش القيمة
        assertEquals(120f, RemixMath.tapBpm(1_000L, 1_050L, 120f), 0.01f)
        // أول نقرة بترجع القيمة الحالية زي ما هي
        assertEquals(0f, RemixMath.tapBpm(0L, 5_000L, 0f), 0.01f)
    }

    @Test
    fun rateIsClampedToSupportedRange() {
        assertEquals(0.5f, RemixMath.clampRate(0.1f), 0.001f)
        assertEquals(2f, RemixMath.clampRate(5f), 0.001f)
        assertEquals(1.25f, RemixMath.clampRate(1.25f), 0.001f)
    }

    @Test
    fun deckStateKnowsWhenLoopIsUsable() {
        assertFalse(RemixDeckState(loopStartMs = 1_000L, loopEndMs = 1_050L).hasLoop)
        assertTrue(RemixDeckState(loopStartMs = 1_000L, loopEndMs = 3_000L).hasLoop)
        assertFalse(RemixDeckState().hasLoop)
    }

    @Test
    fun progressIsSafeForUnknownDuration() {
        assertEquals(0f, RemixMath.progress(5_000L, 0L), 0.001f)
        assertEquals(0.5f, RemixMath.progress(30_000L, 60_000L), 0.001f)
        assertEquals(1f, RemixMath.progress(90_000L, 60_000L), 0.001f)
    }
}
