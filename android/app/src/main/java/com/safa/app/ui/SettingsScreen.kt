package com.safa.app.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safa.app.data.HistoryEntry
import com.safa.app.data.HistoryStore
import com.safa.app.data.SongRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ===========================================================================
// «الإعدادات» — شاشة مجمّعة على روح المرجع:
// ١) المظهر: دواير ثيمات + معاينة الخلفية + سلايدرز (نفس WallpaperPickerContent
//    لكن بعرض كامل مريح)  ٢) السجل: بطاقات نتائج الفصل مع حذف ومسح الكل
// ٣) حول التطبيق. بتتفتح كملء شاشة من زر الترس فوق.
// ===========================================================================

@Composable
fun SettingsScreen(
    playerVm: PlayerViewModel,
    safaVm: SafaViewModel,
    onBack: () -> Unit
) {
    val surfaceAlpha = LocalSurfaceAlpha.current
    val playerUi by playerVm.uiState.collectAsState()
    val safaUi by safaVm.state.collectAsState()
    var showAppearance by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Spacer(Modifier.height(10.dp))

        // الرأس: سهم رجوع دائري + العنوان
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.8f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("الإعدادات", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "المظهر • الخلفية • سجل الفصل",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
            Icon(Icons.Filled.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(16.dp))

        // ---------- قسم المظهر ----------
        SectionHeader(icon = Icons.Filled.Palette, title = "المظهر والثيم")

        // دواير اختيار الثيم (مع اسم الثيم الحالي)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppThemes.forEach { theme ->
                val selected = playerUi.themeId == theme.id
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(theme.primary, theme.accent3)
                                )
                            )
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.25f),
                                shape = CircleShape
                            )
                            .clickable { playerVm.setTheme(theme.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Filled.Check, contentDescription = "مختار", tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        theme.nameAr, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f)
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // معاينة الخلفية الحالية + زر تغيير الصورة
        AppearancePreviewCard(playerVm = playerVm, playerUi = playerUi)
        Spacer(Modifier.height(14.dp))

        // السلايدرز (نفس قيم WallpaperSheet، مربوطة مباشرة هنا)
        SettingSlider(
            label = "شفافية تعتيم الخلفية",
            valueText = "${(playerUi.wallpaperDim * 100).toInt()}٪",
            value = playerUi.wallpaperDim,
            onValueChange = { playerVm.setWallpaperDim(it) }
        )
        SettingSlider(
            label = "تمويه الخلفية",
            valueText = "${playerUi.wallpaperBlur.toInt()}",
            value = playerUi.wallpaperBlur / 24f,
            onValueChange = { playerVm.setWallpaperBlur(it * 24f) }
        )
        SettingSlider(
            label = "شفافية البطاقات والأسطح",
            valueText = "${(playerUi.surfaceAlpha * 100).toInt()}٪",
            value = playerUi.surfaceAlpha,
            onValueChange = { playerVm.setSurfaceAlpha(it) }
        )
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = { showAppearance = true }) {
            Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("اختيار خلفية جاهزة أو من صورك…", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
        }
        Spacer(Modifier.height(16.dp))

        // ---------- قسم السجل ----------
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            SectionHeader(icon = Icons.Filled.History, title = "سجل الفصل", modifier = Modifier.weight(1f))
            if (safaUi.history.isNotEmpty()) {
                TextButton(onClick = { safaVm.clearHistory() }) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("مسح الكل", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        if (safaUi.history.isEmpty()) {
            SettingsCard {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "السجل فاضي — نتائج الفصل هتظهر هنا بعد أول عملية فصل.",
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.65f), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            safaUi.history.forEach { entry ->
                HistorySettingsRow(
                    entry = entry,
                    onDelete = { safaVm.deleteHistory(entry) }
                )
                Spacer(Modifier.height(9.dp))
            }
        }
        Spacer(Modifier.height(8.dp))

        // ---------- حول التطبيق ----------
        SectionHeader(icon = Icons.Filled.Info, title = "حول صَفا")
        SettingsCard {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("SOUND ASO", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text("مشغل موسيقى • صَفا — إصدار 2.0.0", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.55f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "صَفا يفصل الكلمات عن الموسيقى على جهازك (محرك خفيف) أو على السيرفر لجودة أعلى. " +
                        "كل عمليات المكتبة والتشغيل محلية بالكامل.",
                    fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.65f), lineHeight = 20.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "استخدم Sound ASO وصَفا بس مع الأغاني اللي عندك حقوق استخدامها.",
                        fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showAppearance) {
        AppearanceSheetHost(playerVm = playerVm, onDismiss = { showAppearance = false })
    }
}

/** بطاقة مجمّع (نفس لون/حدّ بطاقات المرجع). */
@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val surfaceAlpha = LocalSurfaceAlpha.current
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.85f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
    ) { content() }
}

/** عنوان قسم مع أيقونة في بلاطة مموّجة. */
@Composable
private fun SectionHeader(icon: ImageVector, title: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(accentBrush()),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Black, color = Color.White)
    }
    Spacer(Modifier.height(10.dp))
}

