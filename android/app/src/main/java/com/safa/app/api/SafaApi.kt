package com.safa.app.api

import android.content.Context
import android.net.Uri
import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import retrofit2.http.Url
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------------------
// عقود الـ API (نفس واجهة السيرفر بالظبط)
// ---------------------------------------------------------------------------

data class JobResponse(
    @SerializedName("job_id") val jobId: String = "",
    @SerializedName("status") val status: String = ""
)

data class StatusResponse(
    @SerializedName("job_id") val jobId: String = "",
    @SerializedName("status") val status: String = "",          // queued|processing|done|error
    @SerializedName("progress") val progress: Int = 0,          // 0..100
    @SerializedName("stage") val stage: String = "",
    @SerializedName("stageLabel") val stageLabel: String = "",
    @SerializedName("queuePosition") val queuePosition: Int = 0,
    @SerializedName("error") val error: String? = null,
    @SerializedName("result") val result: ResultInfo? = null,
    @SerializedName("createdAt") val createdAt: Double = 0.0
)

data class ResultInfo(
    @SerializedName("vocals") val vocals: String? = null,       // رابط نسبي أو مطلق
    @SerializedName("music") val music: String? = null,
    @SerializedName("engine") val engine: String? = null,       // demucs | spleeter
    @SerializedName("stems") val stems: Map<String, String>? = null,
    @SerializedName("wav") val wav: Map<String, String>? = null
)

data class LimitsResponse(
    @SerializedName("free_daily") val freeDaily: Int = 3,
    @SerializedName("free_max_duration_sec") val freeMaxDurationSec: Int = 300,
    @SerializedName("pro_max_duration_sec") val proMaxDurationSec: Int = 600,
    @SerializedName("max_upload_mb") val maxUploadMb: Int = 50,
    @SerializedName("is_pro") val isPro: Boolean = false,
    @SerializedName("remaining") val remaining: Int? = null
)

/**
 * واجهة Retrofit — نفس كود الرفع والمتابعة المطلوب، مع باراميترات خيارات الفصل.
 */
interface SafaApi {

    @Multipart
    @POST("api/separate")
    suspend fun separate(
        @Part file: MultipartBody.Part,
        @Query("stems") stems: Int = 2,
        @Query("wav") wav: Boolean = false
    ): JobResponse

    @GET("api/status/{jobId}")
    suspend fun status(@Path("jobId") jobId: String): StatusResponse

    @GET("api/limits")
    suspend fun limits(): LimitsResponse

    /** تنزيل متدفق (ملفات كبيرة) — يُستخدم في تنزيل النتائج. */
    @Streaming
    @GET
    suspend fun download(@Url url: String): okhttp3.ResponseBody
}

// ---------------------------------------------------------------------------
// إعدادات الاتصال
// ---------------------------------------------------------------------------

/** إعدادات السيرفر المحفوظة (العنوان + توكن برو اختياري). */
object ServerConfig {
    private const val PREFS = "safa_server"
    private const val KEY_URL = "base_url"
    private const val KEY_TOKEN = "pro_token"

    fun baseUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_URL, null)?.trim().orEmpty()
        val raw = if (saved.isNotEmpty()) saved else com.safa.app.BuildConfig.API_BASE_URL
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun proToken(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TOKEN, "")?.trim().orEmpty()

    fun save(context: Context, url: String, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_URL, url.trim())
            .putString(KEY_TOKEN, token.trim())
            .apply()
    }
}

/** اعتراض لإضافة هيدر برو (Authorization) عند وجود توكن. */
private class AuthInterceptor(private val token: String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = if (token.isNotEmpty()) {
            chain.request().newBuilder()
                .header("Authorization", "Bearer $token")
                .build()
        } else chain.request()
        return chain.proceed(req)
    }
}

object SafaApiClient {
    fun create(context: Context): SafaApi {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)   // تنزيل النتائج ممكن يطول
            .writeTimeout(10, TimeUnit.MINUTES)
            .addInterceptor(AuthInterceptor(ServerConfig.proToken(context)))
            .build()

        return Retrofit.Builder()
            .baseUrl(ServerConfig.baseUrl(context))
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SafaApi::class.java)
    }

    /** تحويل رابط نسبي من السيرفر (/api/download/...) لرابط مطلق. */
    fun absoluteUrl(context: Context, path: String?): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = ServerConfig.baseUrl(context).trimEnd('/')
        return base + if (path.startsWith("/")) path else "/$path"
    }
}

// ---------------------------------------------------------------------------
// رفع مع نسبة حقيقية
// ---------------------------------------------------------------------------

/** RequestBody يبلّغ عن عدد البايتات المرفوعة عشان نعرض نسبة حقيقية. */
class ProgressFileRequestBody(
    private val file: File,
    private val contentType: String = "audio/*",
    private val onProgress: (percent: Int) -> Unit
) : RequestBody() {

    override fun contentType() = contentType.toMediaTypeOrNull()
    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = file.length().coerceAtLeast(1L)
        var uploaded = 0L
        file.source().use { src ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = src.read(buffer)
                if (read == -1) break
                sink.write(buffer, 0, read)
                uploaded += read
                onProgress(((uploaded * 100) / total).toInt().coerceIn(0, 100))
            }
        }
        onProgress(100)
    }
}

/** نسخ محتوى Uri لملف مؤقت (نرفع من ملف عشان الـ Uri ممكن يكون من أي تطبيق). */
fun copyUriToTempFile(context: Context, uri: Uri, displayName: String): File {
    val dir = File(context.cacheDir, "safa-temp").apply { mkdirs() }
    val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "song.audio" }
    val dest = File(dir, safeName)
    context.contentResolver.openInputStream(uri)?.use { input ->
        dest.outputStream().use { output -> input.copyTo(output) }
    } ?: throw IOException("مقدرتش أقرأ ملف الأغنية")
    return dest
}
