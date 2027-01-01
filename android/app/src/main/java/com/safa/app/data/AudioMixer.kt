package com.safa.app.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

// ===========================================================================
// تصدير ريمكس كملف صوتي حقيقي (M4A / AAC)
//
// البايبلاين كله على الجهاز ومحلي بالكامل:
//   1) فك ترميز الأغنيتين لـPCM 16-bit ستيريو (معدّل العيّنة موحّد 44.1kHz)
//      — لو الأغنية 48kHz أو مونو بتتحوّل تلقائياً.
//   2) مزج الـPCM بمزج متساوي القوة (Equal Power) على الكروسينج فيدر،
//      مع أرباح كل لوحة وسرعتها (السرعة بتغيّر النبرة زي الفينيل).
//   3) ترميز AAC-LC وكتابة M4A عبر MediaMuxer.
//   4) نسخ الملف لمكان اختيار المستخدم (SAF) وحذف الملفات المؤقتة.
// مفيش سيرفر، ومفيش رفع، ومفيش أي ملف بيتسيب في الكاش بعد العملية.
// ===========================================================================

/** نوع الانتقال في الملف المصدَّر. */
enum class MixTransition(val label: String, val hint: String) {
    CROSSFADE("كروسينج تدريجي A ← B", "النص الأول للوحة A والنص التاني للوحة B"),
    BLEND("مزج ثابت (نص ونص)", "اللوحتان مع بعض بنفس القوة من أول الملف"),
    A_ONLY("اللوحة A بس", "تصدير أغنية اللوحة A زي ما هي"),
    B_ONLY("اللوحة B بس", "تصدير أغنية اللوحة B زي ما هي")
}

/** إعدادات التصدير. */
data class MixOptions(
    /** مدة الملف بالمللي ثانية (تُقصّ على مدة الأغاني الحقيقية). */
    val durationMs: Long = 60_000L,
    /** يصدّر أطول مدة ممكنة بدل المدة المختارة. */
    val fullLength: Boolean = true,
    val transition: MixTransition = MixTransition.CROSSFADE,
    /** طول نافذة الكروسينج في نص الملف. */
    val crossfadeMs: Long = 8_000L,
    /** 0..1 لكل لوحة */
    val gainA: Float = 0.9f,
    val gainB: Float = 0.9f,
    /** 0.5..2 — تغيير السرعة (مع النبرة زي الفينيل) */
    val rateA: Float = 1f,
    val rateB: Float = 1f,
    /** الماستر العام للاستوديو (بيتطبّق في مسار الحركة وفي المسار الثابت). */
    val master: Float = 1f,
    val sampleRate: Int = 44_100,
    val channels: Int = 2,
    val bitrate: Int = 192_000,
    /**
     * حركة مسجّلة (بادّات / لوب / سيك / فيدرات / سرعات / تشغيل وإيقاف) بتتطبّق
     * على PCM وقت المزج، فالباكدّات بتتسمع في الملف. فاضية = مزج ثابت زي الأول.
     */
    val automation: List<RemixEvent> = emptyList()
) {
    val hasAutomation: Boolean get() = automation.isNotEmpty()
}

/** حساب نقي لخطة المزج — بيتختبر لوحده بدون أندرويد. */
object MixMath {

    /** سقف آمن لطول الملف المصدَّر (١٢ دقيقة) عشان ما ناكلش ذاكرة/بطارية. */
    const val MAX_EXPORT_MS = 12L * 60L * 1000L
    const val MIN_EXPORT_MS = 1_000L

    /**
     * المدة النهائية = المطلوب، مقيّد بالمدة المتاحة فعلاً بعد السرعة
     * وبسقف [MAX_EXPORT_MS]. لو لوحة واحدة بس موجودة بنستخدم مدتها.
     */
    fun clampedDurationMs(
        options: MixOptions,
        durationA: Long,
        durationB: Long
    ): Long {
        if (durationA <= 0L && durationB <= 0L) return 0L
        val rateA = options.rateA.coerceIn(0.5f, 2f)
        val rateB = options.rateB.coerceIn(0.5f, 2f)
        val availableA = if (durationA > 0L) (durationA / rateA).toLong() else 0L
        val availableB = if (durationB > 0L) (durationB / rateB).toLong() else 0L
        val available = when {
            durationA > 0L && durationB > 0L ->
                if (options.transition == MixTransition.A_ONLY) availableA
                else if (options.transition == MixTransition.B_ONLY) availableB
                else min(availableA, availableB)
            durationA > 0L -> availableA
            else -> availableB
        }
        if (available <= 0L) return 0L
        val wanted = if (options.fullLength) available else options.durationMs
        return wanted.coerceIn(MIN_EXPORT_MS, MAX_EXPORT_MS)
            .coerceAtMost(available)
            .coerceAtLeast(min(MIN_EXPORT_MS, available))
    }

