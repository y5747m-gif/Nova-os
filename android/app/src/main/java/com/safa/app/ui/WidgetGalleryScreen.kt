package com.safa.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safa.app.data.WidgetPinResult
import com.safa.app.data.Widgets

/**
 * «ويدجت الشاشة الرئيسية» — معرض الويدجتات مع تثبيت بضغطة واحدة.
 * الفكرة: المستخدم ما يحتاجش يعرف مكان الويدجت في الـLauncher؛ يختار المقاس
 * من هنا والتطبيق يطلب تثبيته فوراً على الشاشة الرئيسية (Android 8+).
 */
@Composable
fun WidgetGalleryContent(modifier: Modifier = Modifier) {
    val context = LocalContext.current

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(accentBrush()),
                contentAlignment = Alignment.Center
            ) {
                SafaGlyph(SafaIconKind.Widget, Modifier.size(22.dp), tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("ويدجت الشاشة الرئيسية", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "تحكم في الموسيقى من غير ما تفتح التطبيق",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
        }
        Spacer(Modifier.height(14.dp))

        Widgets.kinds.forEach { kind ->
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(kind.title, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                kind.sizeLabel, fontSize = 10.5.sp, fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        kind.subtitle, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.6f)
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            val result = Widgets.pin(context, kind)
                            val message = when (result) {
                                WidgetPinResult.REQUESTED ->
                                    "وافق على «إضافة» في النافذة اللي هتظهر — الويدجت هيتثبت على طول."
                                WidgetPinResult.PINNED -> "الويدجت اتثبت على الشاشة الرئيسية."
                                WidgetPinResult.UNSUPPORTED ->
                                    "اللانشر ده مش بيدعم التثبيت المباشر. اضغط مطوّل على الشاشة الرئيسية ← الويدجتات ← Sound ASO."
                                WidgetPinResult.FAILED ->
                                    "مقدرناش نطلب التثبيت. جرّب من قائمة الويدجتات في اللانشر."
                            }
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        SafaGlyph(SafaIconKind.Add, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(6.dp))
                        Text("أضِف على الشاشة الرئيسية", fontWeight = FontWeight.Black, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("طريقة تانية", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(
                    "اضغط مطوّل على مكان فاضي في الشاشة الرئيسية ← «الويدجتات» ← Sound ASO ← اسحب المقاس اللي يعجبك.",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f), lineHeight = 18.sp
                )
                Text(
                    "الويدجت بيتحدّث مع كل أغنية: الغلاف والاسم وشريط التقدّم وحالة التكرار.",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.6f), lineHeight = 18.sp
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}
