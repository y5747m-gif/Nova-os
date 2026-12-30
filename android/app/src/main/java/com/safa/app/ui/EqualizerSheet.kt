package com.safa.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** بريسيت جاهز لوحدة الصوت. القيم بالديسبل للنطاقات الخمسة. */
data class EqPreset(
    val key: String,
    val label: String,
    val gainsDb: List<Float>,
    val bass: Int = 0,
    val virtualizer: Int = 0,
    val loudness: Int = 0
)

val EqPresets = listOf(
    EqPreset("flat", "مسطّح", listOf(0f, 0f, 0f, 0f, 0f)),
    EqPreset("bass", "بيز قوي", listOf(8f, 5f, 2f, -1f, -3f), bass = 700, loudness = 300),
    EqPreset("vocal", "صوت واضح", listOf(-3f, -1f, 4f, 5f, 2f), bass = 100),
    EqPreset("treble", "لمعة حادة", listOf(-4f, -2f, 1f, 4f, 8f)),
    EqPreset("party", "حفلة نابضة", listOf(6f, 4f, 0f, 3f, 6f), bass = 600, virtualizer = 450, loudness = 600),
    EqPreset("night", "ليلي هادئ", listOf(-5f, -3f, 0f, -2f, -5f), bass = 200)
)

private val BAND_LABELS = listOf("60", "250", "1K", "4K", "16K")

/**
 * وحدة تحكم الصوت الكاملة: EQ بخمس نطاقات عمودية + بريسيتات + تعزيز بيز +
 * محيط افتراضي + رفع مستوى الصوت — كلها مؤثرات حقيقية على صوت المشغّل.
 */
@Composable
fun EqualizerContent(vm: PlayerViewModel) {
    val state by vm.uiState.collectAsState()
    val eq = state.eq
    val engineState by vm.playerState.collectAsState()

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SafaGlyph(SafaIconKind.Eq, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(8.dp))
            Text(
                "وحدة تحكم الصوت", fontSize = 20.sp, fontWeight = FontWeight.Black,
                color = Color.White, modifier = Modifier.weight(1f)
            )
            Switch(
                checked = eq.enabled,
                onCheckedChange = { vm.setEqEnabled(it) }
            )
        }
        Text(
            "بتشتغل دلوقتي: ${if (engineState.isPlaying) "شغّال" else "موقوف مؤقتًا"} — حرّك السلايدرز واسمع الفرق لحظياً.",
            fontSize = 13.sp, color = Color.White.copy(alpha = 0.55f)
        )
        Spacer(Modifier.height(14.dp))

        // البريسيتات
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EqPresets) { preset ->
                val active = eq.preset == preset.key
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LocalSurfaceAlpha.current),
                    modifier = Modifier.clickable { vm.applyPreset(preset) }
                ) {
                    Text(
                        preset.label,
                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            item {
                if (eq.preset == "custom") {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)) {
                        Text(
                            "مخصص", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // النطاقات الخمسة
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            BAND_LABELS.forEachIndexed { index, label ->
                val gainDb = (eq.gains.getOrElse(index) { 0f } / 100f).coerceIn(-15f, 15f)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatDb(gainDb), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        color = if (gainDb > 0.05f) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(6.dp))
                    VerticalEqSlider(
                        valueDb = gainDb,
                        enabled = eq.enabled,
                        onValueChange = { db -> vm.setBand(index, db) }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text("Hz", fontSize = 10.sp, color = Color.White.copy(alpha = 0.4f))
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // مؤثرات إضافية
        EffectSlider(
            label = "تعزيز البيز",
            valueText = "${eq.bass / 10}٪",
            value = eq.bass.toFloat(),
            range = 0f..1000f,
            enabled = eq.enabled,
            onValueChange = { vm.setBass(it.roundToInt()) }
        )
        EffectSlider(
            label = "صوت محيطي",
            valueText = "${eq.virtualizer / 10}٪",
            value = eq.virtualizer.toFloat(),
            range = 0f..1000f,
            enabled = eq.enabled,
            onValueChange = { vm.setVirtualizer(it.roundToInt()) }
        )
        EffectSlider(
            label = "رفع مستوى الصوت",
            valueText = formatDb(eq.loudness / 100f),
            value = eq.loudness.toFloat(),
            range = 0f..1500f,
            enabled = eq.enabled,
            onValueChange = { vm.setLoudness(it.roundToInt()) }
        )

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { vm.resetEq() },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("إعادة ضبط", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { vm.applyPreset(EqPresets.first { it.key == "party" }) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("وضع الحفلة", fontWeight = FontWeight.Black)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "الإعدادات بتتحفظ لوحدها وبتتطبق على كل التشغيل الجاي — حتى بعد ما تقفل التطبيق وتفتحه. البريسيتات مصممة لأذواق مختلفة: بيز للهيب هوب، صوت واضح للبودكاست والغنا، ليلي هادئ قبل النوم.",
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.45f)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun EffectSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f))
            Text(valueText, fontSize = 13.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.tertiary)
        }
        Slider(
            value = value.coerceIn(range),
            onValueChange = onValueChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.tertiary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                disabledThumbColor = Color.White.copy(alpha = 0.3f),
                disabledActiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )
    }
}

/** سلايدر عمودي احترافي لنطاق EQ واحد (−15..+15 dB). */
@Composable
private fun VerticalEqSlider(
    valueDb: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    val fraction = ((valueDb + 15f) / 30f).coerceIn(0f, 1f)
    // ألوان الرسم بتتاخد هنا لأن كتلة Canvas مش @Composable context
    val accentColor = MaterialTheme.colorScheme.primary
    val accentSoftColor = MaterialTheme.colorScheme.onPrimaryContainer
    Box(
        Modifier
            .width(52.dp)
            .height(170.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val f = 1f - (offset.y / size.height.toFloat())
                    onValueChange((f.coerceIn(0f, 1f) * 30f - 15f))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures { change, _ ->
                    val f = 1f - (change.position.y / size.height.toFloat())
                    onValueChange((f.coerceIn(0f, 1f) * 30f - 15f))
                    change.consume()
                }
            }
    ) {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val trackW = 11.dp.toPx()
            val x = (size.width - trackW) / 2f
            val trackColor = if (enabled) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.07f)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(trackW, size.height),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
            )
            // الجزء المعبّأ (ذهبي من الصفر للصفر)
            val zeroY = size.height * 0.5f
            val thumbY = size.height * (1f - fraction)
            val fillTop = minOf(zeroY, thumbY)
            val fillBottom = maxOf(zeroY, thumbY)
            if (fillBottom > fillTop) {
                drawRoundRect(
                    color = if (enabled) accentColor else accentColor.copy(alpha = 0.35f),
                    topLeft = Offset(x, fillTop),
                    size = Size(trackW, fillBottom - fillTop),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
            }
            // خط الصفر
            drawRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(x - 5.dp.toPx(), zeroY - 1.dp.toPx()),
                size = Size(trackW + 10.dp.toPx(), 2.dp.toPx())
            )
            // المقبض
            drawCircle(
                color = if (enabled) accentSoftColor else Color.White.copy(alpha = 0.4f),
                radius = 12.dp.toPx(),
                center = Offset(size.width / 2f, thumbY)
            )
            drawCircle(
                color = if (enabled) accentColor else Color.Transparent,
                radius = 12.dp.toPx(),
                center = Offset(size.width / 2f, thumbY),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
        }
    }
}

private fun formatDb(db: Float): String =
    if (db == 0f) "0" else if (db > 0) "+${"%.1f".format(db)}" else "%.1f".format(db)
