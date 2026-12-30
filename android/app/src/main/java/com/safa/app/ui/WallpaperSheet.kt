package com.safa.app.ui

import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** خلفية جاهزة — تدرّج لوني هادئ من نفس عائلة الثيمات. */
data class WallpaperPreset(val name: String, val colors: List<Color>)

val WallpaperPresets = listOf(
    WallpaperPreset(
        "بنفسجي ملكي",
        listOf(Color(0xFF4C1D95), Color(0xFF2E1065), Color(0xFF0E0819))
    ),
    WallpaperPreset(
        "أزرق عميق",
        listOf(Color(0xFF16283F), Color(0xFF0D1622), Color(0xFF0B0E13))
    ),
    WallpaperPreset(
        "غروب هادئ",
        listOf(Color(0xFF4A2E28), Color(0xFF2A1A1E), Color(0xFF120D0E))
    ),
    WallpaperPreset(
        "بنفسجي ليلي",
        listOf(Color(0xFF2C2247), Color(0xFF17142A), Color(0xFF0E0D14))
    ),
    WallpaperPreset(
        "زمردي عميق",
        listOf(Color(0xFF1B352A), Color(0xFF101F18), Color(0xFF0A100E))
    ),
    WallpaperPreset(
        "رمادي سينمائي",
        listOf(Color(0xFF2E333B), Color(0xFF171B21), Color(0xFF0C0C0D))
    ),
    WallpaperPreset(
        "محيط هادئ",
        listOf(Color(0xFF1D3447), Color(0xFF101B28), Color(0xFF0A0F14))
    )
)

/**
 * طبقة خلفية التطبيق كله: صورة المستخدم (مموّهة/مظلمة حسب السلايدرز)
 * أو تدرّج الثيم أو بريسيت جاهز. بتترسم مرة واحدة ورا الـ Scaffold
 * في MainActivity فتظهر في كل الشاشات، من تحت البطاقات الشفافة.
 */
@Composable
fun AppWallpaperLayer(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val mode = state.wallpaperMode

    Box(modifier.background(scheme.background)) {
        when {
            mode == "custom" -> {
                val customFile = vm.customWallpaperFile()
                val bmp by produceState<android.graphics.Bitmap?>(
                    initialValue = null,
                    key1 = customFile.absolutePath,
                    key2 = state.wallpaperVersion
                ) {
                    value = withContext(Dispatchers.IO) { decodeSampled(customFile, 1400) }
                }
                if (bmp != null) {
                    val blurDp = state.wallpaperBlur
                    Image(
                        bitmap = bmp!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                            .then(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.5f) {
                                    Modifier.blur(blurDp.dp)
                                } else Modifier
                            )
                    )
                    // تعتيم موحّد + تدرّج سفلي أغمق عشان النص تحت يفضل مقروءاً
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = state.wallpaperDim * 0.75f),
                                    Color.Black.copy(alpha = state.wallpaperDim),
                                    Color.Black.copy(alpha = (state.wallpaperDim + 0.18f).coerceAtMost(0.94f))
                                )
                            )
                        )
                    )
                } else {
                    ThemeGradient()
                }
            }
            mode.startsWith("preset:") -> {
                val idx = mode.removePrefix("preset:").toIntOrNull() ?: 0
                PresetBrush(index = idx)
                Box(
                    Modifier.fillMaxSize().background(
                        Color.Black.copy(alpha = state.wallpaperDim * 0.45f)
                    )
                )
            }
            else -> ThemeGradient()
        }
    }
}

/** الاسم القديم — بقى غلاف لطبقة خلفية التطبيق كله. */
@Composable
fun WallpaperBackground(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    AppWallpaperLayer(vm, modifier)
}

/** تدرّج الثيم الحالي: خلفيته لصطحه بلمسة لون تمييز خفيفة من فوق (بلا توهّج). */
@Composable
private fun ThemeGradient() {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                colors = listOf(scheme.surface, scheme.background, scheme.background)
            )
        )
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(
                colors = listOf(scheme.primary.copy(alpha = 0.10f), Color.Transparent),
                center = Offset(600f, 140f),
                radius = 750f
            )
        )
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(
                colors = listOf(scheme.tertiary.copy(alpha = 0.06f), Color.Transparent),
                center = Offset(60f, 1300f),
                radius = 700f
            )
        )
    )
}

@Composable
private fun PresetBrush(index: Int) {
    val preset = WallpaperPresets.getOrElse(index) { WallpaperPresets.first() }
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(
                colors = preset.colors,
                start = Offset.Zero,
                end = Offset(900f, 1400f)
            )
        )
    )
}

/**
 * محتوى اختيار المظهر والخلفية: الثيمات الستة + صورة من هاتف المستخدم
 * خلفية للتطبيق كله + سلايدرز التعتيم والتمويه وشفافية الأسطح.
 * بتتفتح من أيقونة اللوحة (Palette) في الشريط العلوي ومن قائمة المشغّل.
 */
