package com.safa.app.data

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.sin

/**
 * اختبار حقيقي لتصدير الريمكس على جهاز أندرويد:
 * بنولّد أغنيتين WAV (نغمة 440Hz ستيريو 44.1kHz + نغمة 660Hz مونو 48kHz)
 * وبعدين بنصدّرهم M4A بالبايبلاين الكامل (فك ترميز → مزج PCM → AAC) ونتأكد إن
 * الملف الناتج بيتفتح وبيتفك ترميزه كصوت فعلي.
 *
 * ده بيغطي اللي اختبارات الوحدة ما تقدرش تغطيه: MediaCodec و MediaMuxer.
 */
@RunWith(AndroidJUnit4::class)
class AudioMixerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var workDir: File

    @Before
    fun setUp() {
        workDir = File(context.cacheDir, "audio_mixer_test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    @Test
    fun exportsCrossfadeM4aFromTwoToneTracks() {
        // لوحة A: ستيريو 44.1kHz — لوحة B: مونو 48kHz (اختبار إعادة العيّنة والقنوات)
        val fileA = File(workDir, "tone_a.wav")
        val fileB = File(workDir, "tone_b.wav")
        writeToneWav(fileA, sampleRate = 44_100, channels = 2, durationMs = 3_000, frequency = 440.0)
        writeToneWav(fileB, sampleRate = 48_000, channels = 1, durationMs = 3_000, frequency = 660.0)

        val trackA = track(id = 1L, file = fileA, durationMs = 3_000L)
        val trackB = track(id = 2L, file = fileB, durationMs = 3_000L)

        val out = File(workDir, "remix.m4a")
        val progress = mutableListOf<Int>()
        val mixer = AudioMixer(context)

        val durationMs = mixer.renderToM4a(
            targetUri = Uri.fromFile(out),
            trackA = trackA,
            trackB = trackB,
            options = MixOptions(
                durationMs = 2_500L,
                fullLength = false,
                transition = MixTransition.CROSSFADE,
                crossfadeMs = 1_000L,
                gainA = 0.9f,
                gainB = 0.9f,
                master = 0.95f,
                // حركة مسجّلة: بَد «نص نبضة» على A + كروسينج للوحة B
                // لازم المزج يلفّ جوه نافذة اللوب ويطبّق الفيدر في نفس الوقت
                automation = listOf(
                    RemixEvent(0L, "bpm", "A", 120f),
                    RemixEvent(0L, "crossfader", "", 0.25f),
                    RemixEvent(400L, "pad", "A", 0.5f),
                    RemixEvent(1_200L, "pad", "A", 0.5f),
                    RemixEvent(1_800L, "crossfader", "", 0.75f)
                )
            ),
            onProgress = { progress += it.percent }
        )

        assertTrue("الملف اتصدّر فعلاً", out.exists())
        assertTrue("حجم الملف معقول (${out.length()} بايت)", out.length() > 4_000L)
        assertTrue("المدة المصدّرة قريبة من المطلوب ($durationMs)", durationMs in 1_500L..3_500L)
        assertTrue("التقدّم وصل لآخره (${progress.lastOrNull()})", (progress.lastOrNull() ?: 0) >= 95)

        // الملف الناتج لازم يتفك ترميزه كصوت حقيقي بمدة قريبة من المطلوبة
        val decoded = decodeFrames(out)
        assertNotNull(decoded)
        val expectedFrames = durationMs * 44_100L / 1000L
        assertTrue(
            "عدد الإطارات المفكوكة ($decoded) قريب من المتوقع ($expectedFrames)",
            decoded in (expectedFrames * 80L / 100L)..(expectedFrames * 120L / 100L)
        )
    }

    @Test
    fun exportsSingleDeckWithoutSecondTrack() {
        val fileA = File(workDir, "single.wav")
        writeToneWav(fileA, sampleRate = 44_100, channels = 2, durationMs = 2_000, frequency = 220.0)
        val out = File(workDir, "single.m4a")
        val mixer = AudioMixer(context)

        val durationMs = mixer.renderToM4a(
            targetUri = Uri.fromFile(out),
            trackA = track(id = 3L, file = fileA, durationMs = 2_000L),
            trackB = null,
            options = MixOptions(
                durationMs = 1_500L,
                fullLength = false,
                transition = MixTransition.A_ONLY
            ),
            onProgress = { }
        )

        assertTrue(out.exists() && out.length() > 2_000L)
        assertTrue("مدة لوحة واحدة منطقية ($durationMs)", durationMs in 800L..2_500L)
    }

    // ----------------------------------------------------------------------
    // أدوات الاختبار: توليد WAV وقراءة M4A
    // ----------------------------------------------------------------------
    private fun track(id: Long, file: File, durationMs: Long) = MusicTrack(
        id = id,
        title = file.nameWithoutExtension,
        artist = "اختبار",
        album = "اختبار",
        albumId = 0L,
        durationMs = durationMs,
        uri = Uri.fromFile(file)
    )

    /** يكتب ملف WAV PCM 16-bit بنغمة نقية (MediaExtractor بيدعم WAV مباشرة). */
    private fun writeToneWav(
        file: File,
        sampleRate: Int,
        channels: Int,
        durationMs: Int,
        frequency: Double
    ) {
        val frames = (durationMs.toLong() * sampleRate / 1000L).toInt()
        val dataSize = frames * channels * 2
        DataOutputStream(BufferedOutputStream(FileOutputStream(file), 1 shl 16)).use { out ->
            out.writeBytes("RIFF")
            writeIntLE(out, 36 + dataSize)
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            writeIntLE(out, 16)
            writeShortLE(out, 1) // PCM
            writeShortLE(out, channels)
            writeIntLE(out, sampleRate)
            writeIntLE(out, sampleRate * channels * 2)
            writeShortLE(out, channels * 2)
            writeShortLE(out, 16)
            out.writeBytes("data")
            writeIntLE(out, dataSize)

            val buffer = ByteArray(channels * 2 * 1024)
            var frame = 0
            while (frame < frames) {
                var offset = 0
                var produced = 0
                while (produced < 1024 && frame < frames) {
                    val value = (sin(2.0 * PI * frequency * frame / sampleRate) * 12_000.0).toInt()
                    for (c in 0 until channels) {
                        buffer[offset++] = (value and 0xFF).toByte()
                        buffer[offset++] = ((value shr 8) and 0xFF).toByte()
                    }
                    frame++
                    produced++
                }
                out.write(buffer, 0, offset)
            }
        }
    }

    private fun writeIntLE(out: DataOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }

    private fun writeShortLE(out: DataOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    /** يفك ترميز الملف الناتج ويرجع عدد الإطارات (PCM) اللي اتقرأت. */
    private fun decodeFrames(file: File): Long {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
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
            assertTrue("ملف M4A فيه مسار صوتي", trackIndex >= 0 && format != null)
            extractor.selectTrack(trackIndex)
            val mime = format!!.getString(MediaFormat.KEY_MIME)!!
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var totalFrames = 0L
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var guard = 0

            while (!outputDone) {
                // حماية من التعليق لو الجهاز ما رجّعش بيانات (يفشل الاختبار بدل ما يعلّق CI)
                check(guard++ < 40_000) { "فك ترميز الملف الناتج واخد وقت طويل جداً" }
                if (!inputDone) {
                    val inputIndex = decoder.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)!!
                        val size = extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(
                                inputIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(
                                inputIndex, 0, size,
                                extractor.sampleTime.coerceAtLeast(0L), 0
                            )
                            extractor.advance()
                        }
                    }
                }
                when (val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    else -> if (outputIndex >= 0) {
                        if (bufferInfo.size > 0) {
                            totalFrames += bufferInfo.size.toLong() / (channels * 2L)
                        }
                        decoder.releaseOutputBuffer(outputIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            return totalFrames
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    @Test
    fun mixMathIsWiredToTheMixerDefaults() {
        // تأكيد سريع إن إعدادات التصدير الافتراضية منطقية
        val defaults = MixOptions()
        assertEquals(44_100, defaults.sampleRate)
        assertEquals(2, defaults.channels)
        assertTrue(defaults.bitrate >= 128_000)
        assertEquals(MixTransition.CROSSFADE, defaults.transition)
    }
}
