package com.safa.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات نقية لخط الحركة المسجّلة اللي بيتصدّر بيه الريمكس.
 * بتغطّي: تشغيل عادي، بادّات (لوب/stutter)، سيك، فوليم/إيقاف، سرعة،
 * والفيدرات العامة — كل ده من غير أندرويد.
 */
class RemixAutomationTest {

    private fun event(atMs: Long, kind: String, deck: String, value: Float) =
        RemixEvent(atMs = atMs, kind = kind, deck = deck, value = value)

    @Test
    fun noEventsMeansLinearPlaybackWithDefaults() {
        val timeline = RemixAutomation.deckTimeline(
            events = emptyList(),
            deck = RemixDeck.A,
            durationMs = 10_000L,
            defaultRate = 1.5f,
            defaultVolume = 1f
        )
        val moment = timeline.momentAt(2_000.0)
        assertEquals(3_000.0, moment.positionMs, 0.01) // 2000 × 1.5
        assertEquals(1.5f, moment.rate, 0.001f)
        assertTrue(moment.playing)
        assertFalse(moment.hasLoop)
        assertFalse(timeline.hasGainAutomation)
    }

    @Test
    fun padJumpsToLoopStartAndRepeatsInsideTheWindow() {
        // ١٢٠ BPM + بَد «نبضة» = ٥٠٠ مللي ثانية
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(
                event(0L, "bpm", "A", 120f),
                event(2_000L, "pad", "A", PadLength.BEAT.beats)
            ),
            deck = RemixDeck.A,
            durationMs = 10_000L
        )
        assertEquals(2_000.0, timeline.momentAt(2_000.0).positionMs, 0.01)
        val inside = timeline.momentAt(2_200.0)
        assertTrue("اللوب اتفعّل", inside.hasLoop)
        assertEquals(2_200.0, inside.positionMs, 0.01)
        // بعد نهاية النافذة بيرجع لأولها (600 - 500 = 100 فوق البداية)
        assertEquals(2_100.0, timeline.momentAt(2_600.0).positionMs, 0.01)
        assertEquals(2_300.0, timeline.momentAt(3_300.0).positionMs, 0.01)
    }

    @Test
    fun tappingTheSamePadTwiceClearsTheLoop() {
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(
                event(0L, "bpm", "A", 120f),
                event(1_000L, "pad", "A", PadLength.HALF_BEAT.beats),
                event(2_000L, "pad", "A", PadLength.HALF_BEAT.beats)
            ),
            deck = RemixDeck.A,
            durationMs = 10_000L
        )
        assertTrue(timeline.momentAt(1_500.0).hasLoop)
        val after = timeline.momentAt(2_500.0)
        assertFalse("اللوب اتقفل", after.hasLoop)
        // مفيش لف بعد كده: الموقع بيكمل خطّي من مكان ما اللوب وقف
        // (اللوب لف الموقع لـ١٠٠٠ عند ٢٠٠٠، وبعدها ٥٠٠ مللي = ١٥٠٠)
        assertEquals(1_500.0, after.positionMs, 0.01)
    }

    @Test
    fun seekEventMovesThePlayhead() {
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(event(1_000L, "seek", "A", 5_000f)),
            deck = RemixDeck.A,
            durationMs = 20_000L
        )
        assertEquals(5_000.0, timeline.momentAt(1_000.0).positionMs, 0.01)
        assertEquals(5_500.0, timeline.momentAt(1_500.0).positionMs, 0.01)
    }

    @Test
    fun volumeAutomationAndPauseAffectTheGain() {
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(
                event(0L, "volume", "A", 0.4f),
                event(1_500L, "pause", "A", 0f)
            ),
            deck = RemixDeck.A,
            durationMs = 10_000L
        )
        assertTrue(timeline.hasGainAutomation)
        assertEquals(0.4f, timeline.momentAt(1_000.0).gain, 0.01f)
        // بعد الإيقاف: صفر صوت والموقع واقف
        val paused = timeline.momentAt(3_000.0)
        assertEquals(0f, paused.gain, 0.01f)
        assertEquals(1_500.0, paused.positionMs, 0.01)
    }

    @Test
    fun rateAutomationChangesTheSourcePosition() {
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(
                event(0L, "rate", "A", 1f),
                event(1_000L, "rate", "A", 2f)
            ),
            deck = RemixDeck.A,
            durationMs = 10_000L
        )
        assertTrue(timeline.hasRateAutomation)
        assertEquals(1_000.0, timeline.momentAt(1_000.0).positionMs, 0.01)
        assertEquals(2_000.0, timeline.momentAt(1_500.0).positionMs, 0.01)
    }

    @Test
    fun requiredSourceMsCoversTheLoopWindow() {
        val timeline = RemixAutomation.deckTimeline(
            events = listOf(
                event(0L, "bpm", "A", 120f),
                event(5_000L, "pad", "A", PadLength.BAR.beats) // ٤ نبضات = ٢ ثانية
            ),
            deck = RemixDeck.A,
            durationMs = 6_000L
        )
        // النافذة 5000→7000 بس مقطوعة على مدة التصدير/الأغنية
        assertTrue("فك الترميز لازم يغطي نهاية اللوب (${timeline.requiredSourceMs})",
            timeline.requiredSourceMs >= 6_000L)
    }

    @Test
    fun globalTimelineTracksCrossfaderAndMaster() {
        val global = RemixAutomation.globalTimeline(
            events = listOf(
                event(0L, "crossfader", "", 0f),
                event(2_000L, "crossfader", "", 1f),
                event(0L, "master", "", 0.5f)
            ),
            durationMs = 4_000L,
            defaultCrossfader = 0.5f,
            defaultMaster = 0.9f
        )
        assertTrue(global.hasCrossfaderAutomation)
        assertTrue(global.hasMasterAutomation)
        assertEquals(0f, global.crossfaderAt(0.0)!!, 0.001f)
        assertEquals(0f, global.crossfaderAt(1_999.0)!!, 0.001f)
        assertEquals(1f, global.crossfaderAt(2_000.0)!!, 0.001f)
        assertEquals(0.5f, global.masterAt(3_000.0)!!, 0.001f)
    }

    @Test
    fun gainsUseCrossfaderWhenRecordedAndEnvelopeOtherwise() {
        val options = MixOptions(gainA = 0.9f, gainB = 0.9f, master = 1f)

        // كروسينج مسجّل عند ٠ = اللوحة A بس
        val (onlyA, noneB) = RemixAutomation.gains(
            options = options,
            positionMs = 0L,
            durationMs = 10_000L,
            volumeA = null,
            volumeB = null,
            crossfader = 0f,
            master = null
        )
        assertEquals(0.9f, onlyA, 0.01f)
        assertEquals(0f, noneB, 0.001f)

        // مفيش حركة = نفس حساب المزج الثابت
        val automated = RemixAutomation.gains(
            options = options,
            positionMs = 2_000L,
            durationMs = 10_000L,
            volumeA = null,
            volumeB = null,
            crossfader = null,
            master = null
        )
        val static = MixMath.appliedGains(options, 2_000L, 10_000L)
        assertEquals(static.first, automated.first, 0.0001f)
        assertEquals(static.second, automated.second, 0.0001f)
    }

    @Test
    fun volumeAutomationOverridesTheStaticGain() {
        val options = MixOptions(gainA = 0.9f, gainB = 0.9f, master = 0.5f)
        val (gainA, gainB) = RemixAutomation.gains(
            options = options,
            positionMs = 0L,
            durationMs = 10_000L,
            volumeA = 0.8f,
            volumeB = 0f,
            crossfader = 0f, // كل الصوت على A
            master = null
        )
        // A: env(1) × فوليم 0.8 × master 0.5 = 0.4 — وB صفر لأن الفوليم صفر
        assertEquals(0.4f, gainA, 0.01f)
        assertEquals(0f, gainB, 0.001f)
    }

    @Test
    fun hasMotionIgnoresUnrelatedEvents() {
        assertFalse(RemixAutomation.hasMotion(emptyList()))
        assertFalse(
            RemixAutomation.hasMotion(
                listOf(
                    event(0L, "start", "", 0f),
                    event(10L, "load", "A", 12f),
                    event(20L, "bass", "A", 0.4f)
                )
            )
        )
        assertTrue(RemixAutomation.hasMotion(listOf(event(0L, "pad", "A", 1f))))
        assertTrue(RemixAutomation.hasMotion(listOf(event(0L, "crossfader", "", 0.2f))))
    }

    @Test
    fun globalTimelineReturnsNullWithoutRecordedAutomation() {
        val global = RemixAutomation.globalTimeline(emptyList(), durationMs = 5_000L)
        assertNull(global.crossfaderAt(1_000.0))
        assertNull(global.masterAt(1_000.0))
    }
}
