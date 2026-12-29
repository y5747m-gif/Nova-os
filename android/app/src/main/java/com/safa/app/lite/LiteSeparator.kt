package com.safa.app.lite

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * الوضع الخفيف على الجهاز — فصل صوت/موسيقى بنموذج MDX-Net صغير (TFLite)
 * من غير أي اتصال بالإنترنت، للمقاطع القصيرة فقط (أقل من دقيقة).
 *
 * جودة النموذج الخفيف أقل من فصل السيرفر (Demucs) — وده مذكور بوضوح في الواجهة.
 *
 * عقد النموذج (متطابق مع سكربت التحويل tools/export_mdx_tflite.py):
 *   - الصوت: PCM بصيغة float32، معدل عينات 44100، قناة واحدة (مونو)
 *   - التحليل: STFT بـ n_fft = 2048 وhop = 1024 ونافذة Hann
 *   - إدخال النموذج: [1, 2, 1025, T] (حقيقي/تخيلي للطيف) float32
 *   - مخرج النموذج: [1, 2, 1025, T] — طيف «الصوت بس» (vocals)
 *   - «الموسيقى بس» = الأصلي − الصوت بس (في مجال الزمن بعد iSTFT)
 *   - طول الإطارات الزمنية T يُبنى من طول المقطع؛ النموذج Fully-convolutional
 *
 * النموذج نفسه (`mdx_lite.tflite`) ملف ثنائي كبير نسبياً؛ ضعْه في
 * assets/models/ عند بناء الـ APK (راجع docs/lit-mode.md وREADME).
 * لو الملف غائب، الوضع الخفيف يرجع رسالة صريحة — لا فلاتر مزيفة أبداً.
 */
class LiteSeparator(private val context: Context) {

    companion object {
        const val MODEL_ASSET = "models/mdx_lite.tflite"
        const val SAMPLE_RATE = 44_100
        const val N_FFT = 2048
        const val HOP = 1024
        const val MAX_SECONDS = 60           // الوضع الخفيف للمقاطع القصيرة فقط
        const val CHUNK_FRAMES = 256          // إطارات زمنية لكل استدلال
    }

    class LiteException(message: String) : Exception(message)

    data class LiteResult(
        val vocalsFile: File,
        val musicFile: File
    )

    /** تحقق سريع: هل النموذج مضمّن في الـ APK؟ */
    fun modelAvailable(): Boolean = try {
        context.assets.open(MODEL_ASSET).close()
        true
    } catch (_: Exception) {
        false
    }