    /**
     * أرباح اللوحتين عند لحظة معيّنة (0..1 لكل واحدة) قبل أرباح المستخدم.
     * الكروسينج متساوي القوة: مجموع المربعات = ١، فالصوت ما ينخفضش في النص.
     */
    fun envelope(
        transition: MixTransition,
        crossfadeMs: Long,
        positionMs: Long,
        durationMs: Long
    ): Pair<Float, Float> {
        if (durationMs <= 0L) return 0f to 0f
        return when (transition) {
            MixTransition.A_ONLY -> 1f to 0f
            MixTransition.B_ONLY -> 0f to 1f
            MixTransition.BLEND -> {
                val half = cos(kotlin.math.PI / 4.0).toFloat()
                half to half
            }
            MixTransition.CROSSFADE -> {
                val fade = crossfadeMs.coerceIn(250L, durationMs)
                val center = durationMs / 2L
                val start = (center - fade / 2L).coerceAtLeast(0L)
                val end = (start + fade).coerceAtMost(durationMs)
                when {
                    positionMs <= start -> 1f to 0f
                    positionMs >= end -> 0f to 1f
                    else -> {
                        val t = ((positionMs - start).toDouble() / (end - start).toDouble())
                            .coerceIn(0.0, 1.0)
                        val a = cos(t * kotlin.math.PI / 2.0).toFloat()
                        val b = sin(t * kotlin.math.PI / 2.0).toFloat()
                        a to b
                    }
                }
            }
        }
    }

    /** أرباح نهائية بعد أرباح المستخدم. */
    fun appliedGains(
        options: MixOptions,
        positionMs: Long,
        durationMs: Long
    ): Pair<Float, Float> {
        val (a, b) = envelope(options.transition, options.crossfadeMs, positionMs, durationMs)
        val master = options.master.coerceIn(0f, 1f)
        return (a * options.gainA.coerceIn(0f, 1f) * master).coerceIn(0f, 1f) to
            (b * options.gainB.coerceIn(0f, 1f) * master).coerceIn(0f, 1f)
    }

    fun outputFrames(durationMs: Long, sampleRate: Int): Long {
        if (durationMs <= 0L || sampleRate <= 0) return 0L
        return durationMs * sampleRate / 1000L
    }

    /**
     * أقصى مدة ممكنة بميزانية مساحة معيّنة. الحساب بيفترض ٣ ملفات PCM مؤقتة
     * (لوحة A + لوحة B + المزج) بستيريو 16-bit — بعد كده بيتحوّلوا لـM4A صغير.
     */
    fun maxDurationForSpace(budgetBytes: Long, sampleRate: Int, channels: Int): Long {
        if (budgetBytes <= 0L || sampleRate <= 0 || channels <= 0) return 0L
        val bytesPerMs = (sampleRate.toLong() * channels * 2L * 3L) / 1000L
        if (bytesPerMs <= 0L) return 0L
        return (budgetBytes / bytesPerMs).coerceIn(0L, MAX_EXPORT_MS)
    }

    /** تقدير حجم الملفات المؤقتة لخطة تصدير معيّنة. */
    fun estimatedWorkingBytes(durationMs: Long, sampleRate: Int, channels: Int): Long {
        if (durationMs <= 0L) return 0L
        return durationMs * sampleRate.toLong() * channels * 2L * 3L / 1000L
    }

    /** موقع القراءة من اللوحة عند إطار مخرج معيّن (مع السرعة). */
    fun sourcePosition(outputFrame: Long, rate: Float): Double =
        outputFrame.toDouble() * rate.coerceIn(0.5f, 2f).toDouble()

    /** دمج عيّنتين (نطاق -1..1) مع قصّ آمن. */
    fun mixSample(a: Float, b: Float, gainA: Float, gainB: Float): Float =
        (a * gainA + b * gainB).coerceIn(-1f, 1f)
}

/** تقدّم عملية التصدير. */
data class MixProgress(val phase: String, val percent: Int)

/** استثناء مقروء بالعربي لأي مشكلة في التصدير. */
class MixException(message: String) : Exception(message)

/** إلغاء الطلب من المستخدم. */
class MixCancelled : Exception("اتلغى التصدير")

/**
 * مصدّر الريمكس: فك ترميز → مزج PCM → ترميز AAC → حفظ M4A.
 * يعمل على خيط خلفي (Dispatchers.IO) وهو آمن الاستخدام مرة واحدة لكل طلب.
 */