@Composable
fun WallpaperPickerContent(vm: PlayerViewModel) {
    val state by vm.uiState.collectAsState()
    val scheme = MaterialTheme.colorScheme
    val mode = state.wallpaperMode

    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) vm.setWallpaperCustom(uri)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Palette, contentDescription = null, tint = scheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "المظهر والخلفية", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                color = scheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "اختر ثيماً، أو حطّ صورتك من هاتفك خلفية للتطبيق كله — وخفّف شفافية البطاقات عشان الصورة تبان من وراها.",
            fontSize = 13.sp, color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))

        // ---------------- الثيمات ----------------
        Text(
            "الثيم", fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(AppThemes) { _, theme ->
                val selected = state.themeId == theme.id
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(theme.primary, theme.accent3),
                                    start = Offset(0f, 0f),
                                    end = Offset(140f, 140f)
                                )
                            )
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) scheme.primary else Color.White.copy(alpha = 0.22f),
                                shape = CircleShape
                            )
                            .clickable { vm.setTheme(theme.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Filled.Check, contentDescription = null,
                                tint = theme.onPrimary, modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        theme.nameAr, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        // ---------------- خلفية التطبيق ----------------
        Text(
            "خلفية التطبيق", fontSize = 15.sp, fontWeight = FontWeight.Bold,
            color = scheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // خيار: لون الثيم
            item {
                WallpaperTile(
                    name = "لون الثيم",
                    selected = mode == "theme",
                    onClick = { vm.setWallpaperTheme() }
                ) {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.linearGradient(
                                colors = listOf(scheme.surfaceVariant, scheme.background),
                                start = Offset.Zero, end = Offset(200f, 200f)
                            )
                        )
                    )
                }
            }
            // صورة المستخدم
            item {
                val isCustom = mode == "custom"
                WallpaperTile(
                    name = "صورتك",
                    selected = isCustom,
                    onClick = { imageLauncher.launch("image/*") }
                ) {
                    if (isCustom) {
                        val bmp by produceState<android.graphics.Bitmap?>(
                            initialValue = null, state.wallpaperVersion
                        ) {
                            value = withContext(Dispatchers.IO) {
                                decodeSampled(vm.customWallpaperFile(), 300)
                            }
                        }
                        if (bmp != null) {
                            Image(
                                bmp!!.asImageBitmap(), contentDescription = "صورتك",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(Modifier.fillMaxSize().background(scheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Image, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(26.dp))
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize().background(scheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Image, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
                                Text(
                                    "من هاتفك", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
            itemsIndexed(WallpaperPresets) { index, preset ->
                val selected = mode == "preset:$index"
                WallpaperTile(
                    name = preset.name,
                    selected = selected,
                    onClick = { vm.setWallpaperPreset(index) }
                ) {
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.linearGradient(
                                colors = preset.colors,
                                start = Offset.Zero, end = Offset(300f, 450f)
                            )
                        )
                    )
                }
            }
        }

        if (mode == "custom") {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { vm.clearCustomWallpaper() }) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = scheme.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("إزالة الصورة والرجوع للثيم", color = scheme.error, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---------------- السلايدرز ----------------
        AppearanceSlider(
            label = "تعتيم الخلفية",
            valueText = "${(state.wallpaperDim * 100).toInt()}٪",
            value = state.wallpaperDim,
            range = 0f..0.92f,
            onValueChange = { vm.setWallpaperDim(it) }
        )
        AppearanceSlider(
            label = "تمويه الخلفية",
            valueText = "${state.wallpaperBlur.toInt()}dp",
            value = state.wallpaperBlur,
            range = 0f..24f,
            onValueChange = { vm.setWallpaperBlur(it) }
        )
        AppearanceSlider(
            label = "شفافية البطاقات والأشرطة",
            valueText = "${(state.surfaceAlpha * 100).toInt()}٪",
            value = state.surfaceAlpha,
            range = 0.45f..1f,
            onValueChange = { vm.setSurfaceAlpha(it) }
        )

        Text(
            "الصورة محفوظة على جهازك فقط، ولا تُرفع لأي سيرفر. الشفافية بتأثر على البطاقات والأشرطة العلوية والسفلية.",
            fontSize = 12.sp, color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun WallpaperTile(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) scheme.primary else Color.White.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(16.dp)
                )
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            content()
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopStart).padding(5.dp)
                        .size(20.dp).clip(CircleShape).background(scheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(13.dp))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            name, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AppearanceSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = scheme.onSurface)
            Text(valueText, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = scheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = scheme.primary,
                activeTrackColor = scheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
            )
        )
    }
}

/** فك ترميز صورة مصغّرة الحجم من ملف (تصغير ذكي لتوفير الذاكرة). */
internal fun decodeSampled(file: File, reqSize: Int): android.graphics.Bitmap? {
    if (!file.exists()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqSize && bounds.outHeight / (sample * 2) >= reqSize) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (_: Exception) {
        null
    }
}