/** سلايدر إعداد مع عنوان وقيمة. */
@Composable
private fun SettingSlider(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.weight(1f))
        Text(valueText, fontSize = 13.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary)
    }
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
        )
    )
    Spacer(Modifier.height(2.dp))
}

/** معاينة حيّة للخلفية المختارة حالياً مع تسمية الوضع. */
@Composable
private fun AppearancePreviewCard(playerVm: PlayerViewModel, playerUi: PlayerUiState) {
    val context = LocalContext.current
    val mode = playerUi.wallpaperMode
    val modeLabel = when {
        mode == "custom" -> "صورتك الخاصة — خلفية التطبيق كله"
        mode.startsWith("preset:") -> {
            val idx = mode.removePrefix("preset:").toIntOrNull() ?: 0
            WallpaperPresets.getOrElse(idx) { WallpaperPresets.first() }.name
        }
        else -> "تدرّج الثيم"
    }

    Box(
        Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(20.dp))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
    ) {
        when {
            mode == "custom" -> {
                val file: File = playerVm.customWallpaperFile()
                val bmp by produceState<Bitmap?>(initialValue = null, key1 = file.absolutePath, key2 = playerUi.wallpaperVersion) {
                    value = withContext(Dispatchers.IO) { decodeSampled(file, 700) }
                }
                if (bmp != null) {
                    Image(
                        bitmap = bmp!!.asImageBitmap(), contentDescription = null,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Color.Black.copy(alpha = playerUi.wallpaperDim * 0.8f)
                    )
                )
            }
            mode.startsWith("preset:") -> {
                val idx = mode.removePrefix("preset:").toIntOrNull() ?: 0
                val preset = WallpaperPresets.getOrElse(idx) { WallpaperPresets.first() }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(preset.colors)
                    )
                )
            }
            else -> {
                val scheme = MaterialTheme.colorScheme
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(scheme.surfaceVariant, scheme.background))
                    )
                )
            }
        }

        // بطاقة مصغّرة فوق المعاينة (توضّح شكل البطاقات الواقعي)
        Box(
            Modifier.align(Alignment.Center).width(150.dp).clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = playerUi.surfaceAlpha * 0.9f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Column {
                Text("معاينة", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(modeLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            "الآن: $modeLabel",
            fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f)
        )
    }
}

/** صف نتيجة فصل في السجل (أيقونة + عنوان + تاريخ + حذف). */
@Composable
private fun HistorySettingsRow(entry: HistoryEntry, onDelete: () -> Unit) {
    val surfaceAlpha = LocalSurfaceAlpha.current
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = entry.id) {
        value = withContext(Dispatchers.IO) {
            val path = entry.originalPath?.takeIf { it.isNotBlank() }
            if (path != null) decodeSampled(File(path), 144) else null
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.85f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(), contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
            )
        } else {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.History, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(if (entry.isLite) "محرك خفيف على الجهاز" else "محرك السيرفر")
                    append(" · ")
                    append(SongRepository.formatDuration(entry.durationSec))
                    append(" · ")
                    append(java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("ar")).format(java.util.Date(entry.createdAt)))
                },
                fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1
            )
        }
        Box(
            Modifier.size(36.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f))
                .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f), CircleShape)
                .clickable { onDelete() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Delete, contentDescription = "حذف من السجل", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(17.dp))
        }
    }
}

/** يفتح شيت اختيار الخلفية الكامل (بريسيتس + صورة من الهاتف). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSheetHost(playerVm: PlayerViewModel, onDismiss: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        WallpaperPickerContent(playerVm)
    }
}