    /**
     * فصل مقطع قصير على الجهاز.
     * @param inputUri أغنية من الجهاز (أو ملف محلي)
     * @param durationSec مدة المقطع بالثواني — لو معروفة نرفض الأطول من دقيقة فوراً
     */
    suspend fun separate(inputUri: Uri, durationSec: Int): LiteResult =
        withContext(Dispatchers.Default) {
            if (durationSec > MAX_SECONDS && durationSec > 0) {
                throw LiteException(
                    "الوضع الخفيف للمقاطع الأقل من دقيقة بس. " +
                    "الأغنية دي أطول — استخدم فصل السيرفر للجودة الكاملة."
                )
            }
            if (!modelAvailable()) {
                throw LiteException(
                    "نموذج الوضع الخفيف مش مضمّن في نسخة التطبيق دي. " +
                    "استخدم «فصل بالسيرفر» للجودة الكاملة، أو ابنِ نسخة فيها النموذج (راجع README)."
                )
            }

            // 1) فكّ ترميز الأغنية لـ PCM مونو 44100
            val pcm = decodeToMonoPcm(inputUri)
            if (pcm.size < SAMPLE_RATE / 2) {
                throw LiteException("المقطع قصير أوي (أقل من نص ثانية) — الوضع الخفيف محتاج مقطع أطول.")
            }

            // 2) تحميل نموذج MDX الخفيف
            val interpreter = loadInterpreter()
            try {
                // 3) STFT → طيف مركب
                val (real, imag, frames) = stft(pcm)
                val freqBins = N_FFT / 2 + 1

                // 4) استدلال على دفعات (chunks) وجمع طيف الصوت
                val vocReal = FloatArray(freqBins * frames)
                val vocImag = FloatArray(freqBins * frames)
                for (start in 0 until frames step CHUNK_FRAMES) {
                    val len = minOf(CHUNK_FRAMES, frames - start)
                    val input = Array(1) {
                        Array(2) {
                            Array(freqBins) { f ->
                                FloatArray(len) { t ->
                                    val idx = f * frames + (start + t)
                                    if (it == 0) real[idx] else imag[idx]
                                }
                            }
                        }
                    }
                    val output = Array(1) {
                        Array(2) {
                            Array(freqBins) { FloatArray(len) }
                        }
                    }
                    interpreter.run(input, output)
                    for (c in 0..1) {
                        for (f in 0 until freqBins) {
                            for (t in 0 until len) {
                                val idx = f * frames + (start + t)
                                if (c == 0) vocReal[idx] = output[0][c][f][t]
                                else vocImag[idx] = output[0][c][f][t]
                            }
                        }
                    }
                }

                // 5) iSTFT للصوت، والموسيقى = الأصلي − الصوت
                val vocals = istft(vocReal, vocImag, frames, pcm.size)
                val music = FloatArray(pcm.size) { i -> (pcm[i] - vocals[i]).coerceIn(-1f, 1f) }

                // 6) كتابة WAV
                val dir = File(context.cacheDir, "safa-lite").apply { mkdirs() }
                val stamp = System.currentTimeMillis()
                val vocFile = File(dir, "lite_vocals_$stamp.wav")
                val musFile = File(dir, "lite_music_$stamp.wav")
                writeWavMono(vocFile, vocals)
                writeWavMono(musFile, music)
                LiteResult(vocFile, musFile)
            } finally {
                try { interpreter.close() } catch (_: Exception) {}
            }
        }