class AudioMixer(private val context: Context) {

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    /**
     * يصدّر الريمكس للمسار [targetUri]. يرجع مدة الملف الناتجة بالمللي ثانية.
     * بيرمي [MixException] برسالة عربية واضحة، أو [MixCancelled] لو المستخدم ألغى.
     */
    fun renderToM4a(
        targetUri: Uri,
        trackA: MusicTrack?,
        trackB: MusicTrack?,
        options: MixOptions,
        onProgress: (MixProgress) -> Unit
    ): Long {
        if (trackA == null && trackB == null) {
            throw MixException("محتاج أغنيتين على الأقل على اللوحة قبل التصدير.")
        }
        cancelled = false
        val work = File(context.cacheDir, "remix_export_${System.currentTimeMillis()}")
        if (!work.mkdirs()) throw MixException("مش قادر أجهّز مساحة مؤقتة للتصدير.")
        val pcmA = File(work, "deck_a.pcm")
        val pcmB = File(work, "deck_b.pcm")
        val mixed = File(work, "mix.pcm")
        val m4a = File(work, "remix.m4a")

        val effective = if (trackA == null) {
            options.copy(transition = MixTransition.B_ONLY)
        } else if (trackB == null) {
            options.copy(transition = MixTransition.A_ONLY)
        } else {
            options
        }
        val sampleRate = effective.sampleRate.coerceIn(8_000, 48_000)
        val channels = 2

        try {
            // ---------- 0) خطة المدة وميزانية المساحة ----------
            // بنفك ترميز الجزء اللي هنصدّره بس (مش الأغنية كلها) عشان الملفات
            // المؤقتة تفضل صغيرة حتى لو الأغنية ساعة كاملة.
            val metaA = trackA?.durationMs ?: 0L
            val metaB = trackB?.durationMs ?: 0L
            val requestedMs = MixMath.clampedDurationMs(effective, metaA, metaB)
            val budgetBytes = (context.cacheDir.usableSpace.coerceAtLeast(0L) * 55L / 100L)
            val spaceMaxMs = MixMath.maxDurationForSpace(budgetBytes, sampleRate, channels)
            if (spaceMaxMs < MIN_WORKING_MS) {
                throw MixException(
                    "مساحة التخزين الحرة مش كفاية لتصدير الريمكس. فرّغ مساحة وجرّب تاني."
                )
            }
            val plannedMs = when {
                requestedMs in 1..spaceMaxMs -> requestedMs
                requestedMs > spaceMaxMs -> spaceMaxMs
                else -> spaceMaxMs
            }
            // الحركة المسجّلة (بادّات/لوب/فيدرات/سرعات) بتتحوّل لخط زمني هنا
            // مرة واحدة، وبعدها بنعرف أطول مكان في الأغنية هنقرأه بالظبط.
            val timelineA = if (effective.hasAutomation && trackA != null) {
                RemixAutomation.deckTimeline(
                    events = effective.automation,
                    deck = RemixDeck.A,
                    durationMs = plannedMs,
                    defaultRate = effective.rateA,
                    defaultVolume = 1f,
                    trackDurationMs = metaA
                )
            } else {
                null
            }
            val timelineB = if (effective.hasAutomation && trackB != null) {
                RemixAutomation.deckTimeline(
                    events = effective.automation,
                    deck = RemixDeck.B,
                    durationMs = plannedMs,
                    defaultRate = effective.rateB,
                    defaultVolume = 1f,
                    trackDurationMs = metaB
                )
            } else {
                null
            }
            val globalTimeline = if (effective.hasAutomation) {
                RemixAutomation.globalTimeline(
                    events = effective.automation,
                    durationMs = plannedMs,
                    defaultCrossfader = 0.5f,
                    defaultMaster = effective.master
                )
            } else {
                null
            }

            // مدة فك الترميز: أطول مكان الحركة هتقرأه، ومحدودة بميزانية المساحة
            // (لو الحركة فيها سيك لآخر أغنية طويلة، منفكّش الأغنية كلها).
            val decodeMsA = (timelineA?.requiredSourceMs ?: (plannedMs * effective.rateA).toLong())
                .coerceIn(plannedMs, spaceMaxMs)
            val decodeMsB = (timelineB?.requiredSourceMs ?: (plannedMs * effective.rateB).toLong())
                .coerceIn(plannedMs, spaceMaxMs)
            val limitFramesA = (decodeMsA + DECODE_MARGIN_MS) * sampleRate / 1000L
            val limitFramesB = (decodeMsB + DECODE_MARGIN_MS) * sampleRate / 1000L
            if (plannedMs < requestedMs && requestedMs > 0L) {
                onProgress(
                    MixProgress(
                        "المساحة الحرة تكفي ${plannedMs / 1000} ثانية — بنكمّل بالمتاح.",
                        2
                    )
                )
            }

            // ---------- 1) فك الترميز ----------
            var framesA = 0L
            var framesB = 0L
            if (trackA != null) {
                onProgress(MixProgress("بنفك ترميز اللوحة A…", 4))
                framesA = decodeToPcm(
                    trackA.uri, pcmA, sampleRate, channels, limitFramesA
                ) { fraction ->
                    onProgress(MixProgress("بنفك ترميز اللوحة A…", 4 + (fraction * 24).toInt()))
                }
            }
            throwIfCancelled()
            if (trackB != null) {
                onProgress(MixProgress("بنفك ترميز اللوحة B…", 30))
                framesB = decodeToPcm(
                    trackB.uri, pcmB, sampleRate, channels, limitFramesB
                ) { fraction ->
                    onProgress(MixProgress("بنفك ترميز اللوحة B…", 30 + (fraction * 24).toInt()))
                }
            }
            throwIfCancelled()

            val durationA = framesA * 1000L / sampleRate
            val durationB = framesB * 1000L / sampleRate
            val durationMs = MixMath.clampedDurationMs(effective, durationA, durationB)
            if (durationMs <= 0L) throw MixException("الأغاني اللي على اللوحات مدتها صفر أو مش قابلة للقراءة.")

            // ---------- 2) المزج ----------
            val mixingLabel = if (timelineA != null || timelineB != null) {
                "بنمزج اللوحتين والباكدّات…"
            } else {
                "بنمزج اللوحتين…"
            }
            onProgress(MixProgress(mixingLabel, 56))
            val mixedFrames = mixToPcm(
                pcmA = pcmA.takeIf { framesA > 0L },
                framesA = framesA,
                rateA = effective.rateA,
                pcmB = pcmB.takeIf { framesB > 0L },
                framesB = framesB,
                rateB = effective.rateB,
                output = mixed,
                durationMs = durationMs,
                sampleRate = sampleRate,
                channels = channels,
                options = effective,
                timelineA = timelineA,
                timelineB = timelineB,
                globalTimeline = globalTimeline
            ) { fraction ->
                onProgress(MixProgress(mixingLabel, 56 + (fraction * 20).toInt()))
            }
            throwIfCancelled()
            if (mixedFrames <= 0L) {
                throw MixException("المزج طلع فاضي — يمكن الأغاني على اللوحات مش قابلة للقراءة.")
            }
            val actualDurationMs = mixedFrames * 1000L / sampleRate

            // ---------- 3) ترميز AAC + M4A ----------
            onProgress(MixProgress("بنحوّل لملف M4A…", 78))
            encodeAac(
                pcmFile = mixed,
                outFile = m4a,
                sampleRate = sampleRate,
                channels = channels,
                bitrate = effective.bitrate
            ) { fraction ->
                onProgress(MixProgress("بنحوّل لملف M4A…", 78 + (fraction * 18).toInt()))
            }
            throwIfCancelled()

            // ---------- 4) الحفظ في مكان المستخدم ----------
            onProgress(MixProgress("بنحفظ الملف…", 97))
            copyToUri(m4a, targetUri)
            onProgress(MixProgress("تم", 100))
            return if (actualDurationMs > 0L) actualDurationMs else durationMs
        } finally {
            cancelled = false
            runCatching { work.deleteRecursively() }
        }
    }

