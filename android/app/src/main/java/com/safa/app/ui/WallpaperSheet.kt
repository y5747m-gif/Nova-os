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
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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

/** خلفية جاهزة — تدرّج لوني احترافي. */
data class WallpaperPreset(val name: String, val colors: List<Color>)

val WallpaperPresets = listOf(
    WallpaperPreset(
        "أزرق عميق وذهبي",
        listOf(Color(0xFF14305F), Color(0xFF071021), Color(0xFF040914))
    ),
    WallpaperPreset(
        "غروب الشمس",
        listOf(Color(0xFFFF8A3D), Color(0xFFB83A2E), Color(0xFF241530))
    ),
    WallpaperPreset(
        "بنفسجي ليلي",
        listOf(Color(0xFF3D1B78), Color(0xFF170B33), Color(0xFF060312))
    ),
    WallpaperPreset(
        "محيط هادئ",
        listOf(Color(0xFF0E4D73), Color(0xFF07293D), Color(0xFF031018))
    ),
    WallpaperPreset(
        "زمردي فاخر",
        listOf(Color(0xFF0B4A3A), Color(0xFF06231A), Color(0xFF020A07))
    ),
    WallpaperPreset(
        "أحمر ناري",
        listOf(Color(0xFF6E1B1B), Color(0xFF2A0707), Color(0xFF0D0202))
    ),
    WallpaperPreset(
        "رمادي سينمائي",
        listOf(Color(0xFF3A414D), Color(0xFF171B21), Color(0xFF05070A))
    )
)

/**
 * خلفية شاشة المشغّل: إما تدرّج جاهز، أو صورة المستخدم — مموهة ومظلمة
 * تلقائياً عشان النص يفضل مقروءاً والأغنية هي البطلة.
 */
@Composable
fun WallpaperBackground(vm: PlayerViewModel, modifier: Modifier = Modifier) {
    val state by vm.uiState.collectAsState()
    val mode = state.wallpaperMode
    val customFile = vm.customWallpaperFile()
    val version = state.lyricsVersion // إعادة رسم عند أي تغيير إعدادات

    Box(modifier.background(Abyss950)) {
        if (mode == "custom") {
            val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, customFile.absolutePath, version) {
                value = withContext(Dispatchers.IO) { decodeSampled(customFile, 900) }
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                        .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(22.dp) else Modifier)
                )
            } else {
                PresetBrush(index = 0)
            }
        } else {
            val idx = mode.removePrefix("preset:").toIntOrNull() ?: 0
            PresetBrush(index = idx)
        }

        // طبقة تظليل للقراءة: فاتحة فوق، غامقة تحت
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.18f),
                        Color.Black.copy(alpha = 0.45f),
                        Color.Black.copy(alpha = 0.78f)
                    )
                )
            )
        )
    }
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
    // لمعة ذهبية خفيفة من فوق لعمق بصري
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(
                colors = listOf(Gold500.copy(alpha = 0.16f), Color.Transparent),
                center = Offset(300f, 120f),
                radius = 650f
            )
        )
    )
}

/**
 * محتوى اختيار الخلفية: بريسيتات + صورة من معرض المستخدم.
 */
@Composable
fun WallpaperPickerContent(vm: PlayerViewModel) {
    val state by vm.uiState.collectAsState()
    val mode = state.wallpaperMode

    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) vm.setWallpaperCustom(uri)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Image, contentDescription = null, tint = Gold400)
            Spacer(Modifier.width(8.dp))
            Text(
                "خلفية المشغّل", fontSize = 20.sp, fontWeight = FontWeight.Black,
                color = Color.White
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "اختار تدرّج جاهز أو حطّ صورتك الخاصة — هتظهر مموّهة ورا الأغنية في كل المشغّل، واختيارك بيتحفظ.",
            fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f)
        )
        Spacer(Modifier.height(16.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // صورة المستخدم
            item {
                val isCustom = mode == "custom"
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(84.dp).clip(RoundedCornerShape(18.dp))
                            .background(Abyss850)
                            .border(
                                width = if (isCustom) 3.dp else 1.dp,
                                color = if (isCustom) Gold500 else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable { imageLauncher.launch("image/*") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCustom) {
                            val bmp by produceState<android.graphics.Bitmap?>(
                                initialValue = null, state.wallpaperMode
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
                                Icon(Icons.Filled.Image, contentDescription = null, tint = Gold400, modifier = Modifier.size(30.dp))
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Image, contentDescription = null, tint = Gold400, modifier = Modifier.size(26.dp))
                                Text(
                                    "صورتك", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                        if (isCustom) {
                            Box(
                                Modifier.align(Alignment.TopStart).padding(6.dp)
                                    .size(22.dp).clip(CircleShape).background(Gold500),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2A1C00), modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "من معرضك", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (isCustom) Gold400 else Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }
            }

            itemsIndexed(WallpaperPresets) { index, preset ->
                val selected = mode == "preset:$index"
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(84.dp).clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = preset.colors,
                                    start = Offset.Zero,
                                    end = Offset(400f, 600f)
                                )
                            )
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) Gold500 else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(18.dp)
                            )
                            .clickable { vm.setWallpaperPreset(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                Modifier.align(Alignment.TopStart).padding(6.dp)
                                    .size(22.dp).clip(CircleShape).background(Gold500),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color(0xFF2A1C00), modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        preset.name, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) Gold400 else Color.White.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

/** فك ترميز صورة مصغّرة الحجم من ملف (تصغير ذكي لتوفير الذاكرة). */
private fun decodeSampled(file: File, reqSize: Int): android.graphics.Bitmap? {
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