    private fun loadInterpreter(): Interpreter {
        val buffer: MappedByteBuffer = try {
            // mmap لملف النموذج من الـ assets (بديل FileUtil.loadMappedFile)
            context.assets.openFd(MODEL_ASSET).use { fd ->
                FileInputStream(fd.fileDescriptor).use { input ->
                    input.channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        fd.startOffset,
                        fd.declaredLength
                    )
                }
            }
        } catch (e: Exception) {
            throw LiteException("مقدرتش أحمل نموذج الوضع الخفيف: ${e.message}")
        }
        // جرّب GPU أولاً (أسرع بكتير على موبايلات حديثة) وارجع لـ CPU عند أي خطأ.
        // GpuDelegate يأتي من مكتبة tensorflow-lite-gpu المضافة في Gradle.
        fun build(useGpu: Boolean): Interpreter {
            val opts = Interpreter.Options().apply { setNumThreads(4) }
            if (useGpu) {
                try {
                    opts.addDelegate(org.tensorflow.lite.gpu.GpuDelegate())
                } catch (_: Throwable) {
                    // GPU غير متاح على الجهاز — CPU يكفي للنموذج الخفيف
                }
            }
            return Interpreter(buffer, opts)
        }
        return try {
            build(useGpu = true)
        } catch (_: Exception) {
            build(useGpu = false)
        }
    }

    // ----------------------------------------------------------------------
    // فك الترميز: أي صيغة مدعومة (mp3/m4a/ogg...) → PCM مونو 44100 float
    // ----------------------------------------------------------------------
    private fun decodeToMonoPcm(uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        val out = mutableListOf<Float>()
        var sourceRate = SAMPLE_RATE
        try {
            extractor.setDataSource(context, uri, null)
            val trackIdx = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                    ?.startsWith("audio/") == true
            } ?: throw LiteException("الملف ده مش صوت… أو الصيغة مش مدعومة على الجهاز.")

            val format = extractor.getTrackFormat(trackIdx)
            try {
                sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } catch (_: Exception) { /* يبقى الافتراضي 44100 */ }
            val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val mime = format.getString(MediaFormat.KEY_MIME)!!

            extractor.selectTrack(trackIdx)
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var sawEos = false
            while (!sawEos) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    val size = extractor.readSampleData(inBuf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sawEos = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                var outIdx = codec.dequeueOutputBuffer(info, 0)
                while (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    // PCM16 افتراضياً لمعظم المفككات
                    val shorts = ShortArray(info.size / 2)
                    outBuf.order(ByteOrder.nativeOrder())
                    outBuf.rewind()
                    outBuf.position(info.offset)
                    outBuf.asShortBuffer().get(shorts)
                    // تحويل لستيريو→مونو (متوسط القنوات) لو لزم
                    if (srcChannels > 1) {
                        var i = 0
                        while (i < shorts.size) {
                            var sum = 0f
                            for (c in 0 until srcChannels) {
                                val idx = i + c
                                if (idx < shorts.size) sum += shorts[idx] / 32768f
                            }
                            chunkPut(out, sum / srcChannels)
                            i += srcChannels
                        }
                    } else {
                        for (s in shorts) chunkPut(out, s / 32768f)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    outIdx = codec.dequeueOutputBuffer(info, 0)
                }
                if (sawEos && outIdx == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) continue
                if (out.isNotEmpty() && out.size > SAMPLE_RATE * MAX_SECONDS * 2) {
                    // حماية من المقاطع الطويلة جداً في الوضع الخفيف
                    throw LiteException("المقطع أطول من دقيقة — الوضع الخفيف للمقاطع القصيرة بس.")
                }
            }
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }

        val raw = FloatArray(out.size) { out[it] }
        // إعادة أخذ العيّنات لـ 44100 لو المعدل الأصلي مختلف (استيفاء خطي بسيط)
        return resampleIfNeeded(raw, sourceRate)
    }

    private fun chunkPut(out: MutableList<Float>, v: Float) {
        out.add(v.coerceIn(-1f, 1f))
    }

    private fun resampleIfNeeded(samples: FloatArray, fromRate: Int): FloatArray {
        if (fromRate == SAMPLE_RATE || samples.isEmpty()) return samples
        val ratio = fromRate.toDouble() / SAMPLE_RATE.toDouble()
        val outLen = (samples.size / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val pos = i * ratio
            val lo = pos.toInt().coerceIn(0, samples.lastIndex)
            val hi = (lo + 1).coerceAtMost(samples.lastIndex)
            val frac = (pos - lo).toFloat()
            out[i] = samples[lo] * (1f - frac) + samples[hi] * frac
        }
        return out
    }

    // ----------------------------------------------------------------------
    // STFT / iSTFT (نافذة Hann، FFT راديكس-2 تكرارية)
    // ----------------------------------------------------------------------
    private fun hannWindow(): FloatArray =
        FloatArray(N_FFT) { n -> (0.5f - 0.5f * cos(2.0 * PI * n / (N_FFT - 1))).toFloat() }

    /** يرجع (real, imag, frames) — الطيف مخزن [freq][frame]. */
    private fun stft(signal: FloatArray): Triple<FloatArray, FloatArray, Int> {
        val freqBins = N_FFT / 2 + 1
        val frames = 1 + (signal.size + HOP - 1) / HOP
        val real = FloatArray(freqBins * frames)
        val imag = FloatArray(freqBins * frames)
        val window = hannWindow()
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)

        for (f in 0 until frames) {
            val start = f * HOP
            for (n in 0 until N_FFT) {
                val pos = start + n
                val v = if (pos < signal.size) signal[pos] else 0f
                re[n] = (v * window[n]).toDouble()
                im[n] = 0.0
            }
            fft(re, im, inverse = false)
            for (k in 0 until freqBins) {
                val idx = k * frames + f
                real[idx] = re[k].toFloat()
                imag[idx] = im[k].toFloat()
            }
        }
        return Triple(real, imag, frames)
    }

    private fun istft(
        real: FloatArray, imag: FloatArray, frames: Int, expectedLength: Int
    ): FloatArray {
        val freqBins = N_FFT / 2 + 1
        val out = FloatArray(frames * HOP + N_FFT)
        val norm = FloatArray(out.size)
        val window = hannWindow()
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)

        for (f in 0 until frames) {
            for (k in 0 until freqBins) {
                val idx = k * frames + f
                re[k] = real[idx].toDouble()
                im[k] = imag[idx].toDouble()
                if (k in 1 until freqBins - 1) {
                    re[N_FFT - k] = real[idx].toDouble()
                    im[N_FFT - k] = -imag[idx].toDouble()
                }
            }
            fft(re, im, inverse = true)
            val start = f * HOP
            val scale = 1.0 / N_FFT
            for (n in 0 until N_FFT) {
                val pos = start + n
                if (pos < out.size) {
                    out[pos] += (re[n] * scale * window[n]).toFloat()
                    norm[pos] += (window[n] * window[n])
                }
            }
        }
        for (i in out.indices) {
            if (norm[i] > 1e-8f) out[i] /= norm[i]
            out[i] = out[i].coerceIn(-1f, 1f)
        }
        return if (out.size > expectedLength) out.copyOf(expectedLength) else out
    }

    /** FFT تكرارية (Cooley–Tukey) — N_FFT قوة اثنين. */
    private fun fft(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        // قلب البتات (bit-reversal)
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = (if (inverse) 2.0 else -2.0) * PI / len
            val wlenR = cos(ang); val wlenI = sin(ang)
            for (i in 0 until n step len) {
                var wR = 1.0; var wI = 0.0
                val half = len / 2
                for (k in 0 until half) {
                    val uR = re[i + k]; val uI = im[i + k]
                    val vR = re[i + k + half] * wR - im[i + k + half] * wI
                    val vI = re[i + k + half] * wI + im[i + k + half] * wR
                    re[i + k] = uR + vR; im[i + k] = uI + vI
                    re[i + k + half] = uR - vR; im[i + k + half] = uI - vI
                    val nwR = wR * wlenR - wI * wlenI
                    val nwI = wR * wlenI + wI * wlenR
                    wR = nwR; wI = nwI
                }
            }
            len = len shl 1
        }
        if (inverse) {
            // التطبيع يتم عند الضرب في 1/N_FFT في istft
        }
    }

    // ----------------------------------------------------------------------
    // كتابة WAV (PCM16 مونو)
    // ----------------------------------------------------------------------
    private fun writeWavMono(file: File, samples: FloatArray) {
        val dataBytes = samples.size * 2
        FileOutputStream(file).use { fos ->
            fun writeAscii(s: String) { fos.write(s.toByteArray(Charsets.US_ASCII)) }
            fun writeIntLE(v: Int) {
                fos.write(v and 0xFF); fos.write((v shr 8) and 0xFF)
                fos.write((v shr 16) and 0xFF); fos.write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                fos.write(v and 0xFF); fos.write((v shr 8) and 0xFF)
            }
            writeAscii("RIFF")
            writeIntLE(36 + dataBytes)
            writeAscii("WAVE")
            writeAscii("fmt ")
            writeIntLE(16)
            writeShortLE(1)               // PCM
            writeShortLE(1)               // قناة واحدة
            writeIntLE(SAMPLE_RATE)
            writeIntLE(SAMPLE_RATE * 2)   // معدل البايتات
            writeShortLE(2)               // block align
            writeShortLE(16)              // بت لكل عينة
            writeAscii("data")
            writeIntLE(dataBytes)
            val buffer = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) {
                val v = (s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
                buffer.putShort(v.toShort())
            }
            fos.write(buffer.array())
        }
    }
}