    private fun throwIfCancelled() {
        if (cancelled) throw MixCancelled()
    }

    // ----------------------------------------------------------------------
    // 1) فك الترميز إلى PCM 16-bit (بمعدّل/قنوات موحّدة)
    // ----------------------------------------------------------------------
    private fun decodeToPcm(
        uri: Uri,
        outFile: File,
        targetRate: Int,
        targetChannels: Int,
        maxFrames: Long = 0L,
        onFraction: (Float) -> Unit
    ): Long {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var sink: PcmSink? = null
        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (_: Exception) {
                throw MixException("مش قادر أفتح ملف الأغنية — يمكن اتحذف من الجهاز.")
            }
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            val audioFormat = format
            if (trackIndex < 0 || audioFormat == null) {
                throw MixException("الملف ده مفيهوش مسار صوتي صالح.")
            }
            extractor.selectTrack(trackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)
                ?: throw MixException("صيغة الصوت غير معروفة.")

            val durationUs = try {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } catch (_: Exception) {
                0L
            }

            val decoder = try {
                MediaCodec.createDecoderByType(mime)
            } catch (_: Exception) {
                throw MixException("الجهاز ده مش بيدعم فك ترميز الصيغة دي.")
            }
            codec = decoder
            try {
                decoder.configure(audioFormat, null, null, 0)
                decoder.start()
            } catch (_: Exception) {
                throw MixException("مقدرناش نبدأ فك الترميز للصيغة دي.")
            }

            val resampler = PcmResampler(targetRate, targetChannels)
            // نبدأ بمعدّل وقنوات الملف نفسه، وبعدين نحدّثهم لو المُفكِّك أعلن
            // غير كده (مثلاً HE-AAC بيطلع ستيريو بمعدّل مختلف عن الحاوية).
            resampler.update(
                audioFormat.optInt(MediaFormat.KEY_SAMPLE_RATE, targetRate),
                audioFormat.optInt(MediaFormat.KEY_CHANNEL_COUNT, targetChannels),
                false
            )
            val output = PcmSink(outFile, targetChannels)
            sink = output
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastProgress = -1
            var idleLoops = 0

            while (!outputDone) {
                throwIfCancelled()
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                            ?: throw MixException("مشكلة في ذاكرة فك الترميز.")
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex, 0, sampleSize,
                                extractor.sampleTime.coerceAtLeast(0L), 0
                            )
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        idleLoops++
                        if (idleLoops > MAX_IDLE_LOOPS) {
                            throw MixException("فك الترميز واخد وقت طويل جداً — الملف ممكن يكون تالف.")
                        }
                    }

                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = decoder.outputFormat
                        val rate = outFormat.optInt(MediaFormat.KEY_SAMPLE_RATE, targetRate)
                        val channelCount = outFormat.optInt(MediaFormat.KEY_CHANNEL_COUNT, targetChannels)
                        val isFloat = outFormat.optInt(
                            MediaFormat.KEY_PCM_ENCODING,
                            android.media.AudioFormat.ENCODING_PCM_16BIT
                        ) == android.media.AudioFormat.ENCODING_PCM_FLOAT
                        resampler.update(rate, channelCount, isFloat)
                    }

                    else -> {
                        if (outputIndex >= 0) {
                            idleLoops = 0
                            val outputBuffer = decoder.getOutputBuffer(outputIndex)
                            if (outputBuffer != null && bufferInfo.size > 0) {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                resampler.process(outputBuffer) { frame -> output.writeFrame(frame) }
                            }
                            decoder.releaseOutputBuffer(outputIndex, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                            // وقفنا عند المدة المطلوبة: مش محتاجين باقي الأغنية
                            if (maxFrames > 0L && output.frames >= maxFrames) {
                                outputDone = true
                            }
                            if (durationUs > 0L) {
                                val fraction = (bufferInfo.presentationTimeUs.toFloat() / durationUs.toFloat())
                                    .coerceIn(0f, 1f)
                                val percent = (fraction * 100).toInt()
                                if (percent != lastProgress && percent % 4 == 0) {
                                    lastProgress = percent
                                    onFraction(fraction)
                                }
                            }
                        }
                    }
                }
            }
            sink.close()
            return output.frames
        } finally {
            runCatching { sink?.close() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    // ----------------------------------------------------------------------
    // 2) المزج بمزج متساوي القوة + سرعة كل لوحة
    // ----------------------------------------------------------------------
    private fun mixToPcm(
        pcmA: File?,
        framesA: Long,
        rateA: Float,
        pcmB: File?,
        framesB: Long,
        rateB: Float,
        output: File,
        durationMs: Long,
        sampleRate: Int,
        channels: Int,
        options: MixOptions,
        timelineA: DeckTimeline? = null,
        timelineB: DeckTimeline? = null,
        globalTimeline: GlobalTimeline? = null,
        onFraction: (Float) -> Unit
    ): Long {
        val totalFrames = MixMath.outputFrames(durationMs, sampleRate)
        if (totalFrames <= 0L) throw MixException("مدة الملف المصدَّر غير صالحة.")

        val readerA = pcmA?.let { PcmReader(it, channels) }
        val readerB = pcmB?.let { PcmReader(it, channels) }
        val sink = PcmSink(output, channels)
        val frameA0 = ShortArray(channels)
        val frameA1 = ShortArray(channels)
        val frameB0 = ShortArray(channels)
        val frameB1 = ShortArray(channels)
        val mixedFrame = FloatArray(channels)

        try {
            var nextReport = 0L
            var index = 0L
            val automated = timelineA != null || timelineB != null
            while (index < totalFrames) {
                throwIfCancelled()
                val positionMs = index * 1000L / sampleRate
                val positionMsD = index * 1000.0 / sampleRate

                // مكان كل لوحة: من الحركة المسجّلة (لوب/بادّات/سيك/سرعة) أو خطّي
                val momentA = timelineA?.momentAt(positionMsD)
                val momentB = timelineB?.momentAt(positionMsD)
                val sourceA = momentA?.let { it.positionMs * sampleRate / 1000.0 }
                    ?: MixMath.sourcePosition(index, rateA)
                val sourceB = momentB?.let { it.positionMs * sampleRate / 1000.0 }
                    ?: MixMath.sourcePosition(index, rateB)

                // الأرباح: حركة الفيدرات وقت التسجيل لو موجودة، وإلا إعدادات التصدير
                val (gainA, gainB) = if (automated) {
                    RemixAutomation.gains(
                        options = options,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        volumeA = if (timelineA?.hasGainAutomation == true) momentA?.gain else null,
                        volumeB = if (timelineB?.hasGainAutomation == true) momentB?.gain else null,
                        crossfader = globalTimeline?.crossfaderAt(positionMsD),
                        master = globalTimeline?.masterAt(positionMsD)
                    )
                } else {
                    MixMath.appliedGains(options, positionMs, durationMs)
                }

                val aValid = readerA != null && sampleAt(readerA, sourceA, framesA, frameA0, frameA1)
                val bValid = readerB != null && sampleAt(readerB, sourceB, framesB, frameB0, frameB1)
                if (!aValid && !bValid) break

                val fracA = (sourceA - floor(sourceA)).toFloat()
                val fracB = (sourceB - floor(sourceB)).toFloat()
                for (c in 0 until channels) {
                    val aValue = if (aValid) {
                        val s0 = frameA0[c] / 32768f
                        val s1 = frameA1[c] / 32768f
                        s0 + (s1 - s0) * fracA
                    } else 0f
                    val bValue = if (bValid) {
                        val s0 = frameB0[c] / 32768f
                        val s1 = frameB1[c] / 32768f
                        s0 + (s1 - s0) * fracB
                    } else 0f
                    mixedFrame[c] = MixMath.mixSample(aValue, bValue, gainA, gainB)
                }
                sink.writeFrame(mixedFrame)

                if (index >= nextReport) {
                    onFraction((index.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                    nextReport = index + totalFrames / 40L
                }
                index++
            }
            sink.close()
            return sink.frames
        } finally {
            runCatching { sink.close() }
            runCatching { readerA?.close() }
            runCatching { readerB?.close() }
        }
    }

    /** يقرأ إطارين متتاليين من المصدر (للقراءة بين الإطارات مع السرعة). */
    private fun sampleAt(
        reader: PcmReader,
        position: Double,
        frames: Long,
        first: ShortArray,
        second: ShortArray
    ): Boolean {
        if (frames <= 1L) {
            if (frames <= 0L) return false
            reader.frameAt(0L, first)
            reader.frameAt(0L, second)
            return true
        }
        val base = floor(position).toLong()
        if (base >= frames - 1L) {
            reader.frameAt(frames - 1L, first)
            reader.frameAt(frames - 1L, second)
            return true
        }
        if (base < 0L) return false
        reader.frameAt(base, first)
        reader.frameAt(base + 1L, second)
        return true
    }

    // ----------------------------------------------------------------------
    // 3) ترميز AAC-LC وكتابة M4A
    // ----------------------------------------------------------------------
    private fun encodeAac(
        pcmFile: File,
        outFile: File,
        sampleRate: Int,
        channels: Int,
        bitrate: Int,
        onFraction: (Float) -> Unit
    ) {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels
        )
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate.coerceIn(64_000, 320_000))
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)

        var encoderRef: MediaCodec? = null
        var muxerRef: MediaMuxer? = null
        var inputRef: BufferedInputStream? = null
        var muxerStarted = false

        try {
            val encoder = try {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            } catch (_: Exception) {
                throw MixException("الجهاز ده مش بيدعم ترميز AAC لملف M4A.")
            }
            encoderRef = encoder
            try {
                encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()
            } catch (_: Exception) {
                throw MixException("مقدرناش نبدأ ترميز AAC على الجهاز ده.")
            }

            val muxer = try {
                MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } catch (_: Exception) {
                throw MixException("مقدرناش نجهّز ملف M4A على الجهاز.")
            }
            muxerRef = muxer
            val input = BufferedInputStream(FileInputStream(pcmFile), 64 * 1024)
            inputRef = input

            val bufferInfo = MediaCodec.BufferInfo()
            val frameBytes = channels * 2
            val totalBytes = pcmFile.length().coerceAtLeast(1L)
            var bytesRead = 0L
            var trackIndex = -1
            var presentationTimeUs = 0L
            var inputFinished = false
            var eosQueued = false
            var outputDone = false
            var lastPercent = -1
            var idleLoops = 0

            while (!outputDone) {
                throwIfCancelled()

                // ---------- تغذية المُرمِّز ----------
                if (!eosQueued) {
                    val inputIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = encoder.getInputBuffer(inputIndex)
                            ?: throw MixException("مشكلة في ذاكرة الترميز.")
                        inputBuffer.clear()
                        val capacity = inputBuffer.capacity()
                        val maxFrames = (capacity / frameBytes).coerceAtLeast(1)
                        val chunk = ByteArray(maxFrames * frameBytes)
                        var filled = 0
                        while (filled < chunk.size) {
                            val read = input.read(chunk, filled, chunk.size - filled)
                            if (read <= 0) {
                                inputFinished = true
                                break
                            }
                            filled += read
                            bytesRead += read
                        }
                        // إطارات كاملة بس (أي بايت ناقص آخر الملف أقل من إطار)
                        val usable = (filled / frameBytes) * frameBytes
                        // لو خلص الملف: نبعته في نفس البلوك بعلامة النهاية (شغّال مع MediaCodec)
                        val flags = if (inputFinished) {
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM
                        } else {
                            0
                        }
                        if (usable > 0) {
                            inputBuffer.put(chunk, 0, usable)
                            encoder.queueInputBuffer(inputIndex, 0, usable, presentationTimeUs, flags)
                            val frames = usable / frameBytes
                            presentationTimeUs += frames.toLong() * 1_000_000L / sampleRate
                        } else {
                            encoder.queueInputBuffer(inputIndex, 0, 0, presentationTimeUs, flags)
                        }
                        if (inputFinished) eosQueued = true

                        val fraction = (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        onFraction((fraction * 0.65f).coerceAtMost(0.65f))
                    }
                }

                // ---------- تفريغ المُرمِّز ----------
                val outputIndex = encoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        idleLoops++
                        if (idleLoops > MAX_IDLE_LOOPS) {
                            throw MixException("الترميز واخد وقت طويل جداً — جرّب مدة أقصر.")
                        }
                    }

                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }

                    outputIndex >= 0 -> {
                        idleLoops = 0
                        val encoded = encoder.getOutputBuffer(outputIndex)
                        val isConfig =
                            bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (encoded != null && bufferInfo.size > 0 && !isConfig && muxerStarted) {
                            encoded.position(bufferInfo.offset)
                            encoded.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                            val percent = (65 + 34 * (bytesRead.toFloat() / totalBytes.toFloat())).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onFraction((percent / 100f).coerceIn(0f, 1f))
                            }
                        }
                        encoder.releaseOutputBuffer(outputIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { inputRef?.close() }
            runCatching { encoderRef?.stop() }
            runCatching { encoderRef?.release() }
            if (muxerStarted) {
                runCatching { muxerRef?.stop() }
            }
            runCatching { muxerRef?.release() }
        }
        if (!muxerStarted) {
            throw MixException("ترميز M4A فشل على الجهاز ده — جرّب مدة أقصر أو أغنية تانية.")
        }
        if (outFile.length() <= 0L) {
            throw MixException("الملف المصدَّر طلع فاضي — جرّب أغانيتين تانيتين.")
        }
    }

    // ----------------------------------------------------------------------
    // 4) نسخ الملف الناتج لمكان المستخدم (SAF)
    // ----------------------------------------------------------------------
    private fun copyToUri(source: File, targetUri: Uri) {
        try {
            context.contentResolver.openOutputStream(targetUri)?.use { output ->
                FileInputStream(source).use { sourceStream ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = sourceStream.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw MixException("مش قادر أكتب في المكان اللي اخترته.")
        } catch (e: MixException) {
            throw e
        } catch (_: Exception) {
            throw MixException("مقدرناش نحفظ الملف في المكان اللي اخترته. جرّب مكان تاني.")
        }
    }

    // ----------------------------------------------------------------------
    // أدوات PCM
    // ----------------------------------------------------------------------
    /** كاتب PCM 16-bit little-endian ببلوك بايتات (سريع وما بياكلش ذاكرة). */
    private class PcmSink(file: File, private val channels: Int) {
        private val stream = BufferedOutputStream(FileOutputStream(file), 1 shl 20)
        private val buffer = ByteArray(1 shl 16)
        private var position = 0
        var frames: Long = 0L
            private set
        private var closed = false

        fun writeFrame(frame: FloatArray) {
            if (closed) return
            for (c in 0 until channels) {
                val sample = (frame[if (c < frame.size) c else 0].coerceIn(-1f, 1f) * 32767f).toInt()
                if (position + 2 > buffer.size) flush()
                buffer[position++] = (sample and 0xFF).toByte()
                buffer[position++] = ((sample shr 8) and 0xFF).toByte()
            }
            frames++
        }

        private fun flush() {
            if (position > 0) {
                stream.write(buffer, 0, position)
                position = 0
            }
        }

        fun close() {
            if (closed) return
            closed = true
            runCatching {
                flush()
                stream.flush()
                stream.close()
            }
        }
    }

    /** قارئ PCM 16-bit ببلوكات (وصول عشوائي سريع جوه البلوك). */
    private class PcmReader(file: File, private val channels: Int) {
        private val raf = RandomAccessFile(file, "r")
        private val framesTotal = raf.length() / (channels * 2L)
        private val block = ShortArray(BLOCK_FRAMES * channels)
        private var blockStart = -1L
        private var blockFrames = 0
        private var closed = false

        fun frameAt(frameIndex: Long, out: ShortArray): Boolean {
            if (closed || frameIndex < 0L || frameIndex >= framesTotal) return false
            if (blockStart < 0L || frameIndex < blockStart || frameIndex >= blockStart + blockFrames) {
                if (!loadBlock(frameIndex)) return false
            }
            val offset = ((frameIndex - blockStart) * channels).toInt()
            for (c in 0 until channels) {
                out[c] = block[offset + c]
            }
            return true
        }

        private fun loadBlock(frameIndex: Long): Boolean {
            val start = (frameIndex / BLOCK_FRAMES) * BLOCK_FRAMES
            val bytesWanted = (min(BLOCK_FRAMES.toLong(), framesTotal - start) * channels * 2L).toInt()
            if (bytesWanted <= 0) return false
            val bytes = ByteArray(bytesWanted)
            try {
                raf.seek(start * channels * 2L)
                var read = 0
                while (read < bytesWanted) {
                    val chunk = raf.read(bytes, read, bytesWanted - read)
                    if (chunk <= 0) break
                    read += chunk
                }
                if (read <= 0) return false
                val frames = read / (channels * 2)
                for (i in 0 until frames * channels) {
                    val low = bytes[i * 2].toInt() and 0xFF
                    val high = bytes[i * 2 + 1].toInt()
                    block[i] = ((high shl 8) or low).toShort()
                }
                blockStart = start
                blockFrames = frames
                return frames > 0
            } catch (_: Exception) {
                return false
            }
        }

        fun close() {
            if (closed) return
            closed = true
            runCatching { raf.close() }
        }

        companion object {
            private const val BLOCK_FRAMES = 4096
        }
    }

    /**
     * محوّل PCM: بيتعامل مع 16-bit وFloat، مونو/ستيريو، وأي معدّل عيّنة
     * (Linear Resampling) — الهدف إن اللوحتين يبقوا بنفس المعدّل والقنوات.
     */
    private class PcmResampler(
        private val targetRate: Int,
        private val targetChannels: Int
    ) {
        private var srcRate = 0
        private var srcChannels = 0
        private var floatPcm = false
        private var step = 1.0
        private var position = 0.0
        private var tail: FloatArray? = null
        private var first = FloatArray(0)
        private var second = FloatArray(0)

        fun update(rate: Int, channels: Int, isFloat: Boolean) {
            val safeChannels = channels.coerceIn(1, 8)
            val safeRate = if (rate in 8_000..192_000) rate else targetRate
            if (srcChannels == safeChannels && srcRate == safeRate && floatPcm == isFloat) return
            srcRate = safeRate
            srcChannels = safeChannels
            floatPcm = isFloat
            step = safeRate.toDouble() / targetRate.toDouble()
            position = 0.0
            tail = null
            first = FloatArray(safeChannels)
            second = FloatArray(safeChannels)
        }

        fun process(buffer: java.nio.ByteBuffer, sink: (FloatArray) -> Unit) {
            if (srcChannels <= 0) return
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            val remaining = buffer.remaining()
            val bytesPerSample = if (floatPcm) 4 else 2
            val frameBytes = bytesPerSample * srcChannels
            val frameCount = remaining / frameBytes
            if (frameCount <= 0) return

            val chunk = FloatArray(frameCount * srcChannels)
            if (floatPcm) {
                val floats = buffer.asFloatBuffer()
                var i = 0
                while (i < chunk.size && floats.remaining() > 0) {
                    chunk[i] = floats.get()
                    i++
                }
            } else {
                val shorts = buffer.asShortBuffer()
                var i = 0
                while (i < chunk.size && shorts.remaining() > 0) {
                    chunk[i] = shorts.get() / 32768f
                    i++
                }
            }

            val hasTail = tail != null
            val totalFrames = frameCount + if (hasTail) 1 else 0
            val previous = tail
            val outFrame = FloatArray(targetChannels)

            fun frameInto(index: Int, into: FloatArray) {
                if (hasTail && index == 0 && previous != null) {
                    for (c in 0 until srcChannels) into[c] = previous[c]
                } else {
                    val sourceIndex = if (hasTail) index - 1 else index
                    val base = sourceIndex * srcChannels
                    for (c in 0 until srcChannels) into[c] = chunk[base + c]
                }
            }

            while (position + 1.0 < totalFrames.toDouble()) {
                val base = floor(position).toInt()
                val frac = (position - base).toFloat()
                frameInto(base, first)
                frameInto(base + 1, second)
                for (c in 0 until targetChannels) {
                    val sourceChannel = if (c < srcChannels) c else 0
                    val a = first[sourceChannel]
                    val b = second[sourceChannel]
                    outFrame[c] = a + (b - a) * frac
                }
                sink(outFrame)
                position += step
            }

            // آخر إطار بيتحفظ للبلوك الجاي (عشان الاستمرارية)
            val lastIndex = totalFrames - 1
            val newTail = FloatArray(srcChannels)
            frameInto(lastIndex, newTail)
            tail = newTail
            position -= lastIndex.toDouble()
        }
    }

    private fun MediaFormat.optInt(key: String, fallback: Int): Int = try {
        if (containsKey(key)) getInteger(key) else fallback
    } catch (_: Exception) {
        fallback
    }

    companion object {
        private const val TIMEOUT_US = 10_000L
        /** ~20 ثانية بلا أي تقدّم = نوقف بدل ما نعلّق الواجهة. */
        private const val MAX_IDLE_LOOPS = 2000
        /** أقل مدة مفيدة للتصدير (لو المساحة أقل من كده بنعتذر). */
        private const val MIN_WORKING_MS = 5_000L
        /** هامش ثانية ونص زيادة في فك الترميز (آخر إطار ناقص). */
        private const val DECODE_MARGIN_MS = 1_500L
    }
}
