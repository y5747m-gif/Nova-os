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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import com.safa.app.BuildConfig
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ===========================================================================
// «الإعدادات» — شاشة مجمّعة على روح المرجع:
// المظهر، التشغيل، مخرج الصوت، النسخ الاحتياطي، وحول التطبيق.
// كل الأقسام تخص المشغّل المحلي، بدون شاشة فصل صوت غير عاملة.
// ===========================================================================

@Composable
fun SettingsScreen(
    playerVm: PlayerViewModel,
    onBack: () -> Unit
) {
    val surfaceAlpha = LocalSurfaceAlpha.current
    val playerUi by playerVm.uiState.collectAsState()
    // لا نعيد تركيب شاشة الإعدادات عند كل تحديث لموضع التشغيل.
    val crossfadeSettings by remember(playerVm) {
        playerVm.playerState.map { it.crossfade to it.crossfadeSec }.distinctUntilChanged()
    }.collectAsState(playerVm.playerState.value.let { it.crossfade to it.crossfadeSec })
    // حالة التكرار التلقائي (مش بنعيد تركيب الشاشة مع كل تحديث موضع)
    val loopSettings by remember(playerVm) {
        playerVm.playerState.map { it.autoLoop to it.repeatMode }.distinctUntilChanged()
    }.collectAsState(playerVm.playerState.value.let { it.autoLoop to it.repeatMode })
    var showAppearance by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // النسخ الاحتياطي: تصدير (إنشاء ملف) واستعادة (فتح ملف) — بملف JSON واحد
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            playerVm.exportBackupTo(uri) { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            playerVm.importBackupFrom(uri) { msg ->
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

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
                SafaGlyph(SafaIconKind.Back, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("الإعدادات", fontSize = 24.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "المظهر • التشغيل • النسخ الاحتياطي",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
            SafaGlyph(SafaIconKind.Sliders, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(16.dp))

        // ---------- قسم المظهر ----------
        SectionHeader(icon = SafaIconKind.Image, title = "المظهر والثيم")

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
                            SafaGlyph(SafaIconKind.Check, Modifier.size(22.dp), tint = Color.White)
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
            SafaGlyph(SafaIconKind.Image, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(6.dp))
            Text("اختيار خلفية جاهزة أو من صورك…", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary)
        }
        Spacer(Modifier.height(16.dp))

        // ---------- قسم التشغيل ----------
        SectionHeader(icon = SafaIconKind.Play, title = "التشغيل")
        SettingsCard {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SettingSwitchRow(
                    label = "انتقال ناعم (Crossfade)",
                    subtitle = "الأغنية الجاية تدخل بالتدريج والصوت يوطى في آخر الحالية",
                    checked = crossfadeSettings.first,
                    onCheckedChange = { on -> playerVm.setCrossfade(on, crossfadeSettings.second) }
                )
                if (crossfadeSettings.first) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "مدة التلاشي بين الأغاني",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(2, 4, 6, 10, 15).forEach { sec ->
                            val selected = crossfadeSettings.second == sec
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = surfaceAlpha * 0.6f)
                                    )
                                    .clickable { playerVm.setCrossfade(true, sec) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${sec}ث", fontSize = 14.sp, fontWeight = FontWeight.Black,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                SettingSwitchRow(
                    label = "تكرار القوائم تلقائياً",
                    subtitle = "أي قائمة تتشغّل تلفّ كل أغانيها وتكرر من الأول — المشغّل ما يوقفش لوحده",
                    checked = loopSettings.first,
                    onCheckedChange = { playerVm.setAutoLoop(it) }
                )
                SettingSwitchRow(
                    label = "إبقاء الشاشة مضيئة",
                    subtitle = "الشاشة تفضل منورة أثناء التشغيل في شاشة المشغّل",
                    checked = playerUi.keepScreenOn,
                    onCheckedChange = { playerVm.setKeepScreenOn(it) }
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SafaGlyph(SafaIconKind.Check, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "الفصل بين الأغاني في الطابور سلس من غير أي فجوة (Gapless) — شغال دايماً في كل الأوضاع.",
                        fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Spacer(Modifier.height(16.dp))

        // ---------- ويدجت الشاشة الرئيسية ----------
        SectionHeader(icon = SafaIconKind.Widget, title = "ويدجت الشاشة الرئيسية")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "اختار مقاس الويدجت وثبّته على شاشتك الرئيسية بضغطة — من غير ما تدوّر عليه في اللانشر.",
                    fontSize = 13.sp, color = Color.White.copy(alpha = 0.65f), lineHeight = 19.sp
                )
                Spacer(Modifier.height(10.dp))
                com.safa.app.data.Widgets.kinds.forEach { kind ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${kind.title} · ${kind.sizeLabel}",
                                fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White
                            )
                            Text(
                                kind.subtitle, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.5f), lineHeight = 15.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                val result = com.safa.app.data.Widgets.pin(context, kind)
                                val message = when (result) {
                                    com.safa.app.data.WidgetPinResult.REQUESTED ->
                                        "وافق على «إضافة» في النافذة اللي هتظهر."
                                    com.safa.app.data.WidgetPinResult.PINNED -> "الويدجت اتثبت."
                                    com.safa.app.data.WidgetPinResult.UNSUPPORTED ->
                                        "اللانشر مش بيدعم التثبيت المباشر — ضغط مطوّل على الشاشة الرئيسية ← الويدجتات."
                                    com.safa.app.data.WidgetPinResult.FAILED ->
                                        "مقدرناش نطلب التثبيت من هنا."
                                }
                                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                horizontal = 10.dp, vertical = 4.dp
                            )
                        ) {
                            Text("أضِف", fontSize = 12.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // ---------- مخرج الصوت (يتحدث تلقائياً عند توصيل السماعات أو تغيير المسار) ----------
        SectionHeader(icon = SafaIconKind.Headphones, title = "استكشاف مخرج الصوت")
        SettingsCard { AudioOutputContent(showTitle = false) }
        Spacer(Modifier.height(16.dp))

        // ---------- قسم النسخ الاحتياطي ----------
        SectionHeader(icon = SafaIconKind.Download, title = "النسخ الاحتياطي")
        SettingsCard {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "احفظ المفضلة، قوائم التشغيل، الأغاني المخفية، الأخيرة، عدّادات التشغيل، الكلمات، والإعدادات في ملف واحد؛ واستعدها وقت ما تحب.",
                    fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.65f), lineHeight = 20.sp
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { exportLauncher.launch("soundaso-backup.json") },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    SafaGlyph(SafaIconKind.Download, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("تصدير نسخة احتياطية", fontWeight = FontWeight.Black, fontSize = 15.sp)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    SafaGlyph(SafaIconKind.Upload, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(8.dp))
                    Text("استعادة من نسخة احتياطية", fontWeight = FontWeight.Black, fontSize = 15.sp, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // ---------- حول التطبيق ----------
        SectionHeader(icon = SafaIconKind.Info, title = "حول Sound ASO")
        SettingsCard {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("SOUND ASO", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text("مشغّل موسيقى — إصدار ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.55f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Sound ASO مشغّل موسيقى محلي؛ أغانيك ومفضّلتك وقوائمك على جهازك. " +
                        "إخفاء أغنية لا يحذف ملفها، وتقدر ترجعها من قسم المخفيّة في القوائم.",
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
                    SafaGlyph(SafaIconKind.Download, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "بيانات المكتبة محفوظة على جهازك، ومفيش حاجة بتتبعّت للسيرفر.",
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
private fun SectionHeader(icon: SafaIconKind, title: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(accentBrush()),
            contentAlignment = Alignment.Center
        ) {
            SafaGlyph(icon, Modifier.size(17.dp), tint = Color.White)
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
        SafaGlyph(SafaIconKind.Image, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(6.dp))
        Text(
            "الآن: $modeLabel",
            fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f)
        )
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

/** صف مفتاح تشغيل/إيقاف مع عنوان ووصف. */
@Composable
private fun SettingSwitchRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                subtitle, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
